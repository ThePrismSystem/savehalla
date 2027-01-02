package io.github.theprismsystem.savehalla

import io.github.theprismsystem.savehalla.ui.settings.LICENCE_FILES
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Licences page has to name all that the APK contains. */
class LicencesTest {
    private val folder = File("src/main/assets/licenses")
    private val notices = File(folder, "NOTICES.txt").readText()

    private val named =
        notices
            .lines()
            .filter { it.startsWith("Modules: ") }
            .flatMap { it.removePrefix("Modules: ").split(", ") }

    /** The libraries of the release APK, which the build passes. */
    private val shipped = System.getProperty("savehalla.modules").split(",")

    private fun covers(
        entry: String,
        module: String,
    ) = module == entry || module.startsWith("$entry:") || module.startsWith("$entry.")

    /** For a new library, add an entry to NOTICES.txt with its name, address, owner, licence, and "Modules:" line. */
    @Test
    fun everyLibraryHasAnEntry() {
        assertTrue("com.squareup.okhttp3:okhttp" in shipped)
        assertEquals(emptyList(), shipped.filter { module -> named.none { covers(it, module) } })
    }

    @Test
    fun noEntryIsForALibraryThatIsGone() =
        assertEquals(emptyList(), named.filter { entry -> shipped.none { covers(entry, it) } })

    /** Apache's licence asks for the text of each NOTICE file. */
    @Test
    fun theNoticesOfApacheCommonsAreThoseInItsLibraries() {
        val files =
            javaClass.classLoader!!
                .getResources("META-INF/NOTICE.txt")
                .toList()
                .filter { "/commons-" in it.path }
        assertEquals(named.count { "commons-" in it }, files.size)
        val lines = notices.lines().map { it.trim() }.toSet()
        for (file in files) {
            val missing =
                file
                    .readText()
                    .lines()
                    .map { it.trim() }
                    .filter { it !in lines }
            assertEquals(emptyList(), missing, file.path)
        }
    }

    @Test
    fun sigilsTextsAreThoseInItsLibrary() {
        val sigil = File("libs").listFiles().orEmpty().single { it.name.startsWith("sigil-") }
        ZipFile(sigil).use { zip ->
            for (name in listOf("LICENSE", "THIRD_PARTY_LICENSES")) {
                val text = zip.getInputStream(zip.getEntry(name)).use { it.readBytes().decodeToString() }
                assertEquals(text, File(folder, "sigil-$name.txt").readText(), name)
            }
        }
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
