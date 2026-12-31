package io.github.theprismsystem.savehalla.ui.games

/** One answer the player can pick. */
internal data class Option(
    val name: String,
    val lines: List<String>,
    val onPick: () -> Unit,
)
