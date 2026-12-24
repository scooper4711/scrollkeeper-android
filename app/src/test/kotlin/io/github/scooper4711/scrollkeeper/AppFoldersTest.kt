package io.github.scooper4711.scrollkeeper

import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.w3c.dom.Element

/** The XML that says what leaves the device, held against the folders and files the app really uses. */
class AppFoldersTest {
    private val userFiles = UserDataFile.entries.map { "file:${AppFolders.LIBRARY}/${it.fileName}" }

    private fun elements(file: String): List<Element> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$file"))
        val all = document.getElementsByTagName("*")
        return (0 until all.length).map { all.item(it) as Element }
    }

    private fun Element.rule() = getAttribute("domain") + ":" + getAttribute("path")

    @Test
    fun aBackupHoldsTheUsersOwnFilesAndNothingElse() {
        val rules = elements("backup_rules.xml").drop(1)
        assertTrue(rules.all { it.tagName == "include" })
        assertEquals(userFiles, rules.map { it.rule() })
    }

    @Test
    fun theCloudAndANewDeviceGetTheSameTwoFiles() {
        val parts = elements("data_extraction_rules.xml").drop(1).groupBy { (it.parentNode as Element).tagName }
        assertEquals(setOf("data-extraction-rules", "cloud-backup", "device-transfer"), parts.keys)
        for (part in listOf("cloud-backup", "device-transfer")) {
            val rules = parts.getValue(part)
            assertTrue(rules.all { it.tagName == "include" })
            assertEquals(userFiles, rules.map { it.rule() })
        }
    }

    @Test
    fun onlyTheBooksAreHandedOn() {
        val paths = elements("file_paths.xml").drop(1)
        val folders = paths.map { it.tagName + ":" + it.getAttribute("path") }
        val demoBooks = "${AppFolders.DEMO}/${AppFolders.BOOKS}"
        assertEquals(listOf("files-path:${AppFolders.BOOKS}/", "files-path:$demoBooks/"), folders)
    }

    @Test
    fun theFoldersAreBelowTheAppsOwn() {
        val folders = AppFolders(File("/files"))
        assertEquals(
            listOf("/files/Library", "/files/Books", "/files/Demo"),
            listOf(folders.library.path, folders.books.path, folders.demo.path)
        )
    }
}
