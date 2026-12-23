package io.github.theprismsystem.savehalla.ui.shell

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.theprismsystem.savehalla.R

enum class Destination(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    STATUS(R.string.nav_status, R.drawable.ic_nav_status),
    GAMES(R.string.nav_games, R.drawable.ic_nav_games),
    EMULATORS(R.string.nav_emulators, R.drawable.ic_nav_emulators),
    SETTINGS(R.string.nav_settings, R.drawable.ic_nav_settings),
}
