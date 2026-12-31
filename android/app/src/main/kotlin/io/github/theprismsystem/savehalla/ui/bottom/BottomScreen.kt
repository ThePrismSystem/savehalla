package io.github.theprismsystem.savehalla.ui.bottom

import android.app.Presentation
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.status.FocusUi
import io.github.theprismsystem.savehalla.ui.status.GamePanel
import io.github.theprismsystem.savehalla.ui.status.PanelSize
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.panelLegend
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
        // Touches still work. The gamepad stays with the main screen, which drives both.
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        setContentView(
            ComposeView(context).apply {
                setViewTreeLifecycleOwner(activity)
                setViewTreeSavedStateRegistryOwner(activity)
                setContent { SaveHallaTheme(content = content) }
            },
        )
    }
}

/** The chosen game's panel, with what the buttons do under it. */
@Composable
fun BottomScreenContent(
    focus: FocusUi,
    actions: StatusActions,
) = Column(
    Modifier
        .fillMaxSize()
        .background(Tokens.Ground)
        .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 4.dp)
        .testTag(BOTTOM_SCREEN_TAG),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    GamePanel(focus.row, focus.state, actions, PanelSize.SCREEN, Modifier.weight(1f))
    ButtonLegend(panelLegend(focus.row, actions.panel, focus.state.needs.isNotEmpty()), null)
}
