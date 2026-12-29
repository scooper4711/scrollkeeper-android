package io.github.scooper4711.scrollkeeper

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import org.w3c.dom.Element

/** What other apps' permissions hold on to, and what keeps an app out until the user lets it in. */
class BooksPlaceTest {
    private val providers = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("provider")
        .let { all -> (0 until all.length).map { all.item(it) as Element } }
    private val place = providers.single { it.getAttribute("android:name") == ".files.BooksPlace" }

    @Test
    fun itsNameNeverChanges() {
        assertEquals("\${applicationId}.documents", place.getAttribute("android:authorities"))
    }

    @Test
    fun onlyAndroidMayAskItDirectly() {
        for (permission in listOf("readPermission", "writePermission")) {
            assertEquals("android.permission.MANAGE_DOCUMENTS", place.getAttribute("android:$permission"), permission)
        }
        assertEquals("true", place.getAttribute("android:grantUriPermissions"))
    }

    /** SonarCloud's rule about providers is off for the manifest, so a new or changed one has to be looked at here. */
    @Test
    fun noOtherProviderIsOpenToOtherApps() {
        assertEquals(
            mapOf("androidx.core.content.FileProvider" to "false", ".files.BooksPlace" to "true"),
            providers.associate { it.getAttribute("android:name") to it.getAttribute("android:exported") }
        )
        assertEquals(2, providers.size)
    }
}
