package io.github.theprismsystem.savehalla.core.data

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.store.readAtMost
import io.github.theprismsystem.savehalla.core.store.replaceWith
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.folders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Where the player keeps SaveHalla's data. Private to the app, and never read from the folder itself. */
@Serializable
data class DataChoice(
    /** The folder, or null while the data is only in the private one. */
    val path: String? = null,
    /** The player has answered the question of the first start. */
    val answered: Boolean = false,
    /** A restore is under way. One cut short starts again, though the settings are back by then. */
    val restoring: Boolean = false,
    /** The files that the last restore couldn't read. What they held started over. */
    val unreadable: List<String> = emptyList(),
)

/** Where the copy in the player's folder stands. */
enum class KeptUp {
    /** All of it is there, or there is no folder. */
    ALL,

    /** A backup is still too new to move. */
    MORE,

    /** The folder is out, or can't be written. */
    NOT_NOW,
}

/** SaveHalla's data in a folder the player picked: whose it was, and how many save backups are there. */
data class FoundData(
    val folder: File,
    val server: String?,
    val deviceName: String?,
    val backups: Int,
)

/**
 * The folder the player picked for SaveHalla's data. The app works from [privateDir] and copies its [FILES]
 * here after each change. Any app with storage access can change this folder, so it is read only when the
 * player restores from it. The save backups in it are the [copies]' work.
 */
class DataFolder(
    private val privateDir: File,
    private val choice: JsonFileStore<DataChoice>,
    private val copies: SafetyCopies,
) {
    private val lock = Any()

    private val failing = MutableStateFlow<IOException?>(null)

    /** Why the last copy to the folder failed, as when its card is full. Null once one works. */
    val failure: StateFlow<IOException?> = failing

    /** As [DataChoice.unreadable]. */
    val unreadable: List<String> get() = choice.read().unreadable

    val current: File? get() = choice.read().path?.let(::File)
    val answered: Boolean get() = choice.read().answered

    /**
     * Whether there is nothing to ask at the first start. An app set up before there was a choice, as
     * [settings] and [signedIn] tell, stays private.
     */
    fun isSettled(
        settings: Settings,
        signedIn: Boolean,
    ): Boolean {
        val setUpBefore = signedIn || settings.backupStarted || settings.lastDeviceId != null
        return choice.read().let { it.answered || (setUpBefore && !it.restoring) }
    }

    /** The folder in use, when it can't be opened now, as with its SD card out. */
    val missing: File? get() = current?.takeUnless { File(it, MARKER).isFile }

    /** The data an earlier install left in [picked], or in the folder SaveHalla made there. */
    fun find(picked: File): FoundData? =
        listOf(picked, File(picked, OWN)).firstOrNull(::isOurs)?.let { folder ->
            val settings = StoredData.read(File(folder, SETTINGS), Settings.serializer())
            FoundData(folder, settings?.serverUrl, settings?.deviceName, folders(File(folder, SAFETY)).size)
        }

    /**
     * Keeps the data in [picked] from now on, or only in the private folder with null. The backups in the
     * folder used until now come along. Throws when either folder can't be used, and then nothing changes.
     */
    fun use(picked: File?) = use(picked, emptyList())

    private fun use(
        picked: File?,
        unreadable: List<String>,
    ) {
        synchronized(lock) {
            val old = current
            val new = picked?.let(::homeIn)
            // Also when only its marker is gone. With its card out, the backups stay there.
            if (old != null && new != old && isOurs(old)) copies.moveIn(File(old, SAFETY))
            choice.write(DataChoice(new?.path, answered = true, unreadable = unreadable))
            if (old != null && new != old) (FILES + MARKER).forEach { File(old, it).delete() }
            copyOut()
            failing.value = null
        }
    }

    /**
     * Goes on with the data in [folder], which [take] puts in the private folder first. Throws when it can't
     * be used. Until this is done, the player is asked again. A file that can't be read stays there as
     * `<name>.corrupt`, and [unreadable] names it.
     */
    fun restore(
        folder: File,
        take: (StoredData) -> Unit,
    ) {
        synchronized(lock) {
            choice.update { it.copy(restoring = true) }
            val stored = StoredData.of(folder)
            take(stored)
            stored.unreadable.map { File(folder, it) }.filter { it.isFile }.forEach {
                Files.move(
                    it.toPath(),
                    File(folder, "${it.name}.corrupt").toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            use(folder, stored.unreadable)
        }
    }

    /** Whether [folder] has SaveHalla's data. Its backups tell when the marker is lost. */
    private fun isOurs(folder: File) = File(folder, MARKER).isFile || folders(File(folder, SAFETY)).isNotEmpty()

    /** Copies what changed to the folder. Throws when it can't be written. */
    fun copyOut() {
        synchronized(lock) {
            val folder = current?.takeIf { missing == null } ?: return
            FILES.map { File(privateDir, it) }.filter { it.isFile }.forEach { file ->
                val bytes = file.readBytes()
                val there = File(folder, file.name)
                if (!there.isFile || !bytes.contentEquals(there.readAtMost(bytes.size))) there.replaceWith(bytes)
            }
        }
    }

    /**
     * Copies what changed and moves the finished backups. One that fails is told in [failure]. The caller tries
     * again later, as nothing else may change until then.
     */
    fun keepUp(pending: () -> Set<String>): KeptUp =
        try {
            copyOut()
            val more = moveBackups(pending)
            failing.value = null
            when {
                missing != null -> KeptUp.NOT_NOW
                more -> KeptUp.MORE
                else -> KeptUp.ALL
            }
        } catch (e: IOException) {
            failing.value = e
            KeptUp.NOT_NOW
        }

    /** As [SafetyCopies.moveOut]. [pending] is asked only once no other move is under way. */
    fun moveBackups(pending: () -> Set<String>): Boolean = synchronized(lock) { copies.moveOut(pending()) }

    /** The folder for the data in [picked]: itself when it is empty or SaveHalla's, else one of its own in it. */
    private fun homeIn(picked: File): File {
        val inside = picked.list() ?: throw IOException("Can't open $picked")
        val folder = if (inside.isEmpty() || isOurs(picked)) picked else File(picked, OWN)
        Files.createDirectories(folder.toPath())
        val settings = File(folder, SETTINGS)
        // The settings of another device, or from before a reset, that the player didn't restore.
        if (folder != current && !choice.read().restoring && settings.isFile) {
            Files.move(settings.toPath(), File(folder, OLD_SETTINGS).toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        File(folder, MARKER).replaceWith("{\"version\":$VERSION}\n".toByteArray())
        return folder
    }

    companion object {
        internal const val SETTINGS = "settings.json"
        private const val OLD_SETTINGS = "settings.old.json"

        /** What is copied. The sign-in stays private, and so does what only matters while the app works. */
        val FILES = listOf(SETTINGS, "answers.json", "records.json", "library.json", "catalog.json", "uploads.json")

        /** Marks a folder as SaveHalla's. */
        const val MARKER = "savehalla.json"
        const val SAFETY = "safety"
        private const val OWN = "SaveHalla"
        private const val VERSION = 1
    }
}
