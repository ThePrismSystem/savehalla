package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.isOf
import io.github.theprismsystem.savehalla.core.files.withTemp
import java.io.File

/**
 * [restore], done once more when sigil refused it only as its state is about other saves. That state can be of another
 * game with the same ID, or from before another game saved to the volume that they share. This collects again, and when
 * the save on the device is still the one of [record], or [request] replaces any, sigil gets the state of now.
 * Otherwise the player has to decide. One that came after the save of [record] was missing is a new one, also when
 * sigil has seen it before.
 */
internal suspend fun SaveCollector.restoring(
    request: RestoreRequest,
    record: GameRecord?,
    tempDir: File,
    restore: suspend (RestoreRequest) -> RestoreResult,
): RestoreResult {
    val first = restore(request)
    val isStale = first == RestoreResult.Conflict || (first as? RestoreResult.Refused)?.why is Refusal.Uncollected
    if (!isStale) return first
    return when (val now = tempDir.withTemp("again-${request.collect.layout}") { collect(request.collect, it) }) {
        // A save that sigil can't read gives a conflict too, and stays.
        is CollectResult.NoSaves ->
            if (request.overwriteLocal || first != RestoreResult.Conflict) restore(request.over(now.state)) else first
        is CollectResult.Collected -> {
            val isKnown = record.isOf(now) || (now.change == SaveChange.UNCHANGED && record?.saveMissing != true)
            if (request.overwriteLocal || isKnown) restore(request.over(now.state)) else RestoreResult.Conflict
        }
        is CollectResult.Refused -> first
    }
}

private fun RestoreRequest.over(state: ByteArray?) = copy(collect = collect.copy(state = state))
