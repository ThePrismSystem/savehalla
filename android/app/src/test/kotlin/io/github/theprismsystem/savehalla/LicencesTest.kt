package io.github.theprismsystem.savehalla

import io.github.theprismsystem.savehalla.ui.settings.LICENCE_FILES
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Licences page has to name all that the APK contains. */
class LicencesTest {
    private val folder = File("src/main/assets/licenses")
    private val notices = File(folder, "NOTICES.txt").readText()

    /** For a new library, add an entry to NOTICES.txt with its name, address, owner, licence, and "Modules:" line. */
    @Test
    fun everyLibraryHasAnEntry() {
        val named =
            notices
                .lines()
                .filter { it.startsWith("Modules: ") }
                .flatMap { it.removePrefix("Modules: ").split(", ") }
        // The build passes the libraries of the release APK.
        val shipped = System.getProperty("savehalla.modules").split(",")
        assertTrue("com.squareup.okhttp3:okhttp" in shipped)
        val missing =
            shipped.filter { module ->
                named.none {
                    module == it ||
                        module.startsWith("$it:") ||
                        module.startsWith("$it.")
                }
            }
        assertEquals(emptyList(), missing)
    }

    @Test
    fun theNoticesPointToTheSourceOfSigilsVersion() {
        val sigil = File("libs").list().orEmpty().single { it.startsWith("sigil-") }
        val version = sigil.removePrefix("sigil-").removeSuffix("-android.aar")
        assertTrue("https://github.com/rommapp/argosy-sigil/tree/$version\n" in notices, version)
        assertTrue("argosy-sigil ${version.removePrefix("v")}\n" in notices, version)
    }

    @Test
    fun everyTextIsShown() = assertEquals(folder.list().orEmpty().toSet(), LICENCE_FILES.toSet())
}
