package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.library.ScanProgress
import io.github.theprismsystem.savehalla.core.setup.FirstSync
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The first sync as it goes: the scan of the game folders, then the emulators' saves. */
@Composable
internal fun ColumnScope.FirstSyncStep(sync: FirstSync) {
    val scan = sync.scan
    Body(stringResource(R.string.setup_first_body))
    if (scan != null) {
        Bar(scan.fraction)
        Body(scanText(scan))
    } else {
        Bar(if (sync.emulators == 0) 0f else sync.synced.toFloat() / sync.emulators)
        Body(
            pluralStringResource(R.plurals.setup_first_emulators, sync.emulators, sync.synced, sync.emulators),
        )
    }
}

@Composable
private fun scanText(scan: ScanProgress): String {
    val text = if (scan.reading) R.plurals.setup_first_games else R.plurals.setup_first_files
    return pluralStringResource(text, scan.total, scan.done, scan.total)
}

@Composable
private fun Bar(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth(),
        color = Tokens.Primary,
        trackColor = Tokens.Surface,
    )
}
