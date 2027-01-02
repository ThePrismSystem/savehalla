package io.github.theprismsystem.savehalla.launch

import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.ui.launch.LAUNCH_ANSWERS
import io.github.theprismsystem.savehalla.ui.launch.LaunchPopupContent
import io.github.theprismsystem.savehalla.ui.launch.LaunchUi
import io.github.theprismsystem.savehalla.ui.shell.FocusedAnswer
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme

/**
 * The launch popup: a window over other apps that takes focus, so the gamepad answers it while the
 * emulator underneath is held. [show] and [dismiss] run on the main thread.
 */
@DeviceOnly
class LaunchPopup(
    private val context: Context,
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var shown: Pair<Keys, Owner>? = null

    /** When the popup's window got input focus, in the time since boot, or null while it has none. */
    @Volatile
    private var focusedAt: Long? = null

    /** True while the popup's window has input focus. */
    val focused: Boolean get() = focusedAt != null

    val isShowing: Boolean get() = shown != null
    private var answer: ((Choice) -> Unit)? = null

    /** Answers as a press right now would. */
    internal fun answerNow(choice: Choice) {
        answer?.invoke(choice)
    }

    fun show(
        ui: LaunchUi,
        onAnswer: (Choice) -> Unit,
    ) {
        dismiss()
        // A press meant for the emulator or its launcher can land here as the popup appears.
        val settled: (Choice) -> Unit = { choice ->
            if (focusedAt?.let { SystemClock.uptimeMillis() - it >= SETTLE_MS } == true) onAnswer(choice)
        }
        answer = settled
        val owner = Owner().apply { start() }
        val focused = FocusedAnswer()
        val view =
            ComposeView(context).apply {
                setContent {
                    SaveHallaTheme {
                        LaunchPopupContent(
                            ui,
                            System.currentTimeMillis(),
                            settled,
                            focused = focused,
                        )
                    }
                }
                viewTreeObserver.addOnWindowFocusChangeListener {
                    focusedAt =
                        if (it) SystemClock.uptimeMillis() else null
                }
            }
        // Compose looks for these on the window's root view.
        val frame =
            Keys(context, focused, settled).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                addView(view)
            }
        windows.addView(frame, params())
        shown = frame to owner
    }

    fun dismiss() {
        shown?.let { (frame, owner) ->
            windows.removeView(frame)
            owner.stop()
        }
        shown = null
        focusedAt = null
        answer = null
    }

    private fun params() =
        WindowManager
            .LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,
                PixelFormat.TRANSLUCENT,
            ).apply {
                dimAmount = DIM
                title = TITLE
            }

    /**
     * Takes A and B for the whole window as soon as it has focus, before Compose has a focused
     * element to send them to. A gives the [focused] answer.
     */
    @DeviceOnly
    private class Keys(
        context: Context,
        private val focused: FocusedAnswer,
        private val onAnswer: (Choice) -> Unit,
    ) : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            val answer =
                when (event.keyCode) {
                    KeyEvent.KEYCODE_BUTTON_A -> LAUNCH_ANSWERS[focused.index]
                    KeyEvent.KEYCODE_BUTTON_B -> Choice.KEEP_DEVICE
                    else -> null
                }
            if (answer != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) onAnswer(answer)
            return answer != null || super.dispatchKeyEvent(event)
        }
    }

    /** Compose outside an activity needs a lifecycle and saved state of its own. */
    @DeviceOnly
    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

        fun start() {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun stop() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    companion object {
        /** How long after it gets focus the popup takes no answer. */
        const val SETTLE_MS = 700L
        private const val DIM = 0.6f
        private const val TITLE = "SaveHalla launch popup"
    }
}
