package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.SigilFileAccess
import io.github.theprismsystem.savehalla.DeviceOnly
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
import io.github.theprismsystem.savehalla.files.RootFileAccess
import io.github.theprismsystem.savehalla.packed.FolderCollector
import io.github.theprismsystem.savehalla.packed.FolderRestorer
import java.io.IOException

/** Reading and writing saves through [HelperSession]: sigil's layouts, and those SaveHalla packs itself. */
@DeviceOnly
object SaveTools {
    fun collector(session: HelperSession): SaveCollector = collector(RootFileAccess(session)) { pick(it, session) }

    fun restorer(session: HelperSession): SaveRestorer {
        val root = RootFileAccess(session)
        val sigil = SigilSaveRestorer { pick(it, session) }
        val folders = DefinitionLoader.packed.mapValues { FolderRestorer(it.value, root) }
        val drive = DriveRestorer(sigil, folders.getValue(DRIVE), collector(session))
        return RoutedRestorer(sigil, folders + (DRIVE to drive))
    }

    private fun collector(
        root: RootFileAccess,
        pick: (String) -> SigilFileAccess,
    ): SaveCollector {
        val sigil = SigilSaveCollector(pick)
        val folders = DefinitionLoader.packed.mapValues { FolderCollector(it.value, root) }
        val drive = DriveCollector(sigil, folders.getValue(DRIVE)) { readAt(root, it) }
        return RoutedCollector(sigil, folders + (DRIVE to drive))
    }

    private fun pick(
        root: String,
        session: HelperSession,
    ) = FileAccessFor.pick(root, session)

    private fun readAt(
        root: RootFileAccess,
        path: String,
    ): ReadAt {
        val file = root.open(path, "") ?: throw IOException("$path is gone")
        return ReadAt { at, length ->
            val bytes = ByteArray(length)
            var size = 0
            do {
                val count = file.read(at + size, bytes, size, length - size)
                size += maxOf(count, 0)
            } while (count > 0 && size < length)
            bytes.copyOf(size)
        }
    }

    private const val DRIVE = XboxDriveImage.LAYOUT
}
