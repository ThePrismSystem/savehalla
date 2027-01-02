package io.github.theprismsystem.savehalla.start

import android.os.Environment
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.work.StartFileWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardOpenOption

/**
 * Starts the helper through the firmware's "Run script as Root" menu. It writes the start file,
 * which the player then chooses in that menu. Any app with files access can change the file there,
 * and the menu runs it as root. So the file is made anew each time. It is deleted once the helper
 * runs, and by [StartFileWorker], which [onWritten] queues, when the player didn't run it in time.
 */
@DeviceOnly
class ScriptStarter(
    private val storage: File = Environment.getExternalStorageDirectory(),
    private val onWritten: () -> Unit = {},
) : Starter {
    override val id = StartFile.STARTER

    override suspend fun available() = true

    override suspend fun start(command: String): StartResult =
        withContext(Dispatchers.IO) {
            val file = File(storage, StartFile.PATH)
            try {
                file.parentFile?.mkdirs()
                // Written over, a file another app made first would stay that app's.
                Files.deleteIfExists(file.toPath())
                Files.write(file.toPath(), StartFile.text(command).toByteArray(), StandardOpenOption.CREATE_NEW)
                onWritten()
                StartResult.NeedsPlayer(StartFile.PATH)
            } catch (e: IOException) {
                StartResult.Failed(e.message ?: "Couldn't write ${StartFile.PATH}")
            }
        }

    override suspend fun started() {
        withContext(Dispatchers.IO) { File(storage, StartFile.PATH).delete() }
    }

    /** Deletes a file nobody ran in time, such as one from before an update. True when a newer one still waits. */
    suspend fun deleteLeftOver(): Boolean =
        withContext(Dispatchers.IO) {
            val file = File(storage, StartFile.PATH)
            if (file.exists() && StartFile.isLeftOver(file.lastModified(), System.currentTimeMillis())) file.delete()
            file.exists()
        }
}
