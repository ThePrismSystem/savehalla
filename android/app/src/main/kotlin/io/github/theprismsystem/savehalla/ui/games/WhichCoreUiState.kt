package io.github.theprismsystem.savehalla.ui.games

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.retroarch.CoreChoice

data class WhichCoreUiState(
    val key: GameKey,
    val title: String,
    /** The system the game is for, as the player knows it. */
    val console: String,
    val choices: List<CoreChoice>,
)
