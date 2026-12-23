package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.snapshot
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class QuietWaiterTest {
    private val a = snapshot(entry("a", mtime = 1))
    private val b = snapshot(entry("a", mtime = 2))
    private val sleeps = mutableListOf<Long>()

    private fun waiter(vararg snapshots: SaveSnapshot): QuietWaiter {
        val queue = ArrayDeque(snapshots.toList())
        return QuietWaiter({ if (queue.size > 1) queue.removeFirst() else queue.first() }, { sleeps += it })
    }

    @Test
    fun returnsWhenStable() =
        runBlocking {
            assertEquals(a, waiter(a, a).await())
            assertEquals(listOf(2_000L), sleeps)
        }

    @Test
    fun quietWaitRestartsWhenAFileChanges() =
        runBlocking {
            assertEquals(b, waiter(a, b, b).await())
            assertEquals(listOf(2_000L, 2_000L), sleeps)
        }

    @Test
    fun givesUpAfterMaxWait() =
        runBlocking {
            var mtime = 0L
            val waiter =
                QuietWaiter(
                    { snapshot(entry("a", mtime = mtime++)) },
                    { sleeps += it },
                    quietMs = 2_000,
                    maxWaitMs = 6_000,
                )
            assertEquals(snapshot(entry("a", mtime = 3)), waiter.await())
            assertEquals(3, sleeps.size)
        }

    @Test
    fun changedSinceFindsAddedRemovedAndChanged() {
        val before = snapshot(entry("same"), entry("removed"), entry("touched", mtime = 1), entry("grown", size = 1))
        val after = snapshot(entry("same"), entry("added"), entry("touched", mtime = 2), entry("grown", size = 2))
        assertEquals(setOf("removed", "added", "touched", "grown"), after.changedSince(before))
        assertEquals(emptySet(), after.changedSince(after))
    }

    @Test
    fun directoryFlagCountsAsAChange() {
        val file = snapshot(entry("x"))
        val folder = SaveSnapshot(mapOf("x" to FileEntry("x", true, 10, 1)))
        assertEquals(setOf("x"), folder.changedSince(file))
    }
}
