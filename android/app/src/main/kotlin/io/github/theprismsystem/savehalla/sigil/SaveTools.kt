package io.github.theprismsystem.savehalla.sigil

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.RoutedCollector
import io.github.theprismsystem.savehalla.core.backup.RoutedRestorer
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.core.xbox.XboxSaveUnit
import io.github.theprismsystem.savehalla.files.FileAccessFor
import io.github.theprismsystem.savehalla.files.RootFileAccess
import io.github.theprismsystem.savehalla.xbox.XboxFolderCollector
import io.github.theprismsystem.savehalla.xbox.XboxFolderRestorer

/** Reading and writing saves through [HelperSession]: sigil's layouts, and SaveHalla's own for hakuX's drive. */
@DeviceOnly
object SaveTools {
    fun collector(session: HelperSession): SaveCollector =
        RoutedCollector(
            SigilSaveCollector { root -> FileAccessFor.pick(root, session) },
            mapOf(XboxSaveUnit.LAYOUT to XboxFolderCollector(RootFileAccess(session))),
        )

    fun restorer(session: HelperSession): SaveRestorer =
        RoutedRestorer(
            SigilSaveRestorer { root -> FileAccessFor.pick(root, session) },
            mapOf(XboxSaveUnit.LAYOUT to XboxFolderRestorer(RootFileAccess(session))),
        )
}
