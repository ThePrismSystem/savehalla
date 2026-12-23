package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode

/** "Back up only" or "Two-way sync", for Settings and the setup's last step. */
@Composable
fun ModeChoice(
    mode: SyncMode,
    onChange: (SyncMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = SyncMode.entries
    EvenSegments(
        options.map { stringResource(modeName(it)) },
        options.indexOf(mode),
        modifier,
    ) { onChange(options[it]) }
}

fun modeName(mode: SyncMode) =
    when (mode) {
        SyncMode.BACKUP_ONLY -> R.string.mode_backup
        SyncMode.TWO_WAY -> R.string.mode_two_way
    }

fun modeDetail(mode: SyncMode) =
    when (mode) {
        SyncMode.BACKUP_ONLY -> R.string.mode_backup_detail
        SyncMode.TWO_WAY -> R.string.mode_two_way_detail
    }
