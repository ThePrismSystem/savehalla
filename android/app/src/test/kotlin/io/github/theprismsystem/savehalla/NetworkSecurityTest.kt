package io.github.theprismsystem.savehalla

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetworkSecurityTest {
    private val rules: String by lazy {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val config = Regex("""android:networkSecurityConfig="@xml/([^"]+)"""").find(manifest)?.groupValues?.get(1)
        File("src/main/res/xml/$config.xml").readText()
    }

    private fun rulesIn(tag: String): String = rules.substringAfter("<$tag").substringBefore("</$tag>")

    /** RomM often runs on a home network without https. */
    @Test
    fun plainHttpIsAllowed() {
        assertTrue("""cleartextTrafficPermitted="true"""" in rulesIn("base-config"), "no base config allowing http")
    }

    /** RomM can have a certificate of an authority that the player installed. */
    @Test
    fun thePlayersOwnAuthoritiesAreTrustedForRomm() {
        assertTrue("""src="user"""" in rulesIn("base-config"))
    }

    @Test
    fun updatesComeOnlyOverHttpsThatAndroidItselfTrusts() {
        val github = rulesIn("domain-config")
        assertTrue("""cleartextTrafficPermitted="false"""" in github)
        assertTrue(">github.com<" in github && ">githubusercontent.com<" in github)
        assertFalse("""src="user"""" in github)
    }
}
