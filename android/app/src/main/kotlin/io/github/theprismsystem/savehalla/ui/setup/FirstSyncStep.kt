package io.github.theprismsystem.savehalla.ui.setup

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.library.ScanProgress
import io.github.theprismsystem.savehalla.core.setup.EmulatorProgress
import io.github.theprismsystem.savehalla.core.setup.FirstSync
import io.github.theprismsystem.savehalla.core.setup.SyncPhase
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The first sync as it goes: the scan of the game folders or the emulators done, then each emulator. */
@Composable
internal fun ColumnScope.FirstSyncStep(sync: FirstSync) {
    val scan = sync.scan
    // RomM can leave out how many games it has.
    val listing = sync.listing?.takeIf { it.total > 0 }
    Body(stringResource(R.string.setup_first_body))
    if (scan != null) {
        Progress(scan.fraction, scanText(scan))
    }
    if (listing != null) {
        Progress(
            listing.fraction,
            pluralStringResource(R.plurals.setup_first_listing, listing.total, listing.done, listing.total),
        )
    }
    if (scan == null && listing == null) {
        Progress(
            if (sync.emulators == 0) 0f else sync.synced.toFloat() / sync.emulators,
            pluralStringResource(R.plurals.setup_first_emulators, sync.emulators, sync.synced, sync.emulators),
        )
    }
    val waitsFor =
        when {
            scan != null -> R.string.first_sync_scan
            sync.listing != null -> R.string.first_sync_listing
            else -> R.string.first_sync_settings
        }
    Column { sync.progress.forEach { ProgressRow(it, waitsFor) } }
}

/** An emulator with what its first sync does now, or how it ended. */
@Composable
private fun ProgressRow(
    emulator: EmulatorProgress,
    @StringRes waitsFor: Int,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .bottomDivider()
            .padding(vertical = 8.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            emulator.name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = if (emulator.phase == SyncPhase.WAITING) Tokens.TextSecondary else Tokens.Text,
        )
        Text(
            phaseText(emulator, waitsFor),
            Modifier.weight(2f),
            style = MaterialTheme.typography.bodyMedium,
            color =
                when (emulator.phase) {
                    SyncPhase.RUNNING -> Tokens.Text
                    SyncPhase.DONE -> Tokens.Primary
                    SyncPhase.PROBLEM -> Tokens.Error
                    else -> Tokens.TextSecondary
                },
        )
    }
}

@Composable
private fun phaseText(
    emulator: EmulatorProgress,
    @StringRes waitsFor: Int,
): String =
    when (emulator.phase) {
        SyncPhase.WAITING -> stringResource(R.string.first_sync_waiting)
        SyncPhase.LATER -> stringResource(R.string.first_sync_later)
        SyncPhase.PROBLEM -> stringResource(R.string.first_sync_problem)
        SyncPhase.DONE -> stringResource(R.string.first_sync_done)
        SyncPhase.RUNNING ->
            when (val step = emulator.step) {
                null -> stringResource(waitsFor)
                is SyncStep.Finding ->
                    pluralStringResource(
                        R.plurals.first_sync_finding,
                        step.total,
                        step.done,
                        step.total,
                    )
                is SyncStep.InRomm -> stringResource(R.string.first_sync_in_romm, step.done, step.total)
                is SyncStep.Reading -> stringResource(R.string.first_sync_reading, step.file)
                is SyncStep.Sending -> stringResource(R.string.first_sync_sending, step.done, step.total)
            }
    }

@Composable
private fun scanText(scan: ScanProgress): String {
    val text = if (scan.reading) R.plurals.setup_first_games else R.plurals.setup_first_files
    return pluralStringResource(text, scan.total, scan.done, scan.total)
}

/** What is under way, with its bar right under it: two can run at the same time. */
@Composable
private fun Progress(
    fraction: Float,
    text: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
            color = Tokens.Primary,
            trackColor = Tokens.Surface,
        )
    }
}
