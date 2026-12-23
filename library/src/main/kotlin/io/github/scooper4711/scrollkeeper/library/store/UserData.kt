package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.io.IOException

/**
 * What the user entered, which no store can give back: the tags, and the chosen types and games. Kept by the title's
 * key, whether the library lists the title or not, so that it is there again when the title comes back.
 *
 * A file of these that is there but can't be read is never written over: a change to it is refused and the user is
 * told, until the user asks to start over.
 */
internal class UserData(private val core: StoreCore) {
    fun addTag(tag: String, titleID: String) {
        val name = tag.trim()
        val title = core.current.title(titleID) ?: return
        if (name.isEmpty() || name in title.tags) return
        setTags(title.tags + name, title)
    }

    fun removeTag(tag: String, titleID: String) {
        val title = core.current.title(titleID) ?: return
        if (tag in title.tags) setTags(title.tags - tag, title)
    }

    /** Sets the type of a title; the automatic one undoes the user's choice. */
    fun chooseType(type: ProductLine, titleID: String) {
        val title = core.current.title(titleID) ?: return
        val chosen = type.takeUnless { it == title.automaticClassification.productLine }
        setChoice(title.choice.choosing(chosen), title)
    }

    /** Sets the game of a title; the automatic one undoes the user's choice. */
    fun chooseGame(game: GameSystem, titleID: String) {
        val title = core.current.title(titleID) ?: return
        val chosen = game.takeUnless { it == title.automaticClassification.gameSystem }
        setChoice(title.choice.choosing(chosen), title)
    }

    /**
     * Sets the game of a title to the one called `name`. A name that matches a game in the library, whatever its case
     * or spacing, takes that game's spelling. An empty name changes nothing.
     */
    fun nameGame(name: String, titleID: String) {
        if (name.isBlank()) return
        val typed = GameSystem.named(name)
        val inLibrary = core.current.titles.map { it.classification.gameSystem }.firstOrNull { it == typed }
        chooseGame(inLibrary ?: typed, titleID)
    }

    /**
     * Sets the unreadable files aside under another name and begins empty ones. One that can't be renamed stays as
     * it is, and the notice with it.
     */
    fun startOver() {
        for (file in core.current.unreadableFiles) {
            try {
                core.repository.setAside(file)
            } catch (_: IOException) {
                // It stays unreadable, and the user goes on hearing of it.
            }
        }
        val unreadable = core.repository.unreadableFiles
        core.show { it.copy(unreadableFiles = unreadable, showsUnreadableNotice = unreadable.isNotEmpty()) }
    }

    /** The user has read about the files that can't be read. */
    fun dismissUnreadableNotice() = core.show { it.copy(showsUnreadableNotice = false) }

    private fun setTags(tags: List<String>, title: LibraryTitle) {
        if (!canChange(UserDataFile.Tags)) return
        val kept = core.snapshot.tags
        core.snapshot = core.snapshot.copy(tags = if (tags.isEmpty()) kept - title.id else kept + (title.id to tags))
        core.rebuildTitles()
        core.saveTags()
    }

    private fun setChoice(choice: ClassificationChoice, title: LibraryTitle) {
        if (choice == title.choice || !canChange(UserDataFile.Choices)) return
        val kept = core.snapshot.choices
        core.snapshot = core.snapshot.copy(
            choices = if (choice.isEmpty) kept - title.id else kept + (title.id to choice)
        )
        core.rebuildTitles()
        core.saveChoices()
    }

    /** Whether what `file` holds can be changed. When it can't, the user is told why. */
    private fun canChange(file: UserDataFile): Boolean {
        if (file !in core.current.unreadableFiles) return true
        core.show { it.copy(showsUnreadableNotice = true) }
        return false
    }
}
