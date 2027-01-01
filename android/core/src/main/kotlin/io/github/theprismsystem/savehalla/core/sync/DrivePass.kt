package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.library.GameIdentity

/** Whether the saves of every game are in the image of a drive, which the emulator may have open. */
internal val PullPass.isOnDrive get() = run.definition.layout == XboxDriveImage.LAYOUT

/**
 * This pass with [game]'s saves in place of the drive they are on, for an emulator with one. It never falls back to
 * the drive itself: a copy of one game written over it would be the end of all the others.
 */
internal fun PullPass.onDrive(
    game: GameIdentity?,
    drives: DriveSaves?,
): PullPass {
    if (!isOnDrive) return this
    return PullPass(run, checkNotNull(drives).over(access, run.saveRoot, checkNotNull(game)), proceed)
}
