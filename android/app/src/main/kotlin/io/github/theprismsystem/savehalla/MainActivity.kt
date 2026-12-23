package io.github.theprismsystem.savehalla

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.ui.shell.AppShell
import io.github.theprismsystem.savehalla.ui.shell.Destination
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.status.StatusViewModel
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme

@DeviceOnly
class MainActivity : ComponentActivity() {
    private val status: StatusViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        SyncStatusService.startIfWanted(this)
        val actions =
            StatusActions(
                onFocusGame = status::focus,
                onUploadNow = status::uploadNow,
                onStartHelper = status::startHelper,
            )
        setContent {
            SaveHallaTheme {
                var destination by rememberSaveable { mutableStateOf(Destination.STATUS) }
                AppShell(destination, { destination = it }) {
                    if (destination == Destination.STATUS) {
                        val state by status.state.collectAsStateWithLifecycle()
                        state?.let { StatusScreen(it, actions) }
                    }
                }
            }
        }
    }
}
