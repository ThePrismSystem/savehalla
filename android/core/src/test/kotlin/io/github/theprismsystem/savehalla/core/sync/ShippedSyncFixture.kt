package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.File
import kotlin.test.assertTrue

/** Syncs with the definitions as they ship, over a device's folders kept below the test's own. */
abstract class ShippedSyncFixture : EmulatorSyncFixture() {
    protected val definitions = DefinitionLoader.loadAll()
    protected val device = File(dir, "device")
    protected var sdCards = listOf<String>()

    /** The folders the emulator may open, or null when Android doesn't say. */
    protected var grants: FolderGrants? = null

    /** The device's own paths, kept below [device]. */
    override val access: SaveRootAccess
        get() {
            val files = super.access
            return object : SaveRootAccess by files {
                override suspend fun exists(path: String) = files.exists(at(path))

                override suspend fun readText(path: String) = files.readText(at(path))

                override suspend fun walk(
                    root: String,
                    maxDepth: Int,
                ) = files.walk(at(root), maxDepth)

                override suspend fun copy(
                    path: String,
                    into: File,
                ) = files.copy(at(path), into)

                override suspend fun sha256(path: String) = files.sha256(at(path))

                override suspend fun write(
                    path: String,
                    from: File,
                ) {
                    File(at(path)).parentFile?.mkdirs()
                    files.write(at(path), from)
                }

                override suspend fun remove(path: String) = files.remove(at(path))

                override suspend fun cards() = sdCards

                override suspend fun grants(pkg: String) = this@ShippedSyncFixture.grants
            }
        }

    init {
        // These tests bring their own games.
        disc.delete()
        identities.clear()
        roms.clear()
    }

    override fun at(path: String) = "$device$path"

    protected fun put(
        path: String,
        text: String = "save",
    ) = write(path, text, device)

    protected fun prefs(
        pkg: String,
        xml: String,
        name: String = "${pkg}_preferences",
    ) = put("/data/data/$pkg/shared_prefs/$name.xml", "<map>$xml</map>")

    protected fun text(
        key: String,
        value: String,
    ) = "<string name=\"$key\">$value</string>"

    protected fun game(
        file: String,
        identity: GameIdentity,
        slug: String = identity.platform,
        id: Int = 20,
    ) {
        File(games, file).writeText(file)
        identities[file] = identity
        roms += rom(id, identity.titleId, slug)
    }

    protected fun run(pkg: String): SyncResult {
        settings.update { it.copy(watched = setOf(pkg)) }
        requests.clear()
        return sync(definitions, forPackage = pkg)
    }

    protected fun collected(pkg: String): CollectRequest {
        val result = run(pkg)
        assertTrue(result is SyncResult.Ran && result.outcome is BackupOutcome.Done, "$result")
        return requests.single()
    }

    protected fun data(pkg: String) = "$SHARED/Android/data/$pkg/files"

    protected companion object {
        const val SHARED = "/storage/emulated/0"
    }
}
