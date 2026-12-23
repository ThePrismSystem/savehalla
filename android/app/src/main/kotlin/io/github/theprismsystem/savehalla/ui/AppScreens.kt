package io.github.theprismsystem.savehalla.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.theprismsystem.savehalla.core.setup.SetupStep
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsScreen
import io.github.theprismsystem.savehalla.ui.games.GamesActions
import io.github.theprismsystem.savehalla.ui.games.GamesScreen
import io.github.theprismsystem.savehalla.ui.games.WhichGameScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsActions
import io.github.theprismsystem.savehalla.ui.settings.SettingsScreen
import io.github.theprismsystem.savehalla.ui.setup.SetupRoute
import io.github.theprismsystem.savehalla.ui.shell.AppShell
import io.github.theprismsystem.savehalla.ui.shell.Destination
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** First setup until backups have started, then the app's screens. */
@Composable
fun SaveHallaRoot(models: AppModels) {
    val setup by models.setup.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { models.setup.refresh() }
    val current = setup
    when {
        current == null -> Surface(Modifier.fillMaxSize(), color = Tokens.Ground) {}
        current.step == SetupStep.DONE -> AppScreens(models)
        else -> SetupRoute(current, models.setup, models.emulators)
    }
}

/** The four destinations, with "Which game is this?" over them while a question is open. */
@Composable
fun AppScreens(models: AppModels) {
    val question by models.which.state.collectAsStateWithLifecycle()
    val pickFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { models.settings.addFolder(it.toString()) }
        }
    val addFolder = { pickFolder.launch(null) }
    var destination by rememberSaveable { mutableStateOf(Destination.STATUS) }
    val open = question
    if (open != null) {
        Surface(color = Tokens.Ground) { WhichGameScreen(open, models.which::answer, models.which::close) }
    } else {
        AppShell(destination, { destination = it }) {
            when (destination) {
                Destination.STATUS -> Status(models)
                Destination.GAMES -> {
                    val state by models.games.state.collectAsStateWithLifecycle()
                    state?.let { GamesScreen(it, GamesActions(models.games::filter, models.which::open, addFolder)) }
                }
                Destination.EMULATORS -> {
                    val state by models.emulators.state.collectAsStateWithLifecycle()
                    state?.let {
                        EmulatorsScreen(
                            it,
                            EmulatorsActions(models.emulators::watch, models.emulators::profile),
                        )
                    }
                }
                Destination.SETTINGS -> {
                    val state by models.settings.state.collectAsStateWithLifecycle()
                    val settings = models.settings
                    state?.let {
                        SettingsScreen(
                            it,
                            SettingsActions(
                                settings::notification,
                                settings::keepVersions,
                                settings::startAtBoot,
                                addFolder,
                                settings::removeFolder,
                                {
                                    settings.signOut()
                                    models.setup.refresh()
                                },
                                settings::restartHelper,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Status(models: AppModels) {
    val state by models.status.state.collectAsStateWithLifecycle()
    state?.let { current ->
        StatusScreen(
            current,
            StatusActions(
                onFocusGame = models.status::focus,
                onOpen = { row -> if (row.kind == RowKind.WHICH_GAME) models.which.open(row.path) },
                onAnswerNext = { current.needs.firstOrNull()?.let { models.which.open(it.path) } },
                onUploadNow = models.status::uploadNow,
                onStartHelper = models.status::startHelper,
            ),
        )
    }
}
