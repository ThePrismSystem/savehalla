package io.github.theprismsystem.savehalla.ui.bottom

import android.app.Presentation
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.status.FocusPanel
import io.github.theprismsystem.savehalla.ui.status.FocusUi
import io.github.theprismsystem.savehalla.ui.status.LargeSlotMeter
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.slotsOf
import io.github.theprismsystem.savehalla.ui.status.statusLegend
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import io.github.theprismsystem.savehalla.ui.theme.Tokens

const val BOTTOM_SCREEN_TAG = "bottom-screen"

/** The second display's window, drawn with Compose and living as long as [activity] lets it. */
class BottomScreen(
    private val activity: ComponentActivity,
    display: Display,
    private val content: @Composable () -> Unit,
) : Presentation(activity, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(context).apply {
                setViewTreeLifecycleOwner(activity)
                setViewTreeSavedStateRegistryOwner(activity)
                setContent { SaveHallaTheme(content = content) }
            },
        )
    }
}

/** The focused game's two slots, large, with its details and the face-button legend under them. */
@Composable
fun BottomScreenContent(
    focus: FocusUi,
    actions: StatusActions,
) {
    val (device, romm) = slotsOf(focus.row.kind)
    Column(
        Modifier
            .fillMaxSize()
            .background(Tokens.Ground)
            .padding(horizontal = 28.dp, vertical = 20.dp)
            .testTag(BOTTOM_SCREEN_TAG),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        LargeSlotMeter(device, romm, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
        Box(Modifier.weight(1f)) {
            FocusPanel(focus.row, focus.state, actions, Modifier.fillMaxWidth(), scrolls = true)
        }
        ButtonLegend(statusLegend(), null)
    }
}
