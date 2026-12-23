package io.github.theprismsystem.savehalla.helper

import kotlin.test.Test
import kotlin.test.assertEquals

class HelperNamesTest {
    @Test
    fun socketFollowsThePackage() {
        assertEquals(
            "io.github.theprismsystem.savehalla.helper",
            HelperNames.socket("io.github.theprismsystem.savehalla"),
        )
        assertEquals(
            "io.github.theprismsystem.savehalla.debug.helper",
            HelperNames.socket("io.github.theprismsystem.savehalla.debug"),
        )
    }
}
