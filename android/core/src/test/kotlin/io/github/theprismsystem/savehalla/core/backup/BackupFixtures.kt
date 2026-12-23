package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame

/** A Dolphin-like emulator and a few GameCube games, for the backup tests. */
internal object BackupFixtures {
    val dolphin =
        EmulatorDefinition(
            "dolphin",
            "Dolphin",
            listOf("org.dolphinemu.dolphinemu"),
            "dolphin_standalone",
            listOf("gamecube"),
            mapOf("gamecube" to listOf("iso")),
            listOf("{android_data}/files"),
            states =
                listOf(
                    StateRule(
                        "StateSaves",
                        "^(?<id>[A-Z0-9]{4})[A-Z0-9]{2}\\.s(?<slot>\\d{2})$",
                        IdForm.ASCII_TITLE_ID,
                    ),
                ),
        )

    fun target(
        path: String,
        romId: Int,
        titleId: String,
        saveId: String,
        platform: String = "gamecube",
    ) = GameTarget(
        LocalGame(path, 10, 1, platform, GameIdentity(platform, titleId, saveId, saveId, 0), null),
        romId,
        path,
    )

    val gshe = target("/g/gshe.iso", 1, "47534845", "GSHE")
    val gale = target("/g/gale.iso", 2, "47414C45", "GALE")

    fun entry(
        path: String,
        mtime: Long = 1,
        size: Long = 10,
    ) = FileEntry(path, false, size, mtime)

    fun snapshot(vararg entries: FileEntry) = SaveSnapshot(entries.associateBy { it.path })

    fun gci(target: GameTarget) = "GC/USA/Card A/01-${target.game.identity!!.saveId}-Save.gci"
}
