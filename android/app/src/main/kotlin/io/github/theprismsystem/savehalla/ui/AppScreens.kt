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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.theprismsystem.savehalla.core.setup.SetupStep
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.ui.conflict.ConflictScreen
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsScreen
import io.github.theprismsystem.savehalla.ui.games.WhichCoreScreen
import io.github.theprismsystem.savehalla.ui.games.WhichGameScreen
import io.github.theprismsystem.savehalla.ui.games.WhichSaveScreen
import io.github.theprismsystem.savehalla.ui.settings.LicencesScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsActions
import io.github.theprismsystem.savehalla.ui.settings.SettingsScreen
import io.github.theprismsystem.savehalla.ui.settings.UpdateActions
import io.github.theprismsystem.savehalla.ui.settings.UploadSignInScreen
import io.github.theprismsystem.savehalla.ui.setup.DataActions
import io.github.theprismsystem.savehalla.ui.setup.SetupActions
import io.github.theprismsystem.savehalla.ui.setup.SetupRoute
import io.github.theprismsystem.savehalla.ui.setup.SetupUiState
import io.github.theprismsystem.savehalla.ui.share.WhichSavesScreen
import io.github.theprismsystem.savehalla.ui.shell.AppShell
import io.github.theprismsystem.savehalla.ui.shell.Destination
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import io.github.theprismsystem.savehalla.ui.update.UpdateScreen
import io.github.theprismsystem.savehalla.ui.update.UpdateViewModel
import io.github.theprismsystem.savehalla.ui.update.WhatsNewScreen
import java.util.concurrent.atomic.AtomicBoolean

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
                models.asks.open(next)
            }
        }
    }
}

/** The three destinations, or what opens over them: a question or a sign-in. */
@Composable
fun AppScreens(models: AppModels) {
    val pickFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { models.settings.addFolder(it.toString()) }
        }
    val addFolder = { pickFolder.launch(null) }
    var destination by rememberSaveable { mutableStateOf(Destination.STATUS) }
    var licences by rememberSaveable { mutableStateOf(false) }
    OnNotificationTap {
        licences = false
        destination = Destination.STATUS
    }
    // Keeps what the player searched for and opened while something is over the screen.
    val screens = rememberSaveableStateHolder()
    when {
        overlayShown(models.asks) || updateShown(models.update) -> Unit
        licences -> Surface(color = Tokens.Ground) { LicencesScreen { licences = false } }
        else -> {
            val mode by models.settings.syncMode.collectAsStateWithLifecycle()
            AppShell(destination, { destination = it }, mode) {
                screens.SaveableStateProvider(destination) {
                    Destinations(models, destination, addFolder) { licences = true }
                }
            }
        }
    }
}

/** Shows what the last automatic update changed, or the changelog of a new version, and says whether it did. */
@Composable
private fun updateShown(updates: UpdateViewModel): Boolean {
    val state by updates.state.collectAsStateWithLifecycle()
    val now = state
    when {
        now?.whatsNew != null -> Surface(color = Tokens.Ground) { WhatsNewScreen(now, updates::closeWhatsNew) }
        now?.open == true -> Surface(color = Tokens.Ground) { UpdateScreen(now, updates::install, updates::later) }
    }
    return now != null && (now.whatsNew != null || now.open)
}

/** Shows the first of the open overlays, if any, and says whether it did. */
@Composable
private fun overlayShown(asks: Asks): Boolean {
    val upload by asks.uploads.state.collectAsStateWithLifecycle()
    val conflict by asks.conflict.state.collectAsStateWithLifecycle()
    val signIn = upload.signIn
    val choice = conflict
    when {
        signIn != null -> {
            val flow = asks.uploads.signIn
            val actions =
                SetupActions(flow::address, flow::check, flow::newCode, flow::tryAgain, onUseHttp = flow::useHttp)
            Surface(color = Tokens.Ground) { UploadSignInScreen(signIn, actions, asks.uploads::close) }
        }
        choice != null -> {
            val now = remember(choice.key) { System.currentTimeMillis() }
            Surface(color = Tokens.Ground) { ConflictScreen(choice, now, asks.conflict::answer, asks.conflict::close) }
        }
    }
    return signIn != null || choice != null || questionShown(asks.questions)
}

/** Shows the first of the open [questions], if any, and says whether it did. */
@Composable
private fun questionShown(questions: Questions): Boolean {
    val which by questions.which.state.collectAsStateWithLifecycle()
    val core by questions.core.state.collectAsStateWithLifecycle()
    val save by questions.save.state.collectAsStateWithLifecycle()
    val saves by questions.saves.state.collectAsStateWithLifecycle()
    val game = which
    val played = core
    val different = saves
    val owned = save
    when {
        game != null ->
            Surface(color = Tokens.Ground) {
                WhichGameScreen(game, questions.which::answer, questions.which::close)
            }
        played != null ->
            Surface(color = Tokens.Ground) {
                WhichCoreScreen(played, questions.core::answer, questions.core::close)
            }
        owned != null ->
            Surface(color = Tokens.Ground) {
                WhichSaveScreen(owned, questions.save::answer, questions.save::close)
            }
        different != null -> {
            val now = remember(different) { System.currentTimeMillis() }
            Surface(color = Tokens.Ground) {
                WhichSavesScreen(different, now, questions.saves::answer, questions.saves::close)
            }
        }
    }
    return listOfNotNull(game, played, owned, different).isNotEmpty()
}

@Composable
private fun Destinations(
    models: AppModels,
    destination: Destination,
    addFolder: () -> Unit,
    onLicences: () -> Unit,
) {
    when (destination) {
        Destination.STATUS -> Status(models, addFolder)
        Destination.EMULATORS -> {
            val ask = whileShown(models.asks.questions.saves::open)
            val state by models.emulators.state.collectAsStateWithLifecycle()
            state?.let {
                EmulatorsScreen(
                    it,
                    EmulatorsActions(
                        models.emulators::watch,
                        models.emulators::profile,
                        models.emulators::watchAll,
                    ) { on -> models.emulators.keepSame(on, ask) },
                )
            }
        }
        Destination.SETTINGS -> Settings(models, addFolder, onLicences)
    }
}

/** [action], but nothing once the player left the screen: no question may open over another one. */
@Composable
private fun whileShown(action: () -> Unit): () -> Unit {
    val shown = remember { AtomicBoolean(true) }
    DisposableEffect(Unit) { onDispose { shown.set(false) } }
    return { if (shown.get()) action() }
}

@Composable
private fun Status(
    models: AppModels,
    addFolder: () -> Unit,
) {
    val context = LocalContext.current
    val state by models.status.state.collectAsStateWithLifecycle()
    val mode by models.settings.syncMode.collectAsStateWithLifecycle()
    val elsewhere by models.status.panelElsewhere.collectAsStateWithLifecycle()
    val update by models.update.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        models.status.shown(true)
        onDispose { models.status.shown(false) }
    }
    state?.let { current ->
        StatusScreen(
            current,
            StatusActions(
                onFocusGame = models.status::focus,
                onOpen = models.asks::open,
                onOlderSaves = models.asks::openOlder,
                onAnswerNext = { current.needs.firstOrNull()?.let(models.asks::open) },
                onUploadNow = models.status::uploadNow,
                onPickCore = models.asks.questions.core::open,
                onMoveSave = models.asks.questions.save::open,
                onForgetCore = models.asks.questions.core::forget,
                onStartHelper = { models.status.startHelper() },
                onStartFile = { models.status.startHelper(StartFile.STARTER) },
                onAllowFiles = { openFilesAccess(context) },
                onAllowNotifications = { openNotificationSettings(context) },
                onAddFolder = addFolder,
                panel = models.status.panel,
            ),
            mode = mode,
            panelElsewhere = elsewhere,
            onUpdate = models.update::open.takeIf { update?.ready == true },
        )
    }
}

@Composable
private fun Settings(
    models: AppModels,
    addFolder: () -> Unit,
    onLicences: () -> Unit,
) {
    val state by models.settings.state.collectAsStateWithLifecycle()
    val uploads by models.asks.uploads.state
        .collectAsStateWithLifecycle()
    val update by models.update.state.collectAsStateWithLifecycle()
    val settings = models.settings
    val context = LocalContext.current
    val pickDataFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { settings.data.pick(it.toString()) }
        }
    state?.let {
        SettingsScreen(
            it.copy(uploads = uploads, update = update),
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
                { settings.restartHelper() },
                settings::mode,
                models.asks.uploads::turn,
                settings.data::keepBackups,
                onLicences,
                DataActions(
                    onKeepPrivate = settings.data::keepPrivate,
                    onChoose = { pickDataFolder.launch(null) },
                    onAllowFiles = { openFilesAccess(context) },
                ),
                UpdateActions(models.update::check, models.update::open, models.update::auto),
                onStartFile = { settings.restartHelper(fromFile = true) },
            ),
        )
    }
}
