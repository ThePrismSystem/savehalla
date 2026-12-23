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
 * owns the folders written to, so nothing here follows a link it could put in the way: the part is
 * made new, without following one, and a link between the allowed folder and the file is refused.
 */
internal class HelperFileWriter(
    private val policy: () -> PathPolicy,
    private val ownership: FileOwnership,
) {
    /** Parts this client started and hasn't finished, removed when it goes away. */
    private val open = mutableSetOf<File>()

    fun write(
        request: WriteFile,
        payload: ByteArray,
    ): HelperResponse {
        val target = policy().check(request.path)
        val root = policy().rootOf(target)
        val part = File(target.parentFile, target.name + PART_SUFFIX)
        val problem =
            when {
                target.isDirectory -> "${request.path} is a folder"
                request.offset != 0L && !continues(part, request.offset) -> "A part of ${request.path} is missing"
                else -> null
            }
        if (problem != null) return Failure(request.id, FailureCode.BAD_REQUEST, problem)
        if (request.offset == 0L) start(target, root, part, payload) else append(part, payload)
        return when {
            !request.last -> Ok(request.id)
            // The path was resolved when the request came in; a folder swapped for a link since is refused.
            linkBetween(root, part) -> Failure(request.id, FailureCode.BAD_REQUEST, "${request.path} moved")
            else -> {
                Files.move(
                    part.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
                request.mtimeMs?.let { target.setLastModified(it) }
                open -= part
                Ok(request.id)
            }
        }
    }

    fun remove(request: RemoveFile): HelperResponse {
        val file = policy().check(request.path)
        return when {
            !file.exists() -> Failure(request.id, FailureCode.NOT_FOUND, "${request.path} doesn't exist")
            file.isDirectory -> Failure(request.id, FailureCode.BAD_REQUEST, "${request.path} is a folder")
            else -> Ok(request.id).also { Files.delete(file.toPath()) }
        }
    }

    /** Removes the parts of writes that never got their last part. */
    fun abandon() {
        open.forEach { Files.deleteIfExists(it.toPath()) }
        open.clear()
    }

    /** True when a folder between [root] and [file], or [file] itself, is a link. */
    internal fun linkBetween(
        root: File,
        file: File,
    ): Boolean =
        generateSequence(file) { it.parentFile }
            .takeWhile { it != root && it.path.startsWith(root.path + File.separator) }
            .any { Files.isSymbolicLink(it.toPath()) && it != file }

    private fun start(
        target: File,
        root: File,
        part: File,
        payload: ByteArray,
    ) {
        makeFolders(target.parentFile, root)
        // Deleting first removes a link left at the part's name; CREATE_NEW never follows one.
        Files.deleteIfExists(part.toPath())
        Files.newOutputStream(part.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use {
            it.write(payload)
        }
        open += part
        if (target.exists()) ownership.likeFile(target, part) else ownership.likeFolder(target.parentFile, part)
    }

    private fun append(
        part: File,
        payload: ByteArray,
    ) {
        Files.newOutputStream(part.toPath(), StandardOpenOption.APPEND, LinkOption.NOFOLLOW_LINKS).use {
            it.write(payload)
        }
    }

    private fun continues(
        part: File,
        offset: Long,
    ): Boolean =
        part in open &&
            !Files.isSymbolicLink(part.toPath()) &&
            Files.size(part.toPath()) == offset

    /** Makes the folders [dir] needs below the allowed folder [root], each owned like the folder it is made in. */
    private fun makeFolders(
        dir: File,
        root: File,
    ) {
        if (dir.isDirectory) return
        if (dir == root) throw IOException("${root.path} doesn't exist")
        makeFolders(dir.parentFile, root)
        Files.createDirectory(dir.toPath())
        ownership.likeFolder(dir.parentFile, dir)
    }

    companion object {
        /** Added to a file's name while its parts are written. */
        const val PART_SUFFIX = ".savehalla-part"
    }
}
