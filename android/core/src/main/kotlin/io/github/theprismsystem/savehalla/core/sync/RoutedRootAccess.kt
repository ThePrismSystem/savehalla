package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.files.RootPaths
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import java.io.File

/**
 * Sends paths only root can reach to [helper] and the rest to [direct]. The helper serves only
 * emulators' private folders. So the app itself has to read a save root the player moved to shared
 * storage, such as a folder on the SD card.
 */
class RoutedRootAccess(
    private val helper: SaveRootAccess,
    private val direct: SaveRootAccess,
) : SaveRootAccess {
    private fun pick(path: String): SaveRootAccess = if (RootPaths.needsRoot(path)) helper else direct

    override suspend fun exists(path: String): Boolean = pick(path).exists(path)

    override suspend fun readText(path: String): String? = pick(path).readText(path)

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): Walked? = pick(root).walk(root, maxDepth)

    override suspend fun copy(
        path: String,
        into: File,
    ) = pick(path).copy(path, into)

    override suspend fun sha256(path: String): String = pick(path).sha256(path)

    override suspend fun write(
        path: String,
        from: File,
    ) = pick(path).write(path, from)

    override suspend fun remove(path: String) = pick(path).remove(path)

    override suspend fun cards(): List<String> = direct.cards()

    override suspend fun grants(pkg: String): FolderGrants? = helper.grants(pkg)
}
