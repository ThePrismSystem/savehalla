package io.github.theprismsystem.savehalla.start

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
            val shell = Shell.getShell()
            if (!shell.isRoot) return@withContext StartResult.Denied
            val result = shell.newJob().add(command).exec()
            if (result.isSuccess) {
                StartResult.Sent
            } else {
                StartResult.Failed(result.err.joinToString(" ").ifEmpty { "su exited ${result.code}" })
            }
        }
}
