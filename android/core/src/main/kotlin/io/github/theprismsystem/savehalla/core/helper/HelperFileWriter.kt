package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * The helper's writes. A file is written whole: its parts go to a file beside it, which replaces
 * it once the last part is in, so an interrupted write leaves the old file as it was. The emulator
 * owns the folders written to, so each write goes through folders opened from the allowed folder
 * without following links ([PinnedFolders]), and the part is made new, without following one.
 */
internal class HelperFileWriter(
    private val policy: () -> PathPolicy,
    private val files: HelperFiles,
) {
    /** Parts this client started and hasn't finished, with their allowed folders, removed when it goes away. */
    private val open = mutableMapOf<File, File>()

    /** Makes a folder owned like the folder it is made in. */
    private val makeFolder: (Int, String) -> Unit = { dir, name ->
        val folder = files.pathOf(dir, name)
        Files.createDirectory(folder.toPath())
        files.likeFolder(files.pathOf(dir, "."), folder)
    }

    fun write(
        request: WriteFile,
        payload: ByteArray,
    ): HelperResponse {
        val policy = policy()
        val target = policy.check(request.path)
        val part = File(target.parentFile, target.name + PART_SUFFIX)
        val root = policy.rootOf(target)
        return files.inFolderOf(root, target, makeFolder.takeIf { request.offset == 0L }) { dir, name ->
            refusal(request, dir, name, part) ?: run {
                if (request.offset == 0L) open[part] = root
                put(request, payload, dir, name)
                if (request.last) open -= part
                Ok(request.id)
            }
        }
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
                    Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) ->
                        Failure(request.id, FailureCode.BAD_REQUEST, "${request.path} is a folder")
                    else -> Ok(request.id).also { Files.delete(path) }
                }
            }
        } ?: missing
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

    /** Writes [payload] to the part of [name] in [dir], and on the last part puts the part in [name]'s place. */
    private fun put(
        request: WriteFile,
        payload: ByteArray,
        dir: Int,
        name: String,
    ) {
        val target = files.pathOf(dir, name)
        val part = files.pathOf(dir, name + PART_SUFFIX)
        if (request.offset == 0L) start(dir, target, part, payload) else append(part, payload)
        if (request.last) {
            Files.move(
                part.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            request.mtimeMs?.let { target.setLastModified(it) }
        }
    }

    private fun start(
        dir: Int,
        target: File,
        part: File,
        payload: ByteArray,
    ) {
        // Deleting first removes a link left at the part's name; CREATE_NEW never follows one.
        Files.deleteIfExists(part.toPath())
        Files.newOutputStream(part.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use {
            it.write(payload)
        }
        if (target.exists()) files.likeFile(target, part) else files.likeFolder(files.pathOf(dir, "."), part)
    }

    private fun append(
        part: File,
        payload: ByteArray,
    ) {
        Files.newOutputStream(part.toPath(), StandardOpenOption.APPEND, LinkOption.NOFOLLOW_LINKS).use {
            it.write(payload)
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
    }
}
