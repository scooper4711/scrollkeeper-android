package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.books.FileBookShelf
import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.Samples
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import java.io.File
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** What the fake fetcher does at one try of a file. */
internal sealed interface Step {
    /** The whole file arrives. */
    class Whole(val contents: ByteArray = PDF.toByteArray()) : Step

    /** `bytes` arrive after what is there, then the connection is lost. */
    class Cut(val bytes: String = "") : Step

    class Fail(val error: Exception) : Step

    /** `bytes` arrive and the fractions are reported, then nothing more until `release` is completed. */
    class Hold(val bytes: String = "", val fractions: List<Double> = emptyList()) : Step {
        val reached = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
    }

    companion object {
        const val PDF = "%PDF-fake"
    }
}

/** Follows each file's steps, one per try; without steps the whole file arrives. Safe to call from many threads. */
internal class FakeFetcher : FileFetcher {
    private val steps = mutableMapOf<String, ArrayDeque<Step>>()
    private val writing = mutableSetOf<String>()

    val links = mutableListOf<DownloadLink>()
    val lengthsAtStart = mutableListOf<Long>()
    val discarded = mutableListOf<String>()
    var mostAtOnce = 0
    var hadTwoWritersOfOneFile = false

    fun script(edition: Edition, vararg tries: Step) = synchronized(this) {
        steps[edition.id] = ArrayDeque(tries.toList())
    }

    override suspend fun fetch(link: DownloadLink, partial: File, onFraction: (Double) -> Unit) {
        val step = begin(link, partial)
        try {
            partial.parentFile.mkdirs()
            follow(step, partial, onFraction)
        } finally {
            synchronized(this) { writing.remove(partial.path) }
        }
    }

    override fun discard(partial: File) {
        synchronized(this) {
            if (partial.path in writing) hadTwoWritersOfOneFile = true
            discarded += partial.name
        }
        partial.delete()
    }

    private fun begin(link: DownloadLink, partial: File): Step = synchronized(this) {
        links += link
        lengthsAtStart += partial.length()
        if (!writing.add(partial.path)) hadTwoWritersOfOneFile = true
        mostAtOnce = maxOf(mostAtOnce, writing.size)
        steps[FakeLinks.packageID(link)]?.removeFirstOrNull() ?: Step.Whole()
    }

    private suspend fun follow(step: Step, partial: File, onFraction: (Double) -> Unit) = when (step) {
        is Step.Whole -> partial.writeBytes(step.contents).also { onFraction(1.0) }
        is Step.Cut -> partial.appendText(step.bytes).also { throw ConnectionLost() }
        is Step.Fail -> throw step.error
        is Step.Hold -> {
            partial.appendText(step.bytes)
            step.fractions.forEach(onFraction)
            step.reached.complete(Unit)
            step.release.await()
            partial.writeText(Step.PDF)
        }
    }
}

/** Gives a new address at every asking, or throws what a test put in line for the edition. */
internal class FakeLinks : LinkSource {
    private val errors = mutableMapOf<String, ArrayDeque<Exception>>()

    val asked = mutableListOf<String>()

    fun fail(edition: Edition, vararg tries: Exception) = synchronized(this) {
        errors[edition.id] = ArrayDeque(tries.toList())
    }

    override suspend fun link(edition: Edition): DownloadLink = synchronized(this) {
        asked += edition.id
        errors[edition.id]?.removeFirstOrNull()?.let { throw it }
        DownloadLink("$HOST${edition.id}?signature=${asked.size}", "Paizo")
    }

    companion object {
        const val HOST = "https://files.example/"

        fun packageID(link: DownloadLink): String = link.address.removePrefix(HOST).substringBefore('?')
    }
}

internal class FakeNetwork : NetworkWatch {
    private val connected = MutableStateFlow(true)

    override var isConnected: Boolean
        get() = connected.value
        set(value) {
            connected.value = value
        }

    override suspend fun awaitConnected() {
        connected.first { it }
    }
}

internal class CountingStarter : RunStarter {
    @Volatile
    var starts = 0

    override fun startRun() {
        starts += 1
    }
}

/** A runner over a real shelf and repository in a temporary folder, with a store and a network a test steers. */
internal class DownloadHarness(temporary: File) {
    val repository = LibraryRepository(File(temporary, "data"))
    val shelf = FileBookShelf(File(temporary, "books"), repository)
    val links = FakeLinks()
    val fetcher = FakeFetcher()
    val network = FakeNetwork()
    val starter = CountingStarter()
    val now: Instant = Instant.ofEpochSecond(1_750_000_000)

    val core = Samples.title(
        "Core Rules",
        Fixtures.entitlement("Core Rules PDF - Single File", "PZO1E"),
        Fixtures.entitlement("Core Rules PDF - File per Chapter", "PZO1E", "x.zip")
    )
    val book: Edition = core.editions[0]
    val chapters: Edition = core.editions[1]
    val titles = mutableListOf(core)

    /** Another title with one PDF, so that a test can have as many downloads as it likes. */
    fun scenario(number: Int): LibraryTitle =
        Samples.title("Scenario #1-0$number", Fixtures.entitlement("Scenario #1-0$number PDF", "PZOS$number"))
            .also { titles += it }

    fun runner(dispatcher: CoroutineDispatcher) = DownloadRunner(
        DownloadParts(::find, links, fetcher, shelf, repository, network, starter) { now },
        dispatcher
    )

    fun partial(edition: Edition, title: LibraryTitle = core): File = shelf.placeFor(edition, title).partial

    fun zip(vararg files: Pair<String, String>): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, contents) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(contents.toByteArray())
            }
        }
        return bytes.toByteArray()
    }

    private fun find(job: DownloadJob): OwnedEdition? {
        val title = titles.firstOrNull { it.id == job.titleID } ?: return null
        return title.editions.firstOrNull { it.id == job.packageID }?.let { OwnedEdition(it, title) }
    }
}
