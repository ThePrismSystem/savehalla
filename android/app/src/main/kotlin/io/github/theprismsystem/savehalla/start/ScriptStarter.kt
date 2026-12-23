package io.github.theprismsystem.savehalla.start

import android.os.Environment
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.start.StartFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Starts the helper through the firmware's "Run script as Root" menu: writes the start file, which
 * the player then picks in that menu. Other apps can change files in Download, so the file is
 * written again whenever its text differs from the command.
 */
@DeviceOnly
class ScriptStarter(
    private val storage: File = Environment.getExternalStorageDirectory(),
) : Starter {
    override val id = StartFile.STARTER

    override suspend fun available() = true

    override suspend fun start(command: String): StartResult =
        withContext(Dispatchers.IO) {
            val file = File(storage, StartFile.PATH)
            val text = StartFile.text(command)
            try {
                if (!file.isFile || file.readText() != text) {
                    file.parentFile?.mkdirs()
                    file.writeText(text)
                }
                StartResult.NeedsPlayer(StartFile.PATH)
            } catch (e: IOException) {
                StartResult.Failed(e.message ?: "Couldn't write ${StartFile.PATH}")
            }
        }
}
