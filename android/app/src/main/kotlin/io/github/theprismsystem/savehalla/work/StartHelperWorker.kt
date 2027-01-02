package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.SetBootLine
import io.github.theprismsystem.savehalla.core.helper.refusal
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.watchRequest
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.coroutineScope

/**
 * Starts the root helper and tells it which emulators to watch. The helper keeps watching after
 * this disconnects, and wakes the app when one of them closes. With the start file, it also keeps
 * the helper's line in the firmware's boot script in step with "Start at boot". When the helper
 * isn't running, it then says how to start it from the firmware's menu.
 */
@DeviceOnly
class StartHelperWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        coroutineScope {
            val graph = SyncGraph.get(applicationContext)
            // With nothing to hold or watch any more, a helper that isn't running is as good as told.
            val launched =
                if (inputData.getBoolean(KEY_IF_RUNNING, false)) {
                    graph.launcher(this).attach() ?: return@coroutineScope Result.success()
                } else {
                    // A later try can run when the player has left.
                    val byPlayer = inputData.getBoolean(KEY_BY_PLAYER, false) && runAttemptCount == 0
                    graph.startHelper(this, null, byPlayer, inputData.getString(KEY_STARTER).takeIf { byPlayer })
                }
            when {
                launched is LaunchResult.Running -> {
                    try {
                        tell(launched.session, graph.settings.read())?.let {
                            graph.notifier.attention(AttentionKind.HELPER_REFUSED, null, it)
                        }
                    } finally {
                        launched.session.close()
                    }
                    Result.success()
                }
                launched.worthRetrying() && runAttemptCount < TRIES -> Result.retry()
                // Not a failure to WorkManager, which would drop a start queued behind this one.
                else -> Result.success()
            }
        }

    /** Tells the helper what to watch, and whether it starts at boot. Returns why it refused, or null. */
    private suspend fun tell(
        session: HelperSession,
        settings: Settings,
    ): String? {
        val watching = session.call { settings.watchRequest(it, SyncGraph.get(applicationContext).definitions) }.first
        val boot =
            if (settings.starter == StartFile.STARTER) {
                session.call { SetBootLine(it, settings.startAtBoot) }.first
            } else {
                null
            }
        return listOfNotNull(watching, boot).firstNotNullOfOrNull { it.refusal() }
    }

    companion object {
        const val NAME = "start-helper"
        private const val KEY_IF_RUNNING = "if-running"
        private const val KEY_BY_PLAYER = "by-player"
        private const val KEY_STARTER = "starter"

        /** How often a start is tried again. The next check or a tap tries after that. */
        private const val TRIES = 5

        /**
         * Starts the helper and hands it the watch and hold lists. A start asked for while one runs, as
         * after a setting change during a root prompt, runs again after it with the settings then. With
         * [ifRunning] a helper that isn't running is left alone. [byPlayer] is for the player's tap on Start,
         * with the [starter] they chose there, if any.
         */
        fun enqueue(
            context: Context,
            ifRunning: Boolean = false,
            byPlayer: Boolean = false,
            starter: String? = null,
        ) {
            val request =
                OneTimeWorkRequestBuilder<StartHelperWorker>()
                    .setInputData(
                        workDataOf(
                            KEY_IF_RUNNING to ifRunning,
                            KEY_BY_PLAYER to byPlayer,
                            KEY_STARTER to starter,
                        ),
                    ).build()
            WorkManager.getInstance(context).join(NAME, request)
        }
    }
}
