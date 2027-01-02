package io.github.theprismsystem.savehalla.core.helper

import io.github.theprismsystem.savehalla.core.definitions.PreferencesDataStore
import io.github.theprismsystem.savehalla.core.files.FolderWalk
import io.github.theprismsystem.savehalla.core.files.attributes
import io.github.theprismsystem.savehalla.core.files.entry
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.NoSuchFileException

/**
 * Answers the app's requests, only inside the folders [policy] allows, and only about packages
 * [emulators] knows: a request naming another package is refused. One connection reaches the folders of
 * [mostPackages] packages at most.
 */
class HelperRequestHandler(
    private val policy: () -> PathPolicy,
    private val onHello: (Hello) -> HelloOk,
    private val onWatch: (Watch) -> Unit,
    private val files: HelperFiles,
    private val emulators: EmulatorControl,
    private val mostPackages: Int = Int.MAX_VALUE,
) {
    private val writer = HelperFileWriter(policy, files)

    /** Cleans up after a client that went away. */
    fun close() = writer.abandon()

    fun handle(
        request: HelperRequest,
        payload: ByteArray = NONE,
    ): Pair<HelperResponse, ByteArray> =
        // Whatever a request runs into is answered: an error left to the thread would end the helper.
        runCatching { dispatch(request, payload) }.getOrElse { e ->
            when (e) {
                is PathRejected -> Failure(request.id, FailureCode.REJECTED_PATH, e.message.orEmpty()) to NONE
                is Exception -> Failure(request.id, FailureCode.IO, e.message.orEmpty()) to NONE
                else -> throw e
            }
        }

    private fun dispatch(
        request: HelperRequest,
        payload: ByteArray,
    ): Pair<HelperResponse, ByteArray> =
        when (request) {
            is WriteFile -> writer.write(request, payload) to NONE
            is WriteAt -> files.writeAt(policy(), request, payload) to NONE
            is RemoveFile -> writer.remove(request) to NONE
            is MakeFolder -> writer.makeFolder(request) to NONE
            is Hello -> hello(request) to NONE
            is Walk -> walk(request) to NONE
            is ListDir -> list(request) to NONE
            is Stat ->
                StatResult(
                    request.id,
                    files.reach(policy(), request.path) { dir, name -> files.pathOf(dir, name).entry(request.path) },
                ) to
                    NONE
            is Read -> read(request)
            is ReadText -> readText(request) to NONE
            is ControlRequest -> (emulators.refusal(request) ?: control(request)) to NONE
        }

    private fun control(request: ControlRequest): HelperResponse =
        when (request) {
            is Watch -> Ok(request.id).also { onWatch(request) }
            is Ack ->
                if (emulators.ack(request.pkg, request.pid)) {
                    Ok(request.id)
                } else {
                    Failure(request.id, FailureCode.NOT_FOUND, "${request.pkg} isn't held")
                }
            is Resume -> Ok(request.id).also { emulators.resume(request.pkg, request.pid) }
            is Running -> {
                val open = emulators.running(request.look, request.end, request.besides)
                RunningPackages(request.id, open.sorted())
            }
            is ReadGrants -> emulators.answer(request)
            is AllowOverlay -> emulators.answer(request)
            is SetBootLine ->
                if (emulators.setBootLine(request.enabled)) {
                    Ok(request.id)
                } else {
                    Failure(request.id, FailureCode.NOT_FOUND, "This firmware has no boot script")
                }
            is Stop ->
                Ok(request.id).also {
                    // A process left held would stay frozen once the helper is gone.
                    emulators.releaseAll()
                }
        }

    private fun hello(request: Hello): HelperResponse =
        when {
            request.protocol != HelperProtocol.VERSION ->
                Failure(
                    request.id,
                    FailureCode.WRONG_PROTOCOL,
                    "The app speaks protocol ${request.protocol} and the helper ${HelperProtocol.VERSION}",
                )
            !emulators.seesApps() ->
                Failure(request.id, FailureCode.APPS_HIDDEN, "Android hides the folders of other apps from it")
            request.packages.toSet().size > mostPackages ->
                Failure(request.id, FailureCode.BAD_REQUEST, "One connection serves $mostPackages package at most")
            else -> emulators.unknown(request.id, request.packages) ?: onHello(request)
        }

    private fun walk(request: Walk): HelperResponse =
        files.reachFolder(policy(), request.root) { dir ->
            FolderWalk.walk(files, dir, request.maxDepth).let { Entries(request.id, it.entries, it.truncated) }
        }
            ?: notFound(request.id, request.root)

    private fun list(request: ListDir): HelperResponse =
        files.reachFolder(policy(), request.path) { dir ->
            // Null when reading it failed. As an empty folder, its saves would look deleted.
            val children = files.pathOf(dir, ".").listFiles() ?: throw IOException("Couldn't list ${request.path}")
            // A child gone since the listing is left out, and so is a link, which could lead anywhere.
            Entries(request.id, children.sortedBy { it.name }.mapNotNull { it.entry(it.name) })
        } ?: notFound(request.id, request.path)

    private fun read(request: Read): Pair<HelperResponse, ByteArray> {
        val refused = Failure(request.id, FailureCode.BAD_REQUEST, "Can't read ${request.path} that way") to NONE
        if (request.offset < 0 || request.length < 0) return refused
        return files.reach(policy(), request.path) { dir, name ->
            files.openRegular(dir, name)?.use { channel ->
                val size = channel.size()
                val left = maxOf(0, size - request.offset)
                val count = minOf(request.length.toLong(), FrameCodec.MAX_PAYLOAD.toLong(), left)
                Data(request.id, eof = request.offset + count >= size) to channel.readAt(request.offset, count.toInt())
            } ?: refused
        } ?: (notFound(request.id, request.path) to NONE)
    }

    private fun readText(request: ReadText): HelperResponse =
        files.reach(policy(), request.path) { dir, name ->
            files.openRegular(dir, name)?.use { channel ->
                channel.readUpTo(MAX_TEXT)?.let { Text(request.id, PreferencesDataStore.decode(request.path, it)) }
                    ?: Failure(request.id, FailureCode.BAD_REQUEST, "${request.path} is too large to read as text")
            }
        } ?: Text(request.id, null)

    private fun notFound(
        id: Long,
        path: String,
    ): Failure = Failure(id, FailureCode.NOT_FOUND, "$path doesn't exist")

    companion object {
        const val MAX_TEXT = 1_048_576

        private val NONE = ByteArray(0)
    }
}

private fun File.entry(name: String): FileEntry? =
    try {
        attributes().takeUnless { it.isSymbolicLink }?.entry(name)
    } catch (_: NoSuchFileException) {
        null
    }

/** The whole file, or null when it holds more than [limit] bytes, however much it grows while it's read. */
private fun FileChannel.readUpTo(limit: Int): ByteArray? {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteBuffer.allocate(BUFFER)
    while (bytes.size() <= limit && read(buffer) >= 0) {
        bytes.write(buffer.array(), 0, buffer.position())
        buffer.clear()
    }
    return bytes.toByteArray().takeIf { it.size <= limit }
}

private const val BUFFER = 64 * 1024

/**
 * [block] in the folder holding [path], reached from its allowed folder without following links.
 * Null when [path] or a folder on the way is missing.
 */
private fun <T : Any> HelperFiles.reach(
    policy: PathPolicy,
    path: String,
    block: (dir: Int, name: String) -> T?,
): T? {
    val file = policy.check(path)
    return ifThere { inFolderOf(policy.rootOf(file), file, block = block) }
}

/** [block] in the folder [path], reached like [reach], or null when it is missing or isn't a folder. */
private fun <T : Any> HelperFiles.reachFolder(
    policy: PathPolicy,
    path: String,
    block: (dir: Int) -> T,
): T? {
    val folder = policy.check(path)
    return ifThere { inFolder(policy.rootOf(folder), folder, block) }
}

/** [count] bytes from [offset], or [EOFException] when the file ends first. */
private fun FileChannel.readAt(
    offset: Long,
    count: Int,
): ByteArray {
    val bytes = ByteBuffer.allocate(count)
    while (bytes.hasRemaining()) {
        if (read(bytes, offset + bytes.position()) <
            0
        ) {
            throw EOFException("The file ended at ${offset + bytes.position()}")
        }
    }
    return bytes.array()
}

/** A refusal of a [Watch], [Running] or [ReadGrants] request naming a package this control doesn't know. */
private fun EmulatorControl.refusal(request: ControlRequest): Failure? =
    when (request) {
        is Watch -> unknown(request.id, request.packages + request.hold)
        is Running -> unknown(request.id, request.look)
        is ReadGrants -> unknown(request.id, listOf(request.pkg))
        // These only end a hold the helper has, whatever package they name.
        is Ack, is Resume -> null
        is AllowOverlay, is SetBootLine, is Stop -> null
    }

/** A refusal naming the first of [packages] this control doesn't know, or null when it knows them all. */
private fun EmulatorControl.unknown(
    id: Long,
    packages: List<String>,
): Failure? =
    packages
        .firstOrNull {
            !knows(it)
        }?.let { Failure(id, FailureCode.BAD_REQUEST, "The helper doesn't serve $it") }

private fun EmulatorControl.answer(request: ReadGrants): HelperResponse =
    grants(request.pkg)?.let { Grants(request.id, it.trees.sorted(), it.allFiles) }
        ?: Failure(request.id, FailureCode.IO, "Android didn't list the folders of ${request.pkg}")

private fun EmulatorControl.answer(request: AllowOverlay): HelperResponse =
    if (allowOverlay()) {
        Ok(request.id)
    } else {
        Failure(request.id, FailureCode.IO, "Android didn't let SaveHalla draw over other apps")
    }
