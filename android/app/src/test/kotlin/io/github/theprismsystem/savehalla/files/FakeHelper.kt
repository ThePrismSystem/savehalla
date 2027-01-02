package io.github.theprismsystem.savehalla.files

import io.github.theprismsystem.savehalla.core.helper.EmulatorControl
import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperFiles
import io.github.theprismsystem.savehalla.core.helper.HelperJson
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import io.github.theprismsystem.savehalla.core.helper.HelperRequestHandler
import io.github.theprismsystem.savehalla.core.helper.HelperResponse
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.PathFolders
import io.github.theprismsystem.savehalla.core.helper.PathPolicy
import io.github.theprismsystem.savehalla.core.helper.PinnedFolders
import io.github.theprismsystem.savehalla.core.helper.Read
import io.github.theprismsystem.savehalla.core.helper.Stop
import io.github.theprismsystem.savehalla.core.helper.Volume
import kotlinx.coroutines.CoroutineScope
import java.io.File
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A helper serving [root] as "/" over pipes, the way the root helper serves the device. */
class FakeHelper(
    root: File,
    packages: Set<String>,
    scope: CoroutineScope,
    version: Long = 1,
    private val onStop: () -> Unit = {},
    /** Why this helper refuses a greeting, or null. */
    private val refusal: (Hello) -> Failure? = { null },
) {
    val reads = AtomicInteger()

    /** Runs before each read is answered, as if the file changed between the app's calls. */
    @Volatile
    var beforeRead: () -> Unit = {}
    private val toHelper = PipedOutputStream()
    private val helperIn = PipedInputStream(toHelper, PIPE)
    private val fromHelper = PipedOutputStream()
    private val appIn = PipedInputStream(fromHelper, PIPE)
    private val handler =
        HelperRequestHandler(
            policy = { PathPolicy(packages, listOf(Volume("/storage/emulated/0", "/data/media/0")), root.path) },
            onHello = { HelloOk(it.id, HelperProtocol.VERSION, version, "external", 0) },
            onWatch = {},
            files = KeepOwnership,
            emulators = NoEmulators,
        )
    val session = HelperSession(appIn, toHelper, scope)

    private val loop =
        thread(isDaemon = true) {
            try {
                while (true) {
                    val frame = FrameCodec.read(helperIn) ?: break
                    val request =
                        HelperJson.json.decodeFromString(
                            HelperRequest.serializer(),
                            frame.header.decodeToString(),
                        )
                    if (request is Read) {
                        reads.incrementAndGet()
                        beforeRead()
                    }
                    val (response, payload) =
                        (request as? Hello)?.let(refusal)?.let { it to ByteArray(0) }
                            ?: handler.handle(request, frame.payload)
                    val header = HelperJson.json.encodeToString(HelperResponse.serializer(), response).toByteArray()
                    FrameCodec.write(fromHelper, header, payload)
                    // The real helper exits once it has answered a stop.
                    if (request is Stop) onStop()
                }
            } catch (_: IOException) {
                // The app side closed.
            }
        }

    /** Stops answering, as a helper that was killed would. */
    fun kill() {
        fromHelper.close()
    }

    fun close() {
        session.close()
        runCatching { fromHelper.close() }
        loop.join(JOIN_MS)
    }

    /** Files the test writes are the test's own already. */
    private object KeepOwnership :
        HelperFiles,
        PinnedFolders by PathFolders() {
        override fun likeFile(
            model: File,
            target: File,
        ) = Unit

        override fun likeFolder(
            folder: File,
            target: File,
        ) = Unit
    }

    /** The fake helper sees no emulators and holds nothing. It knows the folders of one app, [WITH_FOLDER]. */
    private object NoEmulators : EmulatorControl {
        override fun knows(pkg: String) = true

        override fun seesApps() = true

        override fun running(
            look: Collection<String>,
            end: Boolean,
            besides: Int?,
        ) = emptySet<String>()

        override fun grants(pkg: String) = FolderGrants(setOf(FOLDER), allFiles = false).takeIf { pkg == WITH_FOLDER }

        override fun allowOverlay() = true

        override fun setBootLine(enabled: Boolean) = false

        override fun releaseAll() = Unit

        override fun ack(
            pkg: String,
            pid: Int,
        ) = false

        override fun resume(
            pkg: String,
            pid: Int,
        ) = Unit
    }

    companion object {
        const val WITH_FOLDER = "org.folder"
        const val FOLDER = "content://folder"
        private const val PIPE = 4 shl 20
        private const val JOIN_MS = 2_000L
    }
}
