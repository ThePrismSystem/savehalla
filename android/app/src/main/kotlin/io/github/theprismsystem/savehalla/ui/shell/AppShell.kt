package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The navigation rail, the title row with the sync mode, and the current screen. */
@Composable
fun AppShell(
    current: Destination,
    onNavigate: (Destination) -> Unit,
    mode: SyncMode,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(modifier.fillMaxSize().background(Tokens.Ground)) {
        NavigationRail(
            modifier = Modifier.width(84.dp),
            containerColor = Tokens.Rail,
            contentColor = Tokens.TextSecondary,
        ) {
            Spacer(Modifier.padding(top = 6.dp))
            Destination.entries.forEach { destination ->
                NavigationRailItem(
                    selected = destination == current,
                    onClick = { onNavigate(destination) },
                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                    label = { Text(stringResource(destination.label), style = MaterialTheme.typography.labelMedium) },
                    colors =
                        NavigationRailItemDefaults.colors(
                            selectedIconColor = Tokens.Text,
                            selectedTextColor = Tokens.Text,
                            indicatorColor = Tokens.OutlineVariant,
                            unselectedIconColor = Tokens.TextSecondary,
                            unselectedTextColor = Tokens.TextSecondary,
                        ),
                )
            }
        }
        Column(
            Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
                .padding(start = 24.dp, end = 24.dp, top = 14.dp),
        ) {
            // Status has more on its title row, so it draws its own.
            if (current != Destination.STATUS) TitleRow(mode)
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
internal fun TitleRow(
    mode: SyncMode,
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 34.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Tokens.Text)
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Tokens.Ground,
            border = BorderStroke(1.dp, Tokens.Outline),
        ) {
            Text(
                stringResource(modeName(mode)),
                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
            )
        }
        end()
    }
}
