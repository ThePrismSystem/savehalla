package io.github.theprismsystem.savehalla.ui

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.util.Consumer

/** Calls [act] when the player taps a notification while the app is open. */
@Composable
internal fun OnNotificationTap(act: () -> Unit) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val now by rememberUpdatedState(act)
    DisposableEffect(activity) {
        val listener = Consumer<Intent> { now() }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
}
