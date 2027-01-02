package io.github.theprismsystem.savehalla

import io.github.theprismsystem.savehalla.core.status.NotBackedUp
import io.github.theprismsystem.savehalla.ui.status.REASON_TEXTS
import kotlin.test.Test
import kotlin.test.assertEquals

class ReasonTextTest {
    @Test
    fun everyReasonHasItsText() = assertEquals(NotBackedUp.entries.toSet(), REASON_TEXTS.keys)
}
