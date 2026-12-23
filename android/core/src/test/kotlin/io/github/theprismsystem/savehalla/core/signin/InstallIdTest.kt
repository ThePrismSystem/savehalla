package io.github.theprismsystem.savehalla.core.signin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class InstallIdTest {
    @Test
    fun sameDeviceGetsTheSameId() {
        assertEquals(InstallId.from("3b6f0a9c21de4477"), InstallId.from("3b6f0a9c21de4477"))
    }

    @Test
    fun otherDevicesGetOtherIds() {
        assertNotEquals(InstallId.from("3b6f0a9c21de4477"), InstallId.from("8d1e2f3a4b5c6d7e"))
    }

    @Test
    fun doesNotSendTheAndroidIdItself() {
        val id = InstallId.from("3b6f0a9c21de4477")
        assertFalse("3b6f0a9c21de4477" in id)
        assertTrue(id.matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun withoutAnAndroidIdEachInstallGetsARandomId() {
        assertNotEquals(InstallId.from(null), InstallId.from(null))
        assertNotEquals(InstallId.from(" "), InstallId.from(" "))
    }
}
