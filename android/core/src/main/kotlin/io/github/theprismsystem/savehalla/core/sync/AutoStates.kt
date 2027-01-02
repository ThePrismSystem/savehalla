package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.pathOf

/**
 * Where the automatic states of [target] would be, by path below the save root. The emulator loads such a state after
 * the save, whichever is newer. So one from before hides a save that is put in place, and goes to its safety copy.
 */
internal fun EmulatorDefinition.autoStatesOf(target: GameTarget): List<String> {
    // Named after the disc that was in.
    val files = listOf(target.contentPath) + (if (target.otherDiscs.isEmpty()) emptyList() else target.paths)
    return states
        .flatMap { rule -> files.mapNotNull { file -> rule.auto?.let { rule.pathOf(stemOf(file) + it) } } }
        .distinct()
}

/** Those of [autoStatesOf] that are there. */
internal suspend fun PullPass.autoStates(target: GameTarget): List<String> =
    run.definition.autoStatesOf(target).filter { access.exists("${run.saveRoot}/$it") }
