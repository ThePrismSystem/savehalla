package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.FileTime

/**
 * The helper's writes. A file is written whole. Its parts go to a file beside it, which replaces it
 * once the last part is in. So an interrupted write leaves the old file as it was.
 *
 * The emulator owns the folders written to. So each write goes through folders opened from the
 * allowed folder without following links ([PinnedFolders]). The part is made new, without following
 * a link.
 */
internal class HelperFileWriter(
    private val policy: () -> PathPolicy,
    private val files: HelperFiles,
    private val finish: (part: FileChannel, path: File, mtimeMs: Long?) -> Unit = ::settle,
) {
    /** Parts this client started and hasn't finished, with their allowed folders, removed when it goes away. */
    private val open = mutableMapOf<File, File>()

    fun write(
        request: WriteFile,
        payload: ByteArray,
    ): HelperResponse {
        val policy = policy()
        val target = policy.check(request.path)
        val part = File(target.parentFile, target.name + PART_SUFFIX)
        val root = policy.rootOf(target)
        val ownerless = policy.ownerless(root)
        return files.inFolderOf(root, target, makeFolder(ownerless).takeIf { request.offset == 0L }) { dir, name ->
            refusal(request, dir, name, part) ?: run {
                if (request.offset == 0L) open[part] = root
                put(request, payload, dir, name, ownerless)
                if (request.last) open -= part
                Ok(request.id)
            }
        }
    }

    /** Writes [payload] into a file that is there. Nothing is made, and a range that starts past the end is refused. */
    fun writeAt(
        request: WriteAt,
        payload: ByteArray,
    ): HelperResponse {
        val policy = policy()
        val file = policy.check(request.path)
        val refused = Failure(request.id, FailureCode.BAD_REQUEST, "Can't write ${request.path} that way")
        return ifThere {
            files.inFolderOf(policy.rootOf(file), file) { dir, name ->
                files.openRegular(dir, name, forWriting = true)?.use { channel ->
                    if (request.offset !in 0..channel.size()) return@use refused
                    val bytes = ByteBuffer.wrap(payload)
                    while (bytes.hasRemaining()) channel.write(bytes, request.offset + bytes.position())
                    channel.force(true)
                    Ok(request.id)
                } ?: refused
            }
        } ?: Failure(request.id, FailureCode.NOT_FOUND, "${request.path} doesn't exist")
    }

    fun remove(request: RemoveFile): HelperResponse {
        val policy = policy()
        val file = policy.check(request.path)
        val missing = Failure(request.id, FailureCode.NOT_FOUND, "${request.path} doesn't exist")
        return ifThere {
            files.inFolderOf(policy.rootOf(file), file) { dir, name ->
                val path = files.pathOf(dir, name).toPath()
                when {
                    Files.notExists(path, LinkOption.NOFOLLOW_LINKS) -> missing
                    Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && !request.path.endsWith("/") ->
                        Failure(request.id, FailureCode.BAD_REQUEST, "${request.path} is a folder")
                    // Refuses a folder that isn't empty.
                    else -> Ok(request.id).also { Files.delete(path) }
                }
            }
        } ?: missing
    }

    fun makeFolder(request: MakeFolder): HelperResponse {
        val policy = policy()
        val folder = policy.check(request.path)
        val root = policy.rootOf(folder)
        // Every folder down to the one that would hold "." is opened, or made where it's missing.
        return files.inFolderOf(root, File(folder, "."), makeFolder(policy.ownerless(root))) { _, _ -> Ok(request.id) }
    }

    /** Removes the parts of writes that never got their last part. */
    fun abandon() {
        open.forEach { (part, root) ->
            try {
                files.inFolderOf(root, part) { dir, name -> Files.deleteIfExists(files.pathOf(dir, name).toPath()) }
            } catch (ignored: IOException) {
                // A part whose folder has gone, or turned into a link, is left where it is.
            }
        }
        open.clear()
    }

    private fun refusal(
        request: WriteFile,
        dir: Int,
        name: String,
        part: File,
    ): Failure? {
        val problem =
            when {
                files.pathOf(dir, name).isDirectory -> "${request.path} is a folder"
                request.offset != 0L && !continues(files.pathOf(dir, name + PART_SUFFIX), part, request.offset) ->
                    "A part of ${request.path} is missing"
                else -> null
            }
        return problem?.let { Failure(request.id, FailureCode.BAD_REQUEST, it) }
    }

    /**
     * Writes [payload] to the part of [name] in [dir], and on the last part puts the part in [name]'s
     * place. A part that can't be written, given its owner or settled is removed, and the write fails.
     */
    private fun put(
        request: WriteFile,
        payload: ByteArray,
        dir: Int,
        name: String,
        ownerless: Boolean,
    ) {
        val target = files.pathOf(dir, name)
        val part = files.pathOf(dir, name + PART_SUFFIX)
        val first = request.offset == 0L
        // Deleting first removes a link left at the part's name. CREATE_NEW never follows one.
        if (first) Files.deleteIfExists(part.toPath())
        try {
            FileChannel.open(part.toPath(), if (first) NEW_PART else MORE_PART).use { channel ->
                val bytes = ByteBuffer.wrap(payload)
                while (bytes.hasRemaining()) channel.write(bytes)
                if (first) own(ownerless) { ownLikeTarget(dir, target, part) }
                if (request.last) finish(channel, part, request.mtimeMs)
            }
        } catch (e: IOException) {
            Files.deleteIfExists(part.toPath())
            throw e
        }
        if (request.last) {
            Files.move(
                part.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        }
    }

    /** A new part takes the owner of the file it replaces, or of its folder for a new file. */
    private fun ownLikeTarget(
        dir: Int,
        target: File,
        part: File,
    ) {
        if (target.exists()) files.likeFile(target, part) else files.likeFolder(files.pathOf(dir, "."), part)
    }

    /** Makes a folder owned like the folder it is made in, or takes it away again when that fails. */
    private fun makeFolder(ownerless: Boolean): (Int, String) -> Unit =
        { dir, name ->
            val folder = files.pathOf(dir, name)
            Files.createDirectory(folder.toPath())
            try {
                own(ownerless) { files.likeFolder(files.pathOf(dir, "."), folder) }
            } catch (e: IOException) {
                Files.deleteIfExists(folder.toPath())
                throw e
            }
        }

    /** Runs [give], which sets an owner. A volume that keeps none, such as an SD card, may refuse it. */
    private fun own(
        ownerless: Boolean,
        give: () -> Unit,
    ) {
        try {
            give()
        } catch (e: OwnerUnsupported) {
            if (!ownerless) throw e
        }
    }

    /** Whether [opened], the part in its opened folder, is [part] as far as the last request left it. */
    private fun continues(
        opened: File,
        part: File,
        offset: Long,
    ): Boolean =
        part in open &&
            !Files.isSymbolicLink(opened.toPath()) &&
            Files.size(opened.toPath()) == offset

    companion object {
        /** Added to a file's name while its parts are written. */
        const val PART_SUFFIX = ".savehalla-part"

        private val NEW_PART: Set<OpenOption> = setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        private val MORE_PART: Set<OpenOption> =
            setOf(StandardOpenOption.WRITE, StandardOpenOption.APPEND, LinkOption.NOFOLLOW_LINKS)
    }
}

/**
 * Makes a finished part ready to replace its file. Gives [path] the time [mtimeMs], when set,
 * without following a link. Then puts [part]'s bytes on storage, so a power cut after the rename
 * can't leave an empty file.
 */
fun settle(
    part: FileChannel,
    path: File,
    mtimeMs: Long?,
) {
    if (mtimeMs != null) {
        Files
            .getFileAttributeView(path.toPath(), BasicFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS)
            .setTimes(FileTime.fromMillis(mtimeMs), null, null)
    }
    part.force(true)
}
