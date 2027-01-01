package io.github.theprismsystem.savehalla.fakeemulator

import android.app.Activity
import android.os.Bundle
import java.io.File

/**
 * Writes a memory card save and a save state for the test game, GSHE01, then closes. They have
 * Dolphin's layout, under this app's own Android/data folder, with new bytes each time.
 *
 * Like a game loading its save, it first copies the save it found to loaded/, a folder SaveHalla
 * doesn't sync. Started with the [MOVED] extra, it writes them to a folder outside its files folder
 * instead. Its settings name that folder, as an emulator with a save folder setting does. With the [STAY]
 * extra it stays open, as a game does.
 */
class WriteSavesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = saveRoot()
        val stamp = System.currentTimeMillis().toString().toByteArray()
        val save = File(root, "GC/USA/Card A/01-GSHE-SaveHalla.gci")
        if (save.isFile) write(File(root, "loaded/${save.name}"), save.readBytes())
        write(save, gci(stamp))
        write(File(root, "StateSaves/GSHE01.s01"), stamp + ByteArray(STATE_BYTES))
        if (!intent.getBooleanExtra(STAY, false)) finish()
    }

    private fun saveRoot(): File {
        val files = requireNotNull(getExternalFilesDir(null)) { "no external files folder" }
        if (!intent.getBooleanExtra(MOVED, false)) return files
        val moved = File(requireNotNull(externalCacheDir) { "no external cache folder" }, "moved")
        val saved =
            getSharedPreferences(
                "${packageName}_preferences",
                MODE_PRIVATE,
            ).edit().putString(SAVE_FOLDER, moved.path).commit()
        check(saved) { "the save folder setting wasn't written" }
        return moved
    }

    private fun write(
        file: File,
        bytes: ByteArray,
    ) {
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    /** A one-block GCI file: the 64-byte directory entry for GSHE01, then the block, starting with [stamp]. */
    private fun gci(stamp: ByteArray): ByteArray {
        val bytes = ByteArray(ENTRY_BYTES + BLOCK_BYTES)
        "GSHE01".toByteArray().copyInto(bytes)
        "SaveHalla".toByteArray().copyInto(bytes, FILE_NAME_AT)
        bytes[BLOCK_COUNT_AT + 1] = 1
        stamp.copyInto(bytes, ENTRY_BYTES)
        return bytes
    }

    private companion object {
        const val MOVED = "moved"
        const val STAY = "stay"
        const val SAVE_FOLDER = "SAVE_FOLDER"
        const val ENTRY_BYTES = 0x40
        const val BLOCK_BYTES = 0x2000
        const val FILE_NAME_AT = 0x08
        const val BLOCK_COUNT_AT = 0x38
        const val STATE_BYTES = 4096
    }
}
