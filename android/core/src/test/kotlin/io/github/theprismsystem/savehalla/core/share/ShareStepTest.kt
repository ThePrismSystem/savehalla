package io.github.theprismsystem.savehalla.core.share

import kotlin.test.Test
import kotlin.test.assertEquals

class ShareStepTest {
    private fun known(
        vararg members: Pair<String, String>,
        hash: String = "old",
        behind: Set<String> = emptySet(),
    ) = SharedSave(
        hash,
        2,
        members.associate { (pkg, save) -> pkg to Member(save, emptyMap(), if (pkg in behind) 1 else 2) },
    )

    private val both = known("a" to "old", "b" to "old")

    @Test
    fun aNewSaveGoesToTheOthers() =
        assertEquals(
            ShareStep.Copy("a", listOf("b", "c")),
            decideShare(mapOf("a" to "new", "b" to "old", "c" to null), both),
        )

    @Test
    fun nothingNewLeavesNothingToCopy() =
        assertEquals(ShareStep.Copy("a", emptyList()), decideShare(mapOf("a" to "old", "b" to "old"), both))

    @Test
    fun anEmulatorWithoutASaveGetsIt() =
        assertEquals(ShareStep.Copy("a", listOf("b")), decideShare(mapOf("a" to "old", "b" to null), both))

    @Test
    fun theSameNewSaveInTwoIsNoQuestion() =
        assertEquals(
            ShareStep.Copy("a", listOf("c")),
            decideShare(
                mapOf("a" to "new", "b" to "new", "c" to "old"),
                known("a" to "old", "b" to "old", "c" to "old"),
            ),
        )

    @Test
    fun differentNewSavesAreAskedAbout() =
        assertEquals(ShareStep.Ask(listOf("a", "b")), decideShare(mapOf("a" to "new", "b" to "other"), both))

    @Test
    fun neverTheSameBefore() {
        assertEquals(ShareStep.Copy("a", listOf("b")), decideShare(mapOf("a" to "x", "b" to null), null))
        assertEquals(ShareStep.Copy("a", emptyList()), decideShare(mapOf("a" to "x", "b" to "x"), null))
        assertEquals(ShareStep.Ask(listOf("a", "b")), decideShare(mapOf("a" to "x", "b" to "y"), null))
        assertEquals(ShareStep.Nothing, decideShare(mapOf("a" to null, "b" to null), null))
    }

    /** A copy that stopped before it reached b. */
    @Test
    fun anEmulatorThatMissedACopyGetsItWithoutAQuestion() {
        val behind = known("a" to "new", "b" to "old", hash = "new", behind = setOf("b"))
        assertEquals(ShareStep.Copy("a", listOf("b")), decideShare(mapOf("a" to "new", "b" to "old"), behind))
        // The one that has it is open.
        assertEquals(ShareStep.Nothing, decideShare(mapOf("b" to "old"), behind))
    }

    @Test
    fun anEmulatorThatMissedACopyAndWasPlayedIsAskedAbout() {
        val behind = known("a" to "new", "b" to "old", hash = "new", behind = setOf("b"))
        assertEquals(ShareStep.Ask(listOf("a", "b")), decideShare(mapOf("a" to "new", "b" to "played"), behind))
        assertEquals(ShareStep.Nothing, decideShare(mapOf("b" to "played"), behind))
    }

    @Test
    fun theSaveOfAnEmulatorJustTurnedOnDoesNotReplaceTheOthers() =
        assertEquals(
            ShareStep.Ask(listOf("a", "c")),
            decideShare(mapOf("a" to "old", "b" to "old", "c" to "ancient"), both),
        )

    @Test
    fun anAnswerDecides() {
        val now = mapOf("a" to "x", "b" to "y", "c" to "x")
        assertEquals(ShareStep.Copy("b", listOf("a", "c")), decideShare(now, null, answer = "b"))
        assertEquals(ShareStep.Ask(listOf("a", "b")), decideShare(now, null, answer = "gone"))
    }

    @Test
    fun whenOnlyAnotherSaveIsLeftItCounts() =
        assertEquals(
            ShareStep.Copy("c", listOf("a", "b")),
            decideShare(mapOf("a" to null, "b" to null, "c" to "other"), both),
        )

    /** Sigil could hash one save differently in two layouts. */
    @Test
    fun aHashOfItsOwnStillCountsAsTheSharedSave() =
        assertEquals(
            ShareStep.Copy("a", emptyList()),
            decideShare(mapOf("a" to "old"), known("a" to "old", "b" to "elsewhere")),
        )
}
