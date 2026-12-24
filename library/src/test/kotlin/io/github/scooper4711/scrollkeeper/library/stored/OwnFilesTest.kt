package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.query.SortDirection
import io.github.scooper4711.scrollkeeper.library.query.SortKey
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/** The files the Apple app doesn't have: settings, downloads and the queue. */
class OwnFilesTest {
    @TempDir
    lateinit var temporary: File

    private val folder by lazy { File(temporary, "data").apply { mkdirs() } }
    private val downloaded: Instant = Instant.ofEpochSecond(978_307_200L + 752_751_921).plusMillis(250)
    private val settings = LibrarySettings(
        setOf("paizo"), metadataVersion = 4, LibraryView.List, LibrarySort(SortKey.Added, SortDirection.Descending)
    )
    private val queue = DownloadQueue(
        listOf(
            QueuedDownload("pkg-1", "PZO1E", "Sample Rules PDF", DownloadState.Running),
            QueuedDownload("pkg-2", "PZO2E", "Sample Map", DownloadState.Waiting),
            QueuedDownload("pkg-3", "PZO3E", "Sample Cards", DownloadState.Failed, "Paizo refused the download.")
        )
    )

    private fun text(name: String): String = File(folder, name).readText()

    private fun write(name: String, text: String) = File(folder, name).writeText(text)

    @Test
    fun `settings are stored as planned`() {
        LibraryRepository(folder).updateSettings { settings }
        assertSameJson(
            """{"version":1,"completedFullSync":["paizo"],"metadataVersion":4,"view":"list",
                "sort":{"key":"added","direction":"descending"},"knowsBooksGoWithApp":false,
                "tellsOfFormerFiles":false}""",
            text("settings.json")
        )
        assertEquals(settings, LibraryRepository(folder).loadSettings())
    }

    @Test
    fun `settings from before the two notices were kept are read as they were`() {
        write(
            "settings.json",
            """{"version":1,"completedFullSync":["paizo"],"metadataVersion":4,"view":"list",
                "sort":{"key":"added","direction":"descending"}}"""
        )
        assertEquals(settings, LibraryRepository(folder).loadSettings())
    }

    @Test
    fun `downloads are stored as planned`() {
        val records = DownloadRecords(
            mapOf(
                "pkg-1" to DownloadRecord("Sample Rules/Sample Rules PDF.pdf", downloaded, archive = false),
                "pkg-2" to DownloadRecord("Sample Rules/Chapters", downloaded, archive = true)
            )
        )
        LibraryRepository(folder).updateDownloads { records }
        assertSameJson(
            """{"version":1,"downloads":{
                "pkg-1":{"file":"Sample Rules/Sample Rules PDF.pdf","downloaded":752751921.25,"archive":false},
                "pkg-2":{"file":"Sample Rules/Chapters","downloaded":752751921.25,"archive":true}}}""",
            text("downloads.json")
        )
        assertEquals(records, LibraryRepository(folder).loadDownloads())
    }

    @Test
    fun `the queue is stored as planned, in its order`() {
        LibraryRepository(folder).updateQueue { queue }
        assertSameJson(
            """{"version":1,"items":[
                {"packageID":"pkg-1","titleID":"PZO1E","name":"Sample Rules PDF","state":"running","failure":""},
                {"packageID":"pkg-2","titleID":"PZO2E","name":"Sample Map","state":"waiting","failure":""},
                {"packageID":"pkg-3","titleID":"PZO3E","name":"Sample Cards","state":"failed",
                 "failure":"Paizo refused the download."}]}""",
            text("queue.json")
        )
        assertEquals(queue, LibraryRepository(folder).loadQueue())
    }

    @Test
    fun `after a restart what was running is interrupted and the rest is as it was`() {
        val states = queue.afterRestart().items.map { it.state }
        assertEquals(listOf(DownloadState.Interrupted, DownloadState.Waiting, DownloadState.Failed), states)
        assertEquals(queue.items.map { it.packageID }, queue.afterRestart().items.map { it.packageID })
    }

    @Test
    fun `a view or sort this version doesn't know is the default`() {
        val known = LibrarySettings(setOf("paizo"))
        for ((key, direction) in listOf("color" to "ascending", "added" to "up")) {
            val sort = """{"key":"$key","direction":"$direction"}"""
            write("settings.json", """{"version":1,"completedFullSync":["paizo"],"view":"shelf","sort":$sort}""")
            assertEquals(known, LibraryRepository(folder).loadSettings())
        }
        assertEquals(listOf("settings.json"), folder.list().orEmpty().toList())
    }

    @Test
    fun `a full sync is remembered by store, a later version's too`() {
        write("settings.json", """{"version":1,"completedFullSync":["laterStore"]}""")
        val repository = LibraryRepository(folder)
        assertFalse(repository.loadSettings().hasCompletedFullSync(LibrarySource.Paizo))

        val synced = repository.updateSettings { it.withCompletedFullSync(LibrarySource.Paizo) }
        assertTrue(synced.hasCompletedFullSync(LibrarySource.Paizo))
        assertFalse(synced.hasCompletedFullSync(LibrarySource.DriveThruRPG))

        val forgotten = repository.updateSettings { it.withoutCompletedFullSync(LibrarySource.Paizo) }
        assertEquals(setOf("laterStore"), forgotten.completedFullSync)
    }

    @Test
    fun `a newer or unreadable file is set aside and the app goes on with an empty one`() {
        val newer = """{"version":2,"view":"list"}"""
        val unreadable = listOf(newer, "{}", "[]", "not JSON")
        unreadable.forEachIndexed { index, text ->
            write("settings.json", text)
            val repository = LibraryRepository(folder)
            assertEquals(LibrarySettings(), repository.loadSettings())
            assertEquals(text, text("settings-unreadable-${index + 1}.json"))
            assertFalse(File(folder, "settings.json").exists())
        }
        LibraryRepository(folder).updateSettings { settings }
        assertEquals(settings, LibraryRepository(folder).loadSettings())
        assertEquals(newer, text("settings-unreadable-1.json"))
    }

    @Test
    fun `an update before the first load sets a newer file aside too`() {
        write("queue.json", """{"version":2}""")
        LibraryRepository(folder).updateQueue { queue }
        assertEquals("""{"version":2}""", text("queue-unreadable-1.json"))
        assertEquals(queue, LibraryRepository(folder).loadQueue())
    }

    @Test
    fun `a file that can't be set aside is never written over`() {
        write("queue.json", "not JSON")
        folder.setWritable(false)
        try {
            val repository = LibraryRepository(folder)
            assertEquals(DownloadQueue(), repository.loadQueue())
            assertFailsWith<IOException> { repository.updateQueue { queue } }
        } finally {
            folder.setWritable(true)
        }
        assertEquals("not JSON", text("queue.json"))
    }

    @Test
    fun `a path that could leave the books folder is refused, when made and when read`() {
        for (path in listOf("/etc/book.pdf", "../book.pdf", "Title/../../book.pdf", "Title//book.pdf", ".", "")) {
            assertFailsWith<IllegalArgumentException>(path) { DownloadRecord(path, downloaded, archive = false) }
            val record = """{"file":"$path","downloaded":1,"archive":true}"""
            write("downloads.json", """{"version":1,"downloads":{"a":$record}}""")
            assertTrue(LibraryRepository(folder).loadDownloads().downloads.isEmpty(), path)
        }
        assertEquals(6, folder.list().orEmpty().count { it.startsWith("downloads-unreadable-") })
        assertEquals("..a/b..pdf", DownloadRecord("..a/b..pdf", downloaded, archive = false).file)
    }

    @Test
    fun `finds the books no record names`() {
        val books = File(temporary, "books")
        val paths = listOf(
            "A/A.pdf", "A/Chapters/1.pdf", "A/Chapters 2/1.pdf", "B/B.pdf", "B/half.pdf.download", "B/.hidden",
            ".C.unpacking/1.pdf"
        )
        for (path in paths) File(books, path).apply { parentFile.mkdirs() }.writeText("x")
        val repository = LibraryRepository(folder)
        repository.updateDownloads {
            it.with("a", DownloadRecord("A/A.pdf", downloaded, archive = false))
                .with("c", DownloadRecord("A/Chapters", downloaded, archive = true))
        }
        val found = repository.filesWithoutRecord(books).map { it.relativeTo(books).path }.toSet()
        assertEquals(setOf("A/Chapters 2/1.pdf", "B/B.pdf"), found)
        assertTrue(repository.filesWithoutRecord(File(temporary, "missing")).isEmpty())
    }
}
