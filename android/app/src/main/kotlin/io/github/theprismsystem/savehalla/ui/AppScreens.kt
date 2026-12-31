package io.github.theprismsystem.savehalla.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.theprismsystem.savehalla.core.setup.SetupStep
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.conflict.ConflictScreen
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsScreen
import io.github.theprismsystem.savehalla.ui.games.GamesActions
import io.github.theprismsystem.savehalla.ui.games.GamesScreen
import io.github.theprismsystem.savehalla.ui.games.WhichGameScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsActions
import io.github.theprismsystem.savehalla.ui.settings.SettingsScreen
import io.github.theprismsystem.savehalla.ui.settings.UploadSignInScreen
import io.github.theprismsystem.savehalla.ui.setup.DataActions
import io.github.theprismsystem.savehalla.ui.setup.SetupActions
import io.github.theprismsystem.savehalla.ui.setup.SetupRoute
import io.github.theprismsystem.savehalla.ui.setup.SetupUiState
import io.github.theprismsystem.savehalla.ui.shell.AppShell
import io.github.theprismsystem.savehalla.ui.shell.Destination
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import io.github.theprismsystem.savehalla.ui.versions.VersionsActions
import io.github.theprismsystem.savehalla.ui.versions.VersionsScreen

/** First setup until backups have started, then the app's screens. */
@Composable
fun SaveHallaRoot(models: AppModels) {
    val setup by models.setup.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { models.setup.refresh() }
    val current = setup
    when {
        current == null -> Surface(Modifier.fillMaxSize(), color = Tokens.Ground) {}
        current.step == SetupStep.DONE -> AppScreens(models)
        current.step == SetupStep.FIRST_SYNC -> FirstSyncScreens(models, current)
        else -> SetupRoute(current, models.setup, models.emulators)
    }
}

/** The first sync, then its questions one after another, then the app. */
@Composable
private fun FirstSyncScreens(
    models: AppModels,
    state: SetupUiState,
) {
    var asked by rememberSaveable { mutableStateOf(emptySet<String>()) }
    // The question that was opened and isn't on screen yet.
    var opening by remember { mutableStateOf<String?>(null) }
    val sync = state.firstSync
    val asking = overlayShown(models.asks)
    if (!asking) SetupRoute(state, models.setup, models.emulators)
    LaunchedEffect(sync, asking, opening) {
        val next = sync.nextAfter(asked)
        when {
            asking -> opening = null
            !sync.finished || sync.questions.any { it.key == opening } -> Unit
            next == null -> models.setup.proceed()
            else -> {
                asked += next.key
                opening = next.key
                ask(models.asks, next)
            }
        }
    }
}

/** The four destinations, or what opens over them: a question, a game's versions, or a sign-in. */
@Composable
fun AppScreens(models: AppModels) {
    val pickFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { models.settings.addFolder(it.toString()) }
        }
    val addFolder = { pickFolder.launch(null) }
    var destination by rememberSaveable { mutableStateOf(Destination.STATUS) }
    if (!overlayShown(models.asks)) {
        val mode by models.settings.syncMode.collectAsStateWithLifecycle()
        AppShell(destination, { destination = it }, mode) { Destinations(models, destination, addFolder) }
    }
}

/** Shows the first of the open overlays, if any, and says whether it did. */
@Composable
private fun overlayShown(asks: Asks): Boolean {
    val upload by asks.uploads.state.collectAsStateWithLifecycle()
    val question by asks.which.state.collectAsStateWithLifecycle()
    val versions by asks.versions.state.collectAsStateWithLifecycle()
    val conflict by asks.conflict.state.collectAsStateWithLifecycle()
    val signIn = upload.signIn
    val open = question
    val shown = versions
    val choice = conflict
    when {
        signIn != null -> {
            val flow = asks.uploads.signIn
            val actions =
                SetupActions(flow::address, flow::check, flow::newCode, flow::tryAgain, onUseHttp = flow::useHttp)
            Surface(color = Tokens.Ground) { UploadSignInScreen(signIn, actions, asks.uploads::close) }
        }
        open != null -> Surface(color = Tokens.Ground) { WhichGameScreen(open, asks.which::answer, asks.which::close) }
        shown != null ->
            Surface(color = Tokens.Ground) {
                VersionsScreen(
                    shown,
                    VersionsActions(asks.versions::restore, asks.versions::close, asks.versions::restoreCopy),
                )
            }
        choice != null -> {
            val now = remember(choice.key) { System.currentTimeMillis() }
            Surface(color = Tokens.Ground) { ConflictScreen(choice, now, asks.conflict::answer, asks.conflict::close) }
        }
    }
    return signIn != null || open != null || shown != null || choice != null
}

@Composable
private fun Destinations(
    models: AppModels,
    destination: Destination,
    addFolder: () -> Unit,
) {
    val asks = models.asks
    when (destination) {
        Destination.STATUS -> Status(models)
        Destination.GAMES -> {
            val state by models.games.state.collectAsStateWithLifecycle()
            state?.let {
                GamesScreen(it, GamesActions(models.games::filter, asks.which::open, addFolder, asks.versions::open))
            }
        }
        Destination.EMULATORS -> {
            val state by models.emulators.state.collectAsStateWithLifecycle()
            state?.let {
                EmulatorsScreen(it, EmulatorsActions(models.emulators::watch, models.emulators::profile))
            }
        }
        Destination.SETTINGS -> Settings(models, addFolder)
    }
}

@Composable
private fun Status(models: AppModels) {
    val context = LocalContext.current
    val state by models.status.state.collectAsStateWithLifecycle()
    val elsewhere by models.status.panelElsewhere.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        models.status.shown(true)
        onDispose { models.status.shown(false) }
    }
    state?.let { current ->
        StatusScreen(
            current,
            StatusActions(
                onFocusGame = models.status::focus,
                onOpen = { row -> ask(models.asks, row) },
                onAnswerNext = { current.needs.firstOrNull()?.let { ask(models.asks, it) } },
                onUploadNow = models.status::uploadNow,
                onStartHelper = models.status::startHelper,
                onAllowFiles = { openFilesAccess(context) },
                onAllowNotifications = { openNotificationSettings(context) },
            ),
            panelElsewhere = elsewhere,
        )
    }
}

/** Opens the question a row asks, if it asks one. */
private fun ask(
    asks: Asks,
    row: StatusRow,
) {
    when (row.kind) {
        RowKind.WHICH_GAME -> asks.which.open(row.path)
        RowKind.CONFLICT -> row.conflict?.let(asks.conflict::open)
        else -> Unit
    }
}

@Composable
private fun Settings(
    models: AppModels,
    addFolder: () -> Unit,
) {
    val state by models.settings.state.collectAsStateWithLifecycle()
    val uploads by models.asks.uploads.state
        .collectAsStateWithLifecycle()
    val settings = models.settings
    val context = LocalContext.current
    val pickDataFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { settings.data.pick(it.toString()) }
        }
    state?.let {
        SettingsScreen(
            it.copy(uploads = uploads),
            SettingsActions(
                settings::notification,
                settings::keepVersions,
                settings::startAtBoot,
                addFolder,
                { path -> settings.changeFolders { remove(path) } },
                { settings.changeFolders(check = true) { lookAgain() } },
                {
                    settings.signOut()
                    models.setup.refresh()
                },
                settings::restartHelper,
                settings::mode,
                models.asks.uploads::turn,
                settings.data::keepBackups,
                DataActions(
                    onKeepPrivate = settings.data::keepPrivate,
                    onChoose = { pickDataFolder.launch(null) },
                    onAllowFiles = { openFilesAccess(context) },
                ),
            ),
        )
    }
}
