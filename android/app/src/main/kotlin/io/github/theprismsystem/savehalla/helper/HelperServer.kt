package io.github.theprismsystem.savehalla.helper

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.Build
import android.os.Process
import android.system.Os
import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.AppPresence
import io.github.theprismsystem.savehalla.core.helper.EmulatorControl
import io.github.theprismsystem.savehalla.core.helper.EventPush
import io.github.theprismsystem.savehalla.core.helper.EventType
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
import io.github.theprismsystem.savehalla.core.helper.PackagesList
import io.github.theprismsystem.savehalla.core.helper.PathPolicy
import io.github.theprismsystem.savehalla.core.helper.Stop
import io.github.theprismsystem.savehalla.core.helper.Volume
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.start.BootScript
import io.github.theprismsystem.savehalla.core.start.StartCommand
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.core.watch.CloseDetector
import io.github.theprismsystem.savehalla.core.watch.HoldRecord
import io.github.theprismsystem.savehalla.core.watch.HoldTime
import io.github.theprismsystem.savehalla.core.watch.LaunchGate
import io.github.theprismsystem.savehalla.core.watch.OpenApps
import io.github.theprismsystem.savehalla.core.watch.ProcessOwner
import kotlinx.serialization.SerializationException
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Serves the app's connections, one thread each and only for the app's UID. Ends once the app is
 * uninstalled.
 *
 * Emulator events go to every client watching that package. When no connected client watches an
 * emulator that closes, the helper wakes the app so it can back up. An emulator the app asked to
 * hold is paused as it starts, before anyone is told. It is resumed when the app answers or the
 * [LaunchGate] says so.
 */
@DeviceOnly
class HelperServer(
    private val server: LocalServerSocket,
    private val app: AppPresence,
    private val starter: String,
    private val versionCode: Long,
    /** The packages the app may name: its emulator definitions'. */
    private val known: Set<String>,
) {
    private val startedAt = System.currentTimeMillis()
    private val clients = CopyOnWriteArrayList<Client>()
    private val refused = mutableSetOf<Int>()
    private val detector = CloseDetector()
    private val openApps = OpenApps(::adjOf, AppOps::activities)
    private val gate = LaunchGate(limitMs = HoldTime.on(Build.VERSION.SDK_INT).limitMs)
    private val owner =
        ProcessOwner(File("/proc")) { pkg ->
            runCatching { PackagesList.uidOf(File(PackagesList.PATH).readText(), pkg) }.getOrNull()
        }
    private val record = HoldRecord(File(HelperNames.holdRecord(BuildConfig.APPLICATION_ID)), owner::startOf)
    private val follower = EventFollower(::onEvent, owner)

    @Volatile
    private var watched: Set<String> = emptySet()

    @Volatile
    private var holding: Set<String> = emptySet()

    private val emulators =
        object : EmulatorControl {
            override fun knows(pkg: String) = pkg in known

            override fun seesApps() = PackagesList.showsApps(File("/"))

            override fun running(
                look: Collection<String>,
                end: Boolean,
                besides: Int?,
            ): Set<String> {
                // Reads /proc each time. The event log can miss a start, as while logcat restarts.
                watch(look.toSet())
                val now = System.currentTimeMillis()
                val (all, settling) = synchronized(detector) { detector.processes() to detector.settling(now) }
                val processes =
                    all
                        .mapValues { (_, pids) ->
                            pids - setOfNotNull(besides)
                        }.filterValues { it.isNotEmpty() }
                return if (end) {
                    openApps.afterEnding(processes, look, settling, AppOps::end)
                } else {
                    openApps.of(processes)
                }
            }

            override fun ack(
                pkg: String,
                pid: Int,
            ) = synchronized(detector) { gate.ack(pkg, pid) }

            override fun resume(
                pkg: String,
                pid: Int,
            ) {
                synchronized(detector) { gate.release(pkg, pid) }?.let(::release)
            }

            override fun releaseAll() = synchronized(detector) { gate.releaseAll() }.forEach(::release)

            override fun grants(pkg: String) = AppOps.grants(pkg)

            override fun allowOverlay() = AppOps.allowOverlay()

            override fun setBootLine(enabled: Boolean) = BootLine.set(enabled)
        }

    /** Lets every held emulator run again, for when the helper is about to end. */
    fun releaseAll() = emulators.releaseAll()

    fun run() {
        if (starter == StartFile.STARTER) BootLine.refresh()
        record.left().filter { owner.isStopped(it, known) }.forEach {
            Log.i(TAG, "Resuming $it, which a helper that was killed had held")
            Signals.resume(it)
        }
        record.settled()
        follower.start()
        thread(isDaemon = true, name = "close-ticker") {
            while (true) {
                Thread.sleep(TICK_MS)
                val closed = synchronized(detector) { detector.onTick(System.currentTimeMillis()) }
                closed.forEach(::wakeUnlessWatched)
                val now = System.currentTimeMillis()
                openApps.ended(synchronized(detector) { detector.ending(now) }, now).forEach(::onEvent)
            }
        }
        thread(isDaemon = true, name = "hold-ticker") {
            while (true) {
                Thread.sleep(HOLD_TICK_MS)
                synchronized(detector) { gate.due(System.currentTimeMillis()) }.forEach(::release)
            }
        }
        thread(isDaemon = true, name = "app-check") {
            while (app.uid() != null) Thread.sleep(APP_CHECK_MS)
            Log.i(TAG, "SaveHalla was uninstalled")
            releaseAll()
            Uninstalled.cleanUp()
            exitProcess(0)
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
        if (!app.serves(uid)) {
            // Once for each, as an app could connect again and again.
            if (refused.add(uid)) Log.w(TAG, "Refused connections from UID $uid")
            socket.close()
            return
        }
        val client = Client(socket)
        clients += client
        thread(isDaemon = true, name = "client") { client.serve() }
    }

    private fun onEvent(event: HelperEvent) {
        val (closed, held) =
            synchronized(detector) {
                // It started again while the helper asked Android about it.
                if (event.type == EventType.ENDED && event.pkg !in detector.ending(event.atMs)) return
                val closed = detector.onEvent(event)
                val others = { detector.processes()[event.pkg].orEmpty() - event.pid }
                val hold =
                    gate.onEvent(event, holding, detector.closed(), System.currentTimeMillis()) {
                        openApps.anyInUse(others())
                    }
                closed to hold?.takeIf(::stop)
            }
        push(event)
        if (held != null) held(held)
        closed.forEach(::wakeUnlessWatched)
    }

    /**
     * Pauses the process of [hold]. This is under the lock that a release takes the hold with, so its resume can't come
     * before the pause. False for a process that isn't really the emulator, whatever the event said.
     */
    private fun stop(hold: LaunchGate.Hold): Boolean {
        if (!owner.owns(hold.pid, hold.pkg)) {
            Log.w(TAG, "Not holding ${hold.pid}: it isn't ${hold.pkg}")
            gate.release(hold.pkg, hold.pid)
            return false
        }
        record.add(hold.pid)
        Signals.stop(hold.pid)
        return true
    }

    private fun held(hold: LaunchGate.Hold) {
        Log.i(TAG, "Holding ${hold.pkg} (${hold.pid})")
        if (!push(HelperEvent(EventType.HELD, hold.pkg, hold.pid, hold.atMs, hold.warm))) {
            AppWaker.wakeForHold(hold)
        }
    }

    private fun release(hold: LaunchGate.Hold) {
        Log.i(TAG, "Resuming ${hold.pkg} (${hold.pid})")
        Signals.resume(hold.pid)
        record.remove(hold.pid)
        push(HelperEvent(EventType.RELEASED, hold.pkg, hold.pid, System.currentTimeMillis()))
    }

    /** Sends [event] to the clients watching its package. False when none does. */
    private fun push(event: HelperEvent): Boolean {
        val watching = clients.filter { event.pkg in it.watched }
        watching.forEach { it.send(EventPush(event = event), NONE) }
        return watching.isNotEmpty()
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
        private val policies = PolicyCache({ named -> PathPolicy(named, Volume.defaults(sdCards())) })
        private val handler =
            HelperRequestHandler(
                policy = policies::current,
                onHello = { hello ->
                    packages = hello.packages.toSet()
                    policies.hello(packages)
                    HelloOk(hello.id, HelperProtocol.VERSION, versionCode, starter, startedAt)
                },
                onWatch = { request ->
                    watched = request.packages.toSet()
                    holding = request.hold.toSet()
                    watch(watched)
                },
                files = OsHelperFiles(),
                emulators = emulators,
                mostPackages = if (BuildConfig.DEBUG) Int.MAX_VALUE else 1,
            )

        fun serve() {
            try {
                while (true) answer(FrameCodec.read(socket.inputStream) ?: break)
            } catch (e: IOException) {
                Log.i(TAG, "A client went away", e)
            } finally {
                clients -= this
                runCatching { handler.close() }
                runCatching { socket.close() }
            }
        }

        private fun answer(frame: Frame) {
            val request =
                try {
                    HelperJson.json.decodeFromString(HelperRequest.serializer(), frame.header.decodeToString())
                } catch (e: SerializationException) {
                    // Answered with the request's own id, so the call waiting for it ends.
                    send(
                        Failure(
                            HelperJson.idOf(frame.header.decodeToString()),
                            FailureCode.BAD_REQUEST,
                            e.message.orEmpty(),
                        ),
                        NONE,
                    )
                    return
                }
            val before = watched
            val (response, payload) = handler.handle(request, frame.payload)
            send(response, payload)
            if (request is Watch) catchUp(watched - before)
            if (request is Stop) {
                Log.i(TAG, "Stopped by the app")
                exitProcess(0)
            }
        }

        /**
         * Tells a client that starts watching [pkgs] which of them are already running, so it can
         * tell when they close. It also tells since when they've been in the background.
         */
        private fun catchUp(pkgs: Set<String>) {
            if (pkgs.isEmpty()) return
            val events = synchronized(detector) { detector.replay(pkgs, System.currentTimeMillis()) }
            events.forEach { send(EventPush(event = it), NONE) }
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
        const val TAG = HelperNames.LOG_TAG
        const val TICK_MS = 5_000L
        const val HOLD_TICK_MS = 250L
        const val APP_CHECK_MS = 60_000L

        /** An empty payload. */
        val NONE = ByteArray(0)
    }
}

/** The boot script's line that starts this helper. The helper's class path is its APK. */
@DeviceOnly
private object BootLine {
    private const val TAG = HelperNames.LOG_TAG

    /** The script AYN's firmware runs as root at boot. */
    private const val SCRIPT = "/data/boot_start.sh"

    /** Root and Android itself. */
    private val SYSTEM_UIDS = setOf(0, Process.SYSTEM_UID)

    fun set(enabled: Boolean) = script().set(line(), enabled)

    /** Points the line at this APK when the helper starts from the script, as it does after an update. */
    fun refresh() {
        try {
            script().refresh(line())
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't update the boot script", e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Couldn't update the boot script", e)
        }
    }

    private fun script() = BootScript(File(SCRIPT), OsFileOwnership()) { Os.lstat(it.path).st_uid in SYSTEM_UIDS }

    private fun line() = StartCommand.bootLine(System.getProperty("java.class.path").orEmpty(), StartFile.STARTER)
}

/** What SaveHalla left outside its own folders, for the helper to take away once the app is gone. */
@DeviceOnly
private object Uninstalled {
    /** Shared storage as root sees it. */
    private const val STORAGE = "/data/media/0"

    fun cleanUp() {
        runCatching { BootLine.set(false) }
            .onFailure { Log.w(HelperNames.LOG_TAG, "Couldn't take the line out of the boot script", it) }
        File(STORAGE, StartFile.PATH).delete()
        // Only when nothing else is in it.
        File(STORAGE, StartFile.FOLDER).delete()
    }
}

/** How readily Android ends the process [pid], or null once it has gone. */
@DeviceOnly
private fun adjOf(pid: Int): Int? =
    try {
        File("/proc/$pid/oom_score_adj").readText().trim().toIntOrNull()
    } catch (_: IOException) {
        null
    }
