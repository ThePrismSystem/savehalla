package io.github.theprismsystem.savehalla.helper

import android.os.Environment
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.Entries
import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FailureCode
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.helper.Grants
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperWrites
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.ReadGrants
import io.github.theprismsystem.savehalla.core.helper.ReadText
import io.github.theprismsystem.savehalla.core.helper.RemoveFile
import io.github.theprismsystem.savehalla.core.helper.Stat
import io.github.theprismsystem.savehalla.core.helper.StatResult
import io.github.theprismsystem.savehalla.core.helper.Text
import io.github.theprismsystem.savehalla.core.helper.Walk
import io.github.theprismsystem.savehalla.core.helper.describe
import io.github.theprismsystem.savehalla.core.helper.missingOrThrow
import io.github.theprismsystem.savehalla.core.helper.readChunks
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.sync.FileTooLarge
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.RoutedRootAccess
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * How sync, the launch check and restores all reach save roots: through the helper, or directly
 * where the app can. [sdCards] gives the folders of the cards that are in.
 */
@DeviceOnly
fun routedAccess(
    session: HelperSession,
    sdCards: () -> List<String>,
): RoutedRootAccess =
    RoutedRootAccess(HelperRootAccess(session), LocalRootAccess(sdCards, Environment::isExternalStorageManager))

/** Save root reads and writes through the root helper, which can open emulators' private folders. */
class HelperRootAccess(
    private val session: HelperSession,
) : SaveRootAccess {
    /** Throws when the helper can't tell, so a folder it may not read never passes for a missing one. */
    override suspend fun exists(path: String): Boolean =
        when (val response = session.call { Stat(it, path) }.first) {
            is StatResult -> response.entry != null
            else -> missingOrThrow(response) ?: false
        }

    override suspend fun grants(pkg: String): FolderGrants? =
        (session.call { ReadGrants(it, pkg) }.first as? Grants)?.let { FolderGrants(it.trees.toSet(), it.allFiles) }

    /** Null for a missing file. Throws when the helper couldn't read it. */
    override suspend fun readText(path: String): String? =
        when (val response = session.call { ReadText(it, path) }.first) {
            is Text -> response.text
            is Failure if response.code == FailureCode.BAD_REQUEST -> throw FileTooLarge(path)
            else -> missingOrThrow(response)
        }

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): Walked? =
        when (
            val response =
                session
                    .call(
                        timeoutMs = HelperSession.WALK_TIMEOUT_MS,
                    ) { Walk(it, root, maxDepth) }
                    .first
        ) {
            is Entries -> Walked(response.entries, response.truncated)
            else -> missingOrThrow(response)
        }

    override suspend fun copy(
        path: String,
        into: File,
    ) {
        into.outputStream().use { out -> session.readChunks(path) { out.write(it) } }
    }

    override suspend fun sha256(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        session.readChunks(path) { digest.update(it) }
        return FileHasher.hex(digest.digest())
    }

    override suspend fun write(
        path: String,
        from: File,
    ) {
        from.inputStream().use { input ->
            HelperWrites.send(
                path,
                { input.read(it) },
                null,
            ) { payload, build -> session.call(payload, build = build).first }
        }
    }

    override suspend fun remove(path: String) {
        val response = session.call { RemoveFile(it, path) }.first
        if (response !is Ok) throw IOException(response.describe())
    }
}
