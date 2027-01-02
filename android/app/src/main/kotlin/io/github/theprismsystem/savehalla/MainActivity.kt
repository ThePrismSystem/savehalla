package io.github.theprismsystem.savehalla

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.ui.AppModels
import io.github.theprismsystem.savehalla.ui.Asks
import io.github.theprismsystem.savehalla.ui.Questions
import io.github.theprismsystem.savehalla.ui.SaveHallaRoot
import io.github.theprismsystem.savehalla.ui.bottom.BottomScreenController
import io.github.theprismsystem.savehalla.ui.conflict.ConflictViewModel
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichCoreViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichGameViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichSaveViewModel
import io.github.theprismsystem.savehalla.ui.settings.SettingsViewModel
import io.github.theprismsystem.savehalla.ui.settings.UploadGamesViewModel
import io.github.theprismsystem.savehalla.ui.setup.SetupViewModel
import io.github.theprismsystem.savehalla.ui.share.UseViewModel
import io.github.theprismsystem.savehalla.ui.share.WhichSavesViewModel
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusViewModel
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import io.github.theprismsystem.savehalla.ui.update.UpdateViewModel
import io.github.theprismsystem.savehalla.ui.versions.VersionsViewModel
import io.github.theprismsystem.savehalla.work.PutBackWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@DeviceOnly
class MainActivity : ComponentActivity() {
    private val status: StatusViewModel by viewModels()
    private val emulators: EmulatorsViewModel by viewModels()
    private val settings: SettingsViewModel by viewModels()
    private val which: WhichGameViewModel by viewModels()
    private val core: WhichCoreViewModel by viewModels()
    private val save: WhichSaveViewModel by viewModels()
    private val saves: WhichSavesViewModel by viewModels()
    private val use: UseViewModel by viewModels()
    private val conflict: ConflictViewModel by viewModels()
    private val versions: VersionsViewModel by viewModels()
    private val setup: SetupViewModel by viewModels()
    private val uploads: UploadGamesViewModel by viewModels()
    private val updates: UpdateViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // The screens are dark in both of Android's themes.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        super.onCreate(savedInstanceState)
        // Reads the settings, so off the main thread.
        lifecycleScope.launch(Dispatchers.IO) {
            SyncStatusService.startIfWanted(this@MainActivity)
            PutBackWorker.enqueue(applicationContext)
        }
        val panel = status.panel
        panel.onRestore = versions::restore
        panel.onClose = {
            versions.close()
            use.close()
        }
        panel.use.onOpen = use::open
        panel.use.onCopy = use::copy
        panel.use.onKeepSame = { use.keepSame(it, saves::open) }
        lifecycleScope.launch { versions.state.collect { panel.older = it } }
        lifecycleScope.launch { use.state.collect { panel.use.state = it } }
        val asks = Asks(Questions(which, core, save, saves), conflict, versions, uploads, panel)
        val models = AppModels(status, emulators, settings, asks, setup, updates)
        setContent { SaveHallaTheme { SaveHallaRoot(models) } }
        val bottom =
            BottomScreenController(
                this,
                status.focused,
                StatusActions(
                    onOpen = models.asks::open,
                    onOlderSaves = models.asks::openOlder,
                    onUploadNow = status::uploadNow,
                    onPickCore = core::open,
                    onMoveSave = save::open,
                    onForgetCore = core::forget,
                    panel = panel,
                ),
            )
        lifecycleScope.launch { bottom.showing.collect { status.panelElsewhere.value = it } }
    }

    override fun onStart() {
        super.onStart()
        // The player looks now, so what waits for its next try needn't wait for hours.
        SyncEmulatorWorker.tryAgain(applicationContext)
    }
}
