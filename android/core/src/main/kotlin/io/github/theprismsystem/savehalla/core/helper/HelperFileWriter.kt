package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The helper's writes. A file is written whole: its parts go to a file beside it, which replaces
 * it once the last part is in, so an interrupted write leaves the old file as it was.
 */
internal class HelperFileWriter(
    private val policy: () -> PathPolicy,
    private val ownership: FileOwnership,
) {
    fun write(
        request: WriteFile,
        payload: ByteArray,
    ): HelperResponse {
        val target = policy().check(request.path)
        val part = policy().check(request.path + PART_SUFFIX)
        val problem =
            when {
                target.isDirectory -> "${request.path} is a folder"
                request.offset != 0L && part.length() != request.offset -> "A part of ${request.path} is missing"
                else -> null
            }
        if (problem != null) return Failure(request.id, FailureCode.BAD_REQUEST, problem)
        if (request.offset == 0L) {
            makeFolders(target.parentFile, policy().rootOf(target))
            part.writeBytes(payload)
        } else {
            part.appendBytes(payload)
        }
        if (request.last) {
            if (target.exists()) ownership.likeFile(target, part) else ownership.likeFolder(target.parentFile, part)
            Files.move(
                part.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        }
        return Ok(request.id)
    }

    fun remove(request: RemoveFile): HelperResponse {
        val file = policy().check(request.path)
        return when {
            !file.exists() -> Failure(request.id, FailureCode.NOT_FOUND, "${request.path} doesn't exist")
            file.isDirectory -> Failure(request.id, FailureCode.BAD_REQUEST, "${request.path} is a folder")
            else -> Ok(request.id).also { Files.delete(file.toPath()) }
        }
    }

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
