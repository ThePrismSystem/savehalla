package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.Serializable
import java.io.IOException

/** An emulator's [setting] that names its save root, or the folder that holds it in [subfolder]. */
@Serializable
data class SaveRootSource(
    val setting: Setting,
    val subfolder: String? = null,
    /** A fixed save root, a [PathTemplate], in place of the setting's value: the one its condition stands for. */
    val folder: String? = null,
    /**
     * A chosen folder with this name, in any case, is used as the folder of that name in the save root. PPSSPP
     * compares the whole path below the volume of a folder from Android's picker, and the last name in a plain path.
     */
    val ownFolder: String? = null,
    /** The setting names this file in the save root. While there is no such file, it counts for nothing. */
    val holds: String? = null,
    /** The emulator uses the folder only while it has access to all files. */
    val needsAllFiles: Boolean = false,
) {
    val file: String get() = setting.file

    init {
        val names = setting.key != null || setting.element != null || setting.format == SettingFormat.TEXT
        require(folder != null || names) { "A save root needs a key, an element or a fixed folder" }
        require(folder == null || setting.onlyIf != null) { "A fixed folder needs the preference it stands for" }
    }

    /**
     * The save root as a path: the folder [text] names, below [base] when it's relative, and [subfolder] under
     * it. A link SaveHalla can't follow throws.
     */
    fun rootFrom(
        text: String,
        base: String? = null,
    ): String? {
        val value = read(text)
        val folder =
            value?.let { DocumentTree.settingPath(it) ?: base?.let { dir -> "$dir/${it.removePrefix("./")}" } }
                ?: return null
        val path = folder.trimEnd('/')
        val name = DocumentTree.belowVolume(value) ?: path.substringAfterLast('/')
        return when {
            ownFolder != null && name.equals(ownFolder, ignoreCase = true) -> path.substringBeforeLast('/')
            subfolder == null -> path
            else -> "$path/$subfolder"
        }
    }

    /** The folder of the file at [path]. SaveHalla can't use one with another name than [holds]. */
    fun folderOfFile(path: String): String {
        if (path.substringAfterLast('/') != holds) throw IOException("SaveHalla needs the name $holds for $path")
        return path.substringBeforeLast('/')
    }

    /** The save root the file's [text] names: a path or a document tree link, or null. */
    fun read(text: String): String? {
        val value = if (folder == null) setting.value(text) else folder.takeIf { setting.isInUse(text) }
        return value?.ifEmpty { null }
    }
}
