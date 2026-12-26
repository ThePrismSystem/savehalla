package io.github.theprismsystem.savehalla.ui.bottom

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.github.theprismsystem.savehalla.ui.status.FocusUi
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shows the focused game on a second display that takes presentations, such as the Thor's bottom
 * screen. It shows while [activity] is started and a game has focus. It goes when the activity
 * stops, when nothing has focus, and when the display does.
 */
class BottomScreenController(
    private val activity: ComponentActivity,
    private val focused: StateFlow<FocusUi?>,
    private val actions: StatusActions,
) : DefaultLifecycleObserver,
    DisplayManager.DisplayListener {
    private val displays = activity.getSystemService(DisplayManager::class.java)
    private val current = mutableStateOf<FocusUi?>(null)
    private val shown = MutableStateFlow(false)
    private var screen: BottomScreen? = null
    private var started = false
    private var following: Job? = null

    /** Whether the bottom screen shows the focused game now. */
    val showing: StateFlow<Boolean> = shown.asStateFlow()

    /** The display the bottom screen is on, or null while it's not shown. */
    val displayId: Int? get() = screen?.display?.displayId

    init {
        activity.lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        started = true
        displays.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        following =
            activity.lifecycleScope.launch {
                focused.collect {
                    current.value = it
                    update()
                }
            }
    }

    override fun onStop(owner: LifecycleOwner) {
        started = false
        following?.cancel()
        displays.unregisterDisplayListener(this)
        update()
    }

    override fun onDisplayAdded(displayId: Int) = update()

    override fun onDisplayRemoved(displayId: Int) = update()

    override fun onDisplayChanged(displayId: Int) = update()

    private fun update() {
        val display =
            displays
                .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
                .firstOrNull()
                ?.takeIf { started && current.value != null }
        screen?.takeIf { it.display.displayId != display?.displayId }?.let {
            it.dismiss()
            screen = null
        }
        if (display != null && screen == null) {
            val next = BottomScreen(activity, display) { current.value?.let { BottomScreenContent(it, actions) } }
            try {
                next.show()
                screen = next
            } catch (_: WindowManager.InvalidDisplayException) {
                // The display went between the lookup and the show. Its removal calls update again.
            }
        }
        shown.value = screen != null
    }
}
