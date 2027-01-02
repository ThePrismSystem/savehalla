package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.setup.FirstSync
import io.github.theprismsystem.savehalla.core.setup.SetupStep
import io.github.theprismsystem.savehalla.core.signin.ServerCheckResult
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsUiState
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Where RomM sign-in stands. */
sealed interface SignInUi {
    /**
     * Typing the address. [error] is why the last one didn't work. [httpOffer] is the http address
     * to offer when one typed without a scheme got no answer over https.
     */
    data class Address(
        val text: String,
        val error: ServerCheckResult? = null,
        val checking: Boolean = false,
        val httpOffer: String? = null,
    ) : SignInUi

    /** Waiting while the player approves [code] at [link], which carries it. */
    data class Code(
        val code: DeviceCode,
        val link: String,
    ) : SignInUi

    data class Expired(
        val server: String,
    ) : SignInUi

    data class Denied(
        val server: String,
    ) : SignInUi
}

/** The starters this device has (null while looking), and how the last start went. */
data class HelperUi(
    val starters: List<String>? = null,
    val starting: Boolean = false,
    val problem: LaunchResult? = null,
) {
    /** Without the steps for a start file that SaveHalla deleted. */
    fun withoutStartFile() = if (problem is LaunchResult.NeedsPlayer) copy(problem = null) else this
}

data class GamesUi(
    val filesAccess: Boolean,
    val folders: List<String>,
    val folderError: Boolean,
)

data class SetupUiState(
    val step: SetupStep,
    val signIn: SignInUi,
    val helper: HelperUi,
    val games: GamesUi,
    /** Whether the step on screen is done, so Continue can move on. */
    val canContinue: Boolean,
    val mode: SyncMode = SyncMode.BACKUP_ONLY,
    val firstSync: FirstSync = FirstSync(),
    val data: DataUi = DataUi(),
)

data class SetupActions(
    val onAddress: (String) -> Unit = {},
    val onCheck: () -> Unit = {},
    val onNewCode: () -> Unit = {},
    val onTryAgain: () -> Unit = {},
    val onStartHelper: (String) -> Unit = {},
    val onAllowFiles: () -> Unit = {},
    val onAddFolder: () -> Unit = {},
    val onRemoveFolder: (String) -> Unit = {},
    val onContinue: () -> Unit = {},
    val onStart: () -> Unit = {},
    val onMode: (SyncMode) -> Unit = {},
    val onUseHttp: () -> Unit = {},
    val data: DataActions = DataActions(),
)

private val STEPS =
    listOf(
        SetupStep.DATA to R.string.setup_data_title,
        SetupStep.SIGN_IN to R.string.setup_signin_title,
        SetupStep.HELPER to R.string.setup_helper_title,
        SetupStep.GAMES to R.string.setup_games_title,
        SetupStep.EMULATORS to R.string.setup_emulators_title,
        SetupStep.START to R.string.setup_start_title,
        SetupStep.FIRST_SYNC to R.string.setup_first_title,
    )
private const val WIDE_DP = 760
private const val PAGE_DP = 680

/** First setup: the steps on the left on a wide screen, the step on screen on the right. */
@Composable
fun SetupFlow(
    state: SetupUiState,
    actions: SetupActions,
    emulators: EmulatorsUiState?,
    emulatorActions: EmulatorsActions,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxSize(), color = Tokens.Ground) {
        BoxWithConstraints(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 32.dp, vertical = 24.dp),
        ) {
            if (maxWidth >= WIDE_DP.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    Column(Modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Intro()
                        StepList(state.step)
                    }
                    Page(state, actions, emulators, emulatorActions, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Intro()
                    Page(state, actions, emulators, emulatorActions, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Intro() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Tokens.Text)
        Text(
            stringResource(R.string.setup_intro),
            style = MaterialTheme.typography.bodySmall,
            color = Tokens.TextSecondary,
        )
    }
}

@Composable
private fun StepList(current: SetupStep) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        STEPS.forEachIndexed { index, (step, title) ->
            val done = step < current
            val here = step == current
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    Modifier.size(26.dp),
                    shape = CircleShape,
                    color = if (done) Tokens.Primary else Tokens.Ground,
                    border = BorderStroke(1.5.dp, if (done || here) Tokens.Primary else Tokens.Outline),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color =
                                if (done) {
                                    Tokens.Ground
                                } else if (here) {
                                    Tokens.Text
                                } else {
                                    Tokens.TextSecondary
                                },
                        )
                    }
                }
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (here) FontWeight.Medium else FontWeight.Normal,
                    color = if (here) Tokens.Text else Tokens.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun Page(
    state: SetupUiState,
    actions: SetupActions,
    emulators: EmulatorsUiState?,
    emulatorActions: EmulatorsActions,
    modifier: Modifier,
) {
    val title = STEPS.firstOrNull { it.first == state.step }?.second ?: return
    Column(modifier.fillMaxSize().widthIn(max = PAGE_DP.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.displaySmall, color = Tokens.Text)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (state.step == SetupStep.EMULATORS) {
                EmulatorsStep(emulators, emulatorActions)
            } else {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (state.step) {
                        SetupStep.DATA -> DataStep(state.data, actions.data)
                        SetupStep.SIGN_IN -> SignInStep(state.signIn, actions)
                        SetupStep.HELPER -> HelperStep(state.helper, actions.onStartHelper)
                        SetupStep.GAMES -> GamesStep(state.games, actions)
                        SetupStep.FIRST_SYNC -> FirstSyncStep(state.firstSync)
                        else -> StartStep(state.mode, actions.onMode)
                    }
                }
            }
        }
        BottomButton(state, actions)
    }
}

@Composable
private fun BottomButton(
    state: SetupUiState,
    actions: SetupActions,
) {
    when (state.step) {
        SetupStep.GAMES, SetupStep.EMULATORS ->
            PrimaryButton(stringResource(R.string.action_continue), actions.onContinue, enabled = state.canContinue)
        SetupStep.START -> PrimaryButton(stringResource(R.string.action_start_backing_up), actions.onStart)
        SetupStep.FIRST_SYNC -> PrimaryButton(stringResource(R.string.action_go_to_status), actions.onContinue)
        else -> Unit
    }
}

@Composable
internal fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick,
        modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Tokens.Primary, contentColor = Tokens.Ground),
    ) { Text(label) }
}

@Composable
internal fun ColumnScope.Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)
}

@Composable
internal fun Problem(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Tokens.Error)
}
