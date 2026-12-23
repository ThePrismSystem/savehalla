package io.github.theprismsystem.savehalla.core.helper

import java.io.File

/**
 * Gives a file the helper wrote the owner, group, mode and SELinux label the emulator expects, so
 * the emulator can still read and replace its saves after root wrote them.
 */
interface FileOwnership {
    /** [target] replaces [model]: it gets [model]'s owner, group, mode and label. */
    fun likeFile(
        model: File,
        target: File,
    )

    /**
     * [target] is new in [folder]: it gets the folder's owner, group and label, and its mode, less
     * the execute bits when [target] is a file.
     */
    fun likeFolder(
        folder: File,
        target: File,
    )
}
