package io.github.theprismsystem.savehalla

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** RomM often runs on a home network without https, so plain http has to be allowed. */
class NetworkSecurityTest {
    @Test
    fun plainHttpIsAllowed() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val config = Regex("""android:networkSecurityConfig="@xml/([^"]+)"""").find(manifest)?.groupValues?.get(1)
        val rules =
            config
                ?.let { File("src/main/res/xml/$it.xml") }
                ?.takeIf { it.exists() }
                ?.readText()
                .orEmpty()
        assertTrue(
            Regex("""<base-config[^>]*cleartextTrafficPermitted="true"""").containsMatchIn(rules),
            "no base config allowing http",
        )
    }
}
