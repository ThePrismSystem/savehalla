package io.github.theprismsystem.savehalla.ui.update

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.update.Release
import io.github.theprismsystem.savehalla.core.update.UpdateProblem
import io.github.theprismsystem.savehalla.core.update.UpdateStep
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Locale

private const val MEGABYTE = 1_000_000.0

internal fun problemText(problem: UpdateProblem): Int =
    when (problem) {
        UpdateProblem.UNREACHABLE -> R.string.update_err_unreachable
        UpdateProblem.BUSY -> R.string.update_err_busy
        UpdateProblem.UNUSABLE -> R.string.update_err_unusable
        UpdateProblem.NOT_WRITTEN -> R.string.update_err_not_written
        UpdateProblem.CHECKSUM -> R.string.update_err_checksum
        UpdateProblem.NOT_OURS -> R.string.update_err_not_ours
        UpdateProblem.NOT_INSTALLED -> R.string.update_err_not_installed
        UpdateProblem.WORKING -> R.string.update_err_working
    }

internal fun megabytes(bytes: Long): String = String.format(Locale.getDefault(), "%.1f", bytes / MEGABYTE)

/** The day [release] came out, or null when GitHub's time can't be read. */
@Composable
internal fun releaseDate(release: Release): String? {
    val context = LocalContext.current
    val ms =
        try {
            Instant.parse(release.publishedAt).toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
    return ms?.let { DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE) }
}

/** "Today, 7:05 AM", or with the date for another day. */
@Composable
internal fun dateAndTime(
    ms: Long,
    now: Long,
): String =
    DateUtils
        .getRelativeDateTimeString(
            LocalContext.current,
            ms,
            DateUtils.DAY_IN_MILLIS,
            maxOf(DateUtils.WEEK_IN_MILLIS, now - ms),
            0,
        ).toString()

@Composable
internal fun stepText(
    step: UpdateStep,
    version: String,
): String =
    when (step) {
        UpdateStep.Checking -> stringResource(R.string.update_checking)
        is UpdateStep.Downloading ->
            stringResource(R.string.update_downloading, version, megabytes(step.bytes), megabytes(step.size))
        UpdateStep.Installing -> stringResource(R.string.update_installing, version)
    }

@Composable
internal fun StepProgress(
    step: UpdateStep,
    version: String,
) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(stepText(step, version), style = MaterialTheme.typography.bodySmall, color = Tokens.Text)
    ProgressBar(step, Modifier.fillMaxWidth())
}

@Composable
internal fun ProgressBar(
    step: UpdateStep,
    modifier: Modifier,
) {
    if (step is UpdateStep.Downloading && step.size > 0) {
        val done = step.bytes.toFloat() / step.size
        LinearProgressIndicator({ done }, modifier, Tokens.Primary, Tokens.OutlineVariant, drawStopIndicator = {})
    } else {
        LinearProgressIndicator(modifier, Tokens.Primary, Tokens.OutlineVariant)
    }
}
