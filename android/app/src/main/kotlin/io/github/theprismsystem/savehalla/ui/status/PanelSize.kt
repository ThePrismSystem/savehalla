package io.github.theprismsystem.savehalla.ui.status

/** How much room the panel has. */
enum class PanelSize {
    /** A screen of its own, with the buttons along the bottom. */
    SCREEN,

    /** A column beside the list. */
    COLUMN,

    /** A few lines under the list, so all of it scrolls. */
    STRIP,
}
