package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutRoutingTest {
    /** Answers with its own name, so the test sees which one was asked. */
    private class Named(
        private val name: String,
    ) : SaveCollector,
        SaveRestorer {
        override fun collect(
            request: CollectRequest,
            into: File,
        ): CollectResult = CollectResult.Refused(Refusal.Other(name, null))

        override fun cardIds(
            layout: String,
            saveRoot: String,
            cardPath: String,
        ) = listOf(name)

        override fun isBlankCard(
            layout: String,
            saveRoot: String,
            cardPath: String,
        ) = name == "sigil"

        override fun subdirs(layout: String) = listOf(name)

        override fun restore(
            request: RestoreRequest,
            unit: File,
        ): RestoreResult = RestoreResult.Refused(Refusal.Other(name, null))
    }

    private val sigil = Named("sigil")
    private val hakux = Named("hakux")
    private val collector = RoutedCollector(sigil, mapOf("hakux" to hakux))
    private val restorer = RoutedRestorer(sigil, mapOf("hakux" to hakux))

    private fun request(layout: String) =
        CollectRequest(
            GameIdentity("xbox", "1", "1", "1", 0),
            layout,
            "",
            "/drive",
            emptyList(),
            emptyMap(),
            null,
            null,
        )

    @Test
    fun aLayoutSaveHallaReadsItselfGoesToItsOwnCode() {
        assertEquals(
            CollectResult.Refused(Refusal.Other("hakux", null)),
            collector.collect(request("hakux"), File("x")),
        )
        assertEquals(listOf("hakux"), collector.subdirs("hakux"))
        assertEquals(listOf("hakux"), collector.cardIds("hakux", "/drive", "/drive/x"))
        assertEquals(false, collector.isBlankCard("hakux", "/drive", "/drive/x"))
        assertEquals(true, collector.isBlankCard("dolphin", "/drive", "/drive/x"))
        assertEquals(
            RestoreResult.Refused(Refusal.Other("hakux", null)),
            restorer.restore(RestoreRequest(request("hakux"), false), File("x")),
        )
    }

    @Test
    fun everyOtherLayoutGoesToSigil() {
        assertEquals(
            CollectResult.Refused(Refusal.Other("sigil", null)),
            collector.collect(request("melonds"), File("x")),
        )
        assertEquals(listOf("sigil"), collector.subdirs("melonds"))
        assertEquals(
            RestoreResult.Refused(Refusal.Other("sigil", null)),
            restorer.restore(RestoreRequest(request("melonds"), false), File("x")),
        )
    }
}
