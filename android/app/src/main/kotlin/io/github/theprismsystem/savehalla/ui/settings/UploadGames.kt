package io.github.theprismsystem.savehalla.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.setup.SetupActions
import io.github.theprismsystem.savehalla.ui.setup.SignInStep
import io.github.theprismsystem.savehalla.ui.setup.SignInUi
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The setting, with why it's off when RomM didn't allow uploads. */
@Composable
internal fun UploadGamesRow(
    uploads: UploadGamesUi,
    onChange: (Boolean) -> Unit,
) {
    val help =
        if (uploads.refused) {
            stringResource(R.string.settings_upload_games_refused)
        } else {
            stringResource(R.string.settings_upload_games_detail)
        }
    SettingRow(
        stringResource(R.string.settings_upload_games),
        help,
        Modifier.toggleable(uploads.on, role = Role.Switch, onValueChange = onChange),
    ) {
        Switch(
            uploads.on,
            null,
            colors = SwitchDefaults.colors(checkedTrackColor = Tokens.Primary, checkedThumbColor = Tokens.Ground),
        )
    }
}

/** The sign-in that asks RomM to allow uploads, over the app until it's done or closed. */
@Composable
fun UploadSignInScreen(
    signIn: SignInUi,
    actions: SetupActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    Column(
        modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(start = 40.dp, end = 40.dp, top = 22.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.settings_upload_games),
            style = MaterialTheme.typography.titleLarge,
            color = Tokens.Text,
        )
        Text(
            stringResource(R.string.settings_upload_games_signin),
            style = MaterialTheme.typography.bodyMedium,
            color = Tokens.TextSecondary,
        )
        SignInStep(signIn, actions)
        TextButton(onClose) { Text(stringResource(R.string.action_cancel), color = Tokens.TextSecondary) }
    }
}
