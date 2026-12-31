package io.github.theprismsystem.savehalla.core.update

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppVersionTest {
    @Test
    fun codesMatchTheReleaseScript() {
        val codes =
            mapOf(
                "v0.1.0-alpha.1" to 100_001L,
                "v0.1.0-alpha.12" to 100_012L,
                "v0.1.0-beta.0" to 100_100L,
                "v0.1.0-rc.3" to 100_203L,
                "v0.1.0" to 100_900L,
                "v1.20.3" to 12_003_900L,
            )
        codes.forEach { (tag, code) -> assertEquals(AppVersion(tag.drop(1), code), AppVersion.ofTag(tag)) }
    }

    @Test
    fun otherTagsNameNoVersion() =
        listOf("v0.1", "0.1.0", "v0.1.0-dev.1", "v0.100.0", "v01.0.0", "v0.1.0-alpha", "v0.1.0-alpha.1 ", "")
            .forEach { assertNull(AppVersion.ofTag(it), it) }

    @Test
    fun onlyAVersionWithoutAStageIsStable() {
        assertTrue(checkNotNull(AppVersion.ofTag("v0.1.0")).isStable)
        assertFalse(checkNotNull(AppVersion.ofTag("v0.1.0-rc.99")).isStable)
    }
}
