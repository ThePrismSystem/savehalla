package io.github.theprismsystem.savehalla.helper

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.EventPush
import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FailureCode
import io.github.theprismsystem.savehalla.core.helper.Frame
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.helper.HelperJson
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperReply
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import io.github.theprismsystem.savehalla.core.helper.HelperRequestHandler
import io.github.theprismsystem.savehalla.core.helper.HelperResponse
import io.github.theprismsystem.savehalla.core.helper.PathPolicy
import io.github.theprismsystem.savehalla.core.helper.Stop
import io.github.theprismsystem.savehalla.core.helper.Volume
import io.github.theprismsystem.savehalla.core.watch.CloseDetector
import kotlinx.serialization.SerializationException
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Serves the app's connections: one thread each, only for the app's UID. Emulator events go to
 * every client watching that package. When no connected client watches an emulator that closes,
 * the helper wakes the app so it can back up.
 */
@DeviceOnly
class HelperServer(
    private val server: LocalServerSocket,
    private val appUid: Int,
    private val starter: String,
    private val versionCode: Long,
) {
    private val startedAt = System.currentTimeMillis()
    private val clients = CopyOnWriteArrayList<Client>()
    private val detector = CloseDetector()
    private val follower = EventFollower(::onEvent)

    @Volatile
    private var watched: Set<String> = emptySet()

    fun run() {
        follower.start()
        thread(isDaemon = true, name = "close-ticker") {
            while (true) {
                Thread.sleep(TICK_MS)
                val closed = synchronized(detector) { detector.onTick(System.currentTimeMillis()) }
                closed.forEach(::wakeUnlessWatched)
            }
        }
        while (true) accept()
    }

    private fun accept() {
        val socket =
            try {
                server.accept()
            } catch (e: IOException) {
                Log.w(TAG, "Accept failed", e)
                return
            }
        val uid = socket.peerCredentials.uid
        if (uid != appUid) {
            Log.w(TAG, "Refused a connection from UID $uid")
            socket.close()
            return
        }
        val client = Client(socket)
        clients += client
        thread(isDaemon = true, name = "client") { client.serve() }
    }

    private fun onEvent(event: HelperEvent) {
        val closed = synchronized(detector) { detector.onEvent(event) }
        clients.filter { event.pkg in it.watched }.forEach { it.send(EventPush(event = event), NONE) }
        closed.forEach(::wakeUnlessWatched)
    }

    /** Wakes the app for a closed emulator unless a connected client watches it and got the event. */
    private fun wakeUnlessWatched(pkg: String) {
        if (clients.none { pkg in it.watched }) {
            Log.i(TAG, "$pkg closed; waking the app")
            AppWaker.wake(pkg)
        } else {
            Log.i(TAG, "$pkg closed; a connected client watches it")
        }
    }

    /** Packages stay watched after their client leaves, so a close can still wake the app. */
    private fun watch(packages: Set<String>) {
        watched = watched + packages
        follower.watch(watched)
    }

    @DeviceOnly
    private inner class Client(
        private val socket: LocalSocket,
    ) {
        @Volatile
        var packages: Set<String> = emptySet()

        @Volatile
        var watched: Set<String> = emptySet()

        private val output = socket.outputStream
        private val handler =
            HelperRequestHandler(
                policy = { PathPolicy(packages, Volume.defaults(sdCards())) },
                onHello = { hello ->
                    packages = hello.packages.toSet()
                    HelloOk(hello.id, HelperProtocol.VERSION, versionCode, starter, startedAt)
                },
                onWatch = { list ->
                    watched = list.toSet()
                    watch(watched)
                },
                onStop = {},
                ownership = OsFileOwnership(),
            )

        fun serve() {
            try {
                while (true) answer(FrameCodec.read(socket.inputStream) ?: break)
            } catch (e: IOException) {
                Log.i(TAG, "A client went away", e)
            } finally {
                clients -= this
                runCatching { socket.close() }
            }
        }

        private fun answer(frame: Frame) {
            val request =
                try {
                    HelperJson.json.decodeFromString(HelperRequest.serializer(), frame.header.decodeToString())
                } catch (e: SerializationException) {
                    send(Failure(0, FailureCode.BAD_REQUEST, e.message.orEmpty()), NONE)
                    return
                }
            val (response, payload) = handler.handle(request, frame.payload)
            send(response, payload)
            if (request is Stop) {
                Log.i(TAG, "Stopped by the app")
                exitProcess(0)
            }
        }

        fun send(
            response: HelperResponse,
            payload: ByteArray,
        ) {
            try {
                synchronized(output) { HelperReply.write(output, response, payload) }
            } catch (e: IOException) {
                Log.i(TAG, "Couldn't answer a client", e)
            }
        }
    }

    private fun sdCards(): List<String> = File("/mnt/media_rw").list().orEmpty().sorted()

    private companion object {
        const val TAG = "SaveHallaHelper"
        const val TICK_MS = 5_000L
        val NONE = ByteArray(0)
    }
}
