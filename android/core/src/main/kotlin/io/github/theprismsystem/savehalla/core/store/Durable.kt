package io.github.theprismsystem.savehalla.core.store

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/** Makes sure this file's bytes are on the storage, so a power cut can't leave it empty or short. */
internal fun File.forceToStorage() = FileChannel.open(toPath(), StandardOpenOption.WRITE).use { it.force(true) }

/** Makes sure the names in this folder are on the storage. Not every file system can do this for a folder. */
internal fun File.forceNames() {
    try {
        FileChannel.open(toPath(), StandardOpenOption.READ).use { it.force(true) }
    } catch (_: IOException) {
        // The files themselves are on the storage by now, which is as much as this file system offers.
    }
}
