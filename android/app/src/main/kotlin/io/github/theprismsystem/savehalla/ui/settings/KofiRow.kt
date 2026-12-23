package io.github.theprismsystem.savehalla.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The last row: opens the author's Ko-fi page, or says no browser can. */
@Composable
internal fun KofiRow() {
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable {
                noBrowser =
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, KOFI_URL.toUri()))
                        false
                    } catch (_: ActivityNotFoundException) {
                        true
                    }
            }.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_kofi), contentDescription = null, tint = Color.Unspecified)
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.settings_support),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Normal,
                color = Tokens.Text,
            )
            Text(
                stringResource(if (noBrowser) R.string.err_no_browser else R.string.settings_support_help),
                style = MaterialTheme.typography.bodySmall,
                color = if (noBrowser) Tokens.Error else Tokens.TextSecondary,
            )
        }
    }
}
