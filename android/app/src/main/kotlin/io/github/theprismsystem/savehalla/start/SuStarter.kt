package io.github.theprismsystem.savehalla.start

import com.topjohnwu.superuser.NoShellException
import com.topjohnwu.superuser.Shell
import io.github.theprismsystem.savehalla.DeviceOnly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Starts the helper through su (Magisk, KernelSU, APatch). Starting asks the root manager. */
@DeviceOnly
class SuStarter : Starter {
    override val id = "su"

    override suspend fun available(): Boolean =
        withContext(Dispatchers.IO) {
            Shell.isAppGrantedRoot() == true ||
                System
                    .getenv("PATH")
                    .orEmpty()
                    .split(':')
                    .any { File(it, "su").exists() }
        }

    override suspend fun start(command: String): StartResult =
        withContext(Dispatchers.IO) {
            try {
                // A shell of its own. Libsu keeps its main one for good, so a refusal would stand
                // until the app restarts, and a root shell would stay open.
                Shell.Builder
                    .create()
                    // Android hides other apps' folders from an app, and from an su that shares its view.
                    .setFlags(Shell.FLAG_MOUNT_MASTER)
                    .build()
                    .use { shell -> run(shell, command) }
            } catch (e: NoShellException) {
                StartResult.Failed(e.message ?: "Android gave SaveHalla no shell")
            }
        }

    private fun run(
        shell: Shell,
        command: String,
    ): StartResult {
        if (!shell.isRoot) return StartResult.Denied
        val result = shell.newJob().add(command).exec()
        return if (result.isSuccess) {
            StartResult.Sent
        } else {
            StartResult.Failed(result.err.joinToString(" ").ifEmpty { "su exited ${result.code}" })
        }
    }
}
