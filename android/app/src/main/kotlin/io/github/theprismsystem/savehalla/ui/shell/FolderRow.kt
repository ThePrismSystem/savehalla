package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** A game folder the player chose, with a button that takes it off the list. */
@Composable
internal fun FolderRow(
    folder: String,
    onRemove: (String) -> Unit,
    style: TextStyle,
    color: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(folder, Modifier.weight(1f), style = style, color = color)
        IconButton({ onRemove(folder) }) {
            Icon(
                painterResource(R.drawable.ic_close),
                stringResource(R.string.action_remove_folder, folder),
                tint = Tokens.TextSecondary,
            )
        }
    }
}
