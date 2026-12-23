package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import java.io.File
import java.nio.file.NoSuchFileException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/**
 * What the user entered survives a file this version can't read, in whole or in part (scrollkeeper#169). Ported from
 * the Swift's `KeptUserDataTests` and `StartOverTests`, at the repository.
 */
class KeptUserDataTest {
    @TempDir
    lateinit var folder: File

    private val repository by lazy { LibraryRepository(folder) }
    private val damaged = "{\"PZO1E\":[\"Played\""

    /** As a later version would store it: a type this one doesn't know on one title, a known one on another. */
    private val laterChoice = "\"PZO1E\":{\"gameSystem\":\"starfinder2\",\"productLine\":\"hologram\"}"
    private val laterChoices = "{$laterChoice,\"PZO2E\":{\"productLine\":\"cards\"}}"

    private fun write(text: String, name: String) = File(folder, name).writeText(text)

    private fun text(name: String): String = File(folder, name).readText()

    private fun changeChoice(titleID: String, change: (ClassificationChoice) -> ClassificationChoice) {
        val choices = repository.load().choices
        repository.saveChoices(choices + (titleID to change(choices.getValue(titleID))))
    }

    @Test
    fun aTypeFromALaterVersionLeavesTheOtherChoicesReadable() {
        write(laterChoices, "choices.json")
        val choices = repository.load().choices

        val later = assertNotNull(choices["PZO1E"])
        assertEquals(GameSystem.starfinder2, later.gameSystem)
        assertNull(later.productLine)
        assertEquals(ProductLine.Cards, choices["PZO2E"]?.productLine)
        assertTrue(repository.unreadableFiles.isEmpty())
    }

    @Test
    fun aTypeFromALaterVersionIsStoredUnchangedWhenAnotherTitleChanges() {
        write(laterChoices, "choices.json")
        changeChoice("PZO2E") { it.choosing(ProductLine.Fiction) }
        assertEquals("{$laterChoice,\"PZO2E\":{\"productLine\":\"fiction\"}}", text("choices.json"))
    }

    @Test
    fun aTypeFromALaterVersionStaysWhenTheGameChangesAndGoesWhenATypeIsChosen() {
        write(laterChoices, "choices.json")
        changeChoice("PZO1E") { it.choosing(GameSystem.starfinder1) }
        assertTrue("\"starfinder1\",\"productLine\":\"hologram\"" in text("choices.json"))

        changeChoice("PZO1E") { it.choosing(ProductLine.Fiction) }
        assertTrue("\"starfinder1\",\"productLine\":\"fiction\"" in text("choices.json"))
    }

    @Test
    fun theRepositoryRefusesToSaveOverAnUnreadableFile() {
        write(damaged, "userdata.json")
        write(damaged, "choices.json")
        repository.load()
        assertEquals(UserDataFile.entries.toSet(), repository.unreadableFiles)

        val error = assertFailsWith<UnreadableFileError> { repository.saveTags(mapOf("PZO1E" to listOf("New"))) }
        assertFailsWith<UnreadableFileError> { repository.saveChoices(emptyMap()) }

        assertEquals(UserDataFile.Tags, error.file)
        assertEquals("Saving", error.operation)
        assertEquals(damaged, text("userdata.json"))
        assertEquals(damaged, text("choices.json"))
    }

    /** The background work may save before a screen has loaded anything. */
    @Test
    fun aSaveBeforeTheFirstLoadRefusesToo() {
        write(damaged, "userdata.json")
        assertFailsWith<UnreadableFileError> { repository.saveTags(emptyMap()) }
        assertEquals(damaged, text("userdata.json"))
    }

    @Test
    fun aFileThatIsNotUTF8IsUnreadableAndNotReadWithOtherLetters() {
        val bytes = "{\"PZO1E\":[\"F\u00FCr\"]}".toByteArray(Charsets.ISO_8859_1)
        File(folder, "userdata.json").writeBytes(bytes)
        assertTrue(repository.load().tags.isEmpty())
        assertEquals(setOf(UserDataFile.Tags), repository.unreadableFiles)
    }

    @Test
    fun startOverRenamesTheFilesAndSavesAgain() {
        write(damaged, "userdata.json")
        write(damaged, "choices.json")
        write("earlier", "userdata-unreadable-1.json")
        repository.load()

        UserDataFile.entries.forEach(repository::setAside)
        repository.saveTags(mapOf("PZO1E" to listOf("New")))
        repository.saveChoices(mapOf("PZO1E" to ClassificationChoice(null, ProductLine.Fiction)))

        assertTrue(repository.unreadableFiles.isEmpty())
        assertEquals("earlier", text("userdata-unreadable-1.json"))
        assertEquals(damaged, text("userdata-unreadable-2.json"))
        assertEquals(damaged, text("choices-unreadable-1.json"))
        val relaunched = LibraryRepository(folder).load()
        assertEquals(listOf("New"), relaunched.tags["PZO1E"])
        assertEquals(ProductLine.Fiction, relaunched.choices["PZO1E"]?.productLine)
    }

    @Test
    fun aFileThatCannotBeRenamedStaysUnreadable() {
        write(damaged, "userdata.json")
        repository.load()
        File(folder, "userdata.json").delete()

        assertFailsWith<NoSuchFileException> { repository.setAside(UserDataFile.Tags) }
        assertEquals(setOf(UserDataFile.Tags), repository.unreadableFiles)
    }
}
