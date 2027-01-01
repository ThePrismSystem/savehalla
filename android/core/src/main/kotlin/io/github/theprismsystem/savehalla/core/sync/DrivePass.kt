package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage

/** This pass with [target]'s saves in place of the drive they are on, for an emulator with one. */
internal fun PullPass.onDrive(
    target: GameTarget,
    drives: DriveSaves?,
): PullPass =
    if (drives != null && run.definition.layout == XboxDriveImage.LAYOUT) {
        PullPass(run, drives.over(access, run.saveRoot, target.game.path), proceed)
    } else {
        this
    }
