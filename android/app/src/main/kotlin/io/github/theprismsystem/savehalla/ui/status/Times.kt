package io.github.theprismsystem.savehalla.ui.status

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import android.text.format.DateFormat as AndroidDateFormat

/** The time for today, in the device's 12- or 24-hour setting. The month and day for other days. */
@Composable
internal fun time(
    ms: Long,
    now: Long,
): String {
    val context = LocalContext.current
    return if (sameDay(ms, now)) {
        AndroidDateFormat.getTimeFormat(context).format(Date(ms))
    } else {
        DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

/** The day and time of [ms], for what isn't about to happen. */
internal fun Context.dateOf(ms: Long): String =
    DateUtils.formatDateTime(
        this,
        ms,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
    )

/** [time] for a slot's large numbers, with the AM or PM marker set small so it stays on one line. */
@Composable
internal fun slotTime(
    ms: Long,
    now: Long,
): AnnotatedString {
    val text = time(ms, now)
    if (!sameDay(ms, now)) return AnnotatedString(text)
    val iterator = AndroidDateFormat.getTimeFormat(LocalContext.current).formatToCharacterIterator(Date(ms))
    var marker: IntRange? = null
    while (marker == null && iterator.index < iterator.endIndex) {
        if (iterator.getAttribute(DateFormat.Field.AM_PM) != null) marker = iterator.runStart until iterator.runLimit
        iterator.index = iterator.runLimit
    }
    return buildAnnotatedString {
        append(text)
        marker?.let { addStyle(SpanStyle(fontSize = MARKER_EM.em), it.first, it.last + 1) }
    }
}

private fun sameDay(
    a: Long,
    b: Long,
): Boolean {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(a).atZone(zone).toLocalDate() == Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
}

private const val MARKER_EM = 0.5f
