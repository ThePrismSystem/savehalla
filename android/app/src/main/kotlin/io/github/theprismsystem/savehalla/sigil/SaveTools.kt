package io.github.theprismsystem.savehalla.sigil

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.RoutedCollector
import io.github.theprismsystem.savehalla.core.backup.RoutedRestorer
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.files.FileAccessFor
import io.github.theprismsystem.savehalla.files.RootFileAccess
import io.github.theprismsystem.savehalla.packed.FolderCollector
import io.github.theprismsystem.savehalla.packed.FolderRestorer

/** Reading and writing saves through [HelperSession]: sigil's layouts, and those SaveHalla packs itself. */
@DeviceOnly
object SaveTools {
    fun collector(session: HelperSession): SaveCollector =
        RoutedCollector(
            SigilSaveCollector { root -> FileAccessFor.pick(root, session) },
            DefinitionLoader.packed.mapValues { FolderCollector(it.value, RootFileAccess(session)) },
        )

    fun restorer(session: HelperSession): SaveRestorer =
        RoutedRestorer(
            SigilSaveRestorer { root -> FileAccessFor.pick(root, session) },
            DefinitionLoader.packed.mapValues { FolderRestorer(it.value, RootFileAccess(session)) },
        )
}
