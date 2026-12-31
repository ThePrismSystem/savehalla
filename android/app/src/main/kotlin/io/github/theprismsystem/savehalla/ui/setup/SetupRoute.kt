package io.github.theprismsystem.savehalla.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsViewModel
import io.github.theprismsystem.savehalla.ui.openFilesAccess

/** First setup wired to the view models and to the Android screens it sends the player to. */
@Composable
fun SetupRoute(
    state: SetupUiState,
    setup: SetupViewModel,
    emulators: EmulatorsViewModel,
) {
    val context = LocalContext.current
    val pickFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { setup.addFolder(it.toString()) }
        }
    val pickDataFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let { setup.data.pick(it.toString()) }
        }
    // Backing up starts whatever the answer. Without the permission the status notification just
    // stays hidden.
    val askNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { setup.start() }
    val start = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            setup.start()
        }
    }
    val emulatorState by emulators.state.collectAsStateWithLifecycle()
    SetupFlow(
        state,
        SetupActions(
            onAddress = setup.signIn::address,
            onCheck = setup.signIn::check,
            onUseHttp = setup.signIn::useHttp,
            onNewCode = setup.signIn::newCode,
            onTryAgain = setup.signIn::tryAgain,
            onStartHelper = setup::startHelper,
            onAllowFiles = { openFilesAccess(context) },
            onAddFolder = { pickFolder.launch(null) },
            onRemoveFolder = setup::removeFolder,
            onContinue = setup::proceed,
            onStart = start,
            onMode = setup::mode,
            data =
                DataActions(
                    onKeepPrivate = setup.data::keepPrivate,
                    onChoose = { pickDataFolder.launch(null) },
                    onAllowFiles = { openFilesAccess(context) },
                    onRestore = setup.data::restore,
                    onStartFresh = setup.data::startFresh,
                    onPickAnother = setup.data::pickAnother,
                ),
        ),
        emulatorState,
        emulatorsActions(emulators, setup::refresh),
    )
}

/** What the player turns on counts for the step's button too. */
private fun emulatorsActions(
    emulators: EmulatorsViewModel,
    refresh: () -> Unit,
) = EmulatorsActions(
    onWatch = { pkg, on ->
        emulators.watch(pkg, on)
        refresh()
    },
    onProfile = emulators::profile,
    onWatchAll = {
        emulators.watchAll()
        refresh()
    },
)
