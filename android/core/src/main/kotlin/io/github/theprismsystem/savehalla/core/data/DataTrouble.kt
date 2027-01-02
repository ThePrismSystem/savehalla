package io.github.theprismsystem.savehalla.core.data

import io.github.theprismsystem.savehalla.core.store.isFullStorage
import java.io.File
import java.io.IOException

/** What keeps SaveHalla's data out of the [folder] that the player chose for it. */
sealed interface DataTrouble {
    val folder: File

    /** The folder can't be opened now, as with its SD card out. */
    data class Missing(
        override val folder: File,
    ) : DataTrouble

    /** The last copy to the folder failed. [isFull] says that it has no space left. */
    data class NotCopied(
        override val folder: File,
        val isFull: Boolean,
    ) : DataTrouble

    companion object {
        /** The trouble with [data]'s folder, if any. A folder that is away can't take a copy either. */
        fun of(data: DataFolder): DataTrouble? = of(data.current, data.missing != null, data.failure.value)

        internal fun of(
            folder: File?,
            isMissing: Boolean,
            failure: IOException?,
        ): DataTrouble? =
            when {
                folder == null -> null
                isMissing -> Missing(folder)
                failure != null -> NotCopied(folder, failure.isFullStorage)
                else -> null
            }
    }
}
