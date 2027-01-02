package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.OwnSavesRestorer
import io.github.theprismsystem.savehalla.core.backup.RoutedCollector
import io.github.theprismsystem.savehalla.core.backup.RoutedRestorer
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.drive.DriveCollector
import io.github.theprismsystem.savehalla.core.drive.DriveRestorer
import io.github.theprismsystem.savehalla.core.drive.ReadAt
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.files.FileAccessFor
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import io.github.theprismsystem.savehalla.packed.FolderCollector
import io.github.theprismsystem.savehalla.packed.FolderRestorer
import java.io.IOException

/** Reading and writing saves through [HelperSession]: sigil's layouts, and those SaveHalla packs itself. */
@DeviceOnly
object SaveTools {
    fun collector(session: HelperSession): SaveCollector {
        val packed = { path: String -> FileAccessFor.timed(path, session) }
        val sigil = SigilSaveCollector { FileAccessFor.pick(it, session) }
        val folders = DefinitionLoader.packed.mapValues { FolderCollector(it.value, packed) }
        val drive = DriveCollector(sigil, folders.getValue(DRIVE)) { readAt(packed(it), it) }
        return RoutedCollector(sigil, folders + (DRIVE to drive))
    }

    fun restorer(session: HelperSession): SaveRestorer {
        val units = SigilSaveCollector { PosixFileAccess }
        val sigil =
            OwnSavesRestorer(SigilSaveRestorer { FileAccessFor.pick(it, session) }) { unit ->
                units.cardIds("", "", unit.path)
            }
        val folders =
            DefinitionLoader.packed.mapValues {
                FolderRestorer(
                    it.value,
                ) { path -> FileAccessFor.timed(path, session) }
            }
        val drive = DriveRestorer(sigil, folders.getValue(DRIVE), collector(session))
        return RoutedRestorer(sigil, folders + (DRIVE to drive))
    }

    private fun readAt(
        access: TimedFileAccess,
        path: String,
    ): ReadAt {
        val file =
            access.open(path.substringBeforeLast('/'), path.substringAfterLast('/'))
                ?: throw IOException("$path is gone")
        return object : ReadAt {
            override fun read(
                at: Long,
                length: Int,
            ): ByteArray {
                val bytes = ByteArray(length)
                var size = 0
                do {
                    val count = file.read(at + size, bytes, size, length - size)
                    size += maxOf(count, 0)
                } while (count > 0 && size < length)
                return bytes.copyOf(size)
            }

            override fun close() = file.close()
        }
    }

    private const val DRIVE = XboxDriveImage.LAYOUT
}
