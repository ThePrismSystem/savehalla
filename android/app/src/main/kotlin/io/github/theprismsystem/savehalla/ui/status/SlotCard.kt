package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** One side of a question about two saves. */
@Composable
internal fun SlotCard(
    label: String,
    atMs: Long?,
    footer: String?,
    now: Long,
    modifier: Modifier,
    noDate: Int = R.string.slot_empty,
) {
    Column(modifier.background(Tokens.Selected, RoundedCornerShape(8.dp)).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Tokens.TextSecondary)
        if (atMs != null) {
            Text(
                slotTime(atMs, now),
                style = MaterialTheme.typography.headlineSmall,
                color = Tokens.Text,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            Text(
                stringResource(noDate),
                Modifier.padding(vertical = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.TextSecondary,
            )
        }
        footer?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Tokens.TextSecondary) }
    }
}
