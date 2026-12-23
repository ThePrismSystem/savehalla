package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.EnumSet

/** Answers the app's requests. It only reads, and only inside the folders [policy] allows. */
class HelperRequestHandler(
    private val policy: () -> PathPolicy,
    private val onHello: (Hello) -> HelloOk,
    private val onWatch: (List<String>) -> Unit,
    private val onStop: () -> Unit,
) {
    fun handle(request: HelperRequest): Pair<HelperResponse, ByteArray> =
        try {
            dispatch(request)
        } catch (e: PathRejected) {
            Failure(request.id, FailureCode.REJECTED_PATH, e.message.orEmpty()) to NONE
        } catch (e: IOException) {
            Failure(request.id, FailureCode.IO, e.message.orEmpty()) to NONE
        }

    private fun dispatch(request: HelperRequest): Pair<HelperResponse, ByteArray> =
        when (request) {
            is Hello -> hello(request) to NONE
            is Walk -> walk(request) to NONE
            is ListDir -> list(request) to NONE
            is Stat -> StatResult(request.id, policy().check(request.path).entry(request.path)) to NONE
            is Read -> read(request)
            is ReadText -> readText(request) to NONE
            is Watch -> Ok(request.id).also { onWatch(request.packages) } to NONE
            is Stop -> Ok(request.id).also { onStop() } to NONE
        }

    private fun hello(request: Hello): HelperResponse =
        if (request.protocol == HelperProtocol.VERSION) {
            onHello(request)
        } else {
            Failure(
                request.id,
                FailureCode.WRONG_PROTOCOL,
                "The app speaks protocol ${request.protocol} and the helper ${HelperProtocol.VERSION}",
            )
        }

    private fun walk(request: Walk): HelperResponse {
        val root = policy().check(request.root)
        if (!root.isDirectory) return notFound(request.id, request.root)
        val start = root.toPath()
        val entries = mutableListOf<FileEntry>()
        val visitor =
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(
                    dir: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult = add(dir, attrs)

                override fun visitFile(
                    file: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult = add(file, attrs)

                override fun visitFileFailed(
                    file: Path,
                    exc: IOException,
                ): FileVisitResult = FileVisitResult.CONTINUE

                private fun add(
                    path: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult {
                    if (path == start) return FileVisitResult.CONTINUE
                    val relative = start.relativize(path).joinToString("/")
                    entries += FileEntry(relative, attrs.isDirectory, attrs.size(), attrs.lastModifiedTime().toMillis())
                    return if (entries.size >= MAX_WALK_ENTRIES) FileVisitResult.TERMINATE else FileVisitResult.CONTINUE
                }
            }
        val depth = request.maxDepth.coerceIn(0, MAX_DEPTH)
        Files.walkFileTree(start, EnumSet.noneOf(FileVisitOption::class.java), depth, visitor)
        return Entries(request.id, entries)
    }

    private fun list(request: ListDir): HelperResponse {
        val dir = policy().check(request.path)
        val children = dir.listFiles() ?: return notFound(request.id, request.path)
        return Entries(request.id, children.sortedBy { it.name }.map { requireNotNull(it.entry(it.name)) })
    }

    private fun read(request: Read): Pair<HelperResponse, ByteArray> {
        val file = policy().check(request.path)
        return when {
            !file.exists() -> notFound(request.id, request.path) to NONE
            file.isDirectory || request.offset < 0 || request.length < 0 ->
                Failure(request.id, FailureCode.BAD_REQUEST, "Can't read ${request.path} that way") to NONE
            else ->
                RandomAccessFile(file, "r").use { raf ->
                    val size = raf.length()
                    val left = maxOf(0, size - request.offset)
                    val count = minOf(request.length.toLong(), FrameCodec.MAX_PAYLOAD.toLong(), left)
                    val bytes = ByteArray(count.toInt())
                    raf.seek(request.offset)
                    raf.readFully(bytes)
                    Data(request.id, eof = request.offset + count >= size) to bytes
                }
        }
    }

    private fun readText(request: ReadText): HelperResponse {
        val file = policy().check(request.path)
        return when {
            !file.isFile -> Text(request.id, null)
            file.length() > MAX_TEXT ->
                Failure(request.id, FailureCode.BAD_REQUEST, "${request.path} is too large to read as text")
            else -> Text(request.id, file.readText())
        }
    }

    private fun notFound(
        id: Long,
        path: String,
    ): Failure = Failure(id, FailureCode.NOT_FOUND, "$path doesn't exist")

    private fun File.entry(name: String): FileEntry? =
        if (exists()) FileEntry(name, isDirectory, if (isDirectory) 0 else length(), lastModified()) else null

    companion object {
        const val MAX_TEXT = 1_048_576
        const val MAX_WALK_ENTRIES = 20_000

        /** As deep as sigil lists a save root. */
        const val MAX_DEPTH = 12
        private val NONE = ByteArray(0)
    }
}
