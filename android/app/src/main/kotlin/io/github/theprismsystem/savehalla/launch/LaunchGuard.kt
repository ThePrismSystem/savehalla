package io.github.theprismsystem.savehalla.launch

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.Ack
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.Resume
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.RoutedRootAccess
import io.github.theprismsystem.savehalla.files.FileAccessFor
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
import io.github.theprismsystem.savehalla.sigil.SigilSaveCollector
import io.github.theprismsystem.savehalla.work.SyncGraph

/**
 * Answers the helper's hold of a starting emulator. It acknowledges the hold at once, so connecting
 * from a cold start fits the helper's answer window, then asks RomM and lets the emulator run.
 */
@DeviceOnly
class LaunchGuard(
    private val graph: SyncGraph,
) {
    suspend fun onHeld(
        session: HelperSession,
        pkg: String,
        pid: Int,
    ) {
        val settings = graph.settings.read()
        val client = graph.romm()
        val deviceId = settings.deviceId
        when {
            !settings.pullsFor(pkg) || client == null || deviceId == null -> resume(session, pkg, pid)
            acked(session, pkg, pid) -> answer(session, pkg, pid, check(session, client, pkg, deviceId))
            // The helper already let it run.
            else -> Unit
        }
    }

    private suspend fun check(
        session: HelperSession,
        client: RommClient,
        pkg: String,
        deviceId: String,
    ): LaunchDecision {
        val access = RoutedRootAccess(HelperRootAccess(session), LocalRootAccess())
        val sync = graph.emulatorSync(client, SigilSaveCollector { root -> FileAccessFor.pick(root, session) })
        return LaunchCheck(client.sync, graph.records::read, { sync.glance(it, access) }).check(pkg, deviceId)
    }

    private suspend fun answer(
        session: HelperSession,
        pkg: String,
        pid: Int,
        decision: LaunchDecision,
    ) {
        when (decision) {
            LaunchDecision.Resume -> resume(session, pkg, pid)
            // Until the launch popup asks, RomM's newer save comes down when the game closes.
            is LaunchDecision.Offer -> resume(session, pkg, pid)
        }
    }

    private suspend fun acked(
        session: HelperSession,
        pkg: String,
        pid: Int,
    ): Boolean =
        try {
            session.call { Ack(it, pkg, pid) }.first is Ok
        } catch (_: HelperGone) {
            false
        }

    private suspend fun resume(
        session: HelperSession,
        pkg: String,
        pid: Int,
    ) {
        try {
            session.call { Resume(it, pkg, pid) }
        } catch (_: HelperGone) {
            // A helper that's gone has let every process run.
        }
    }
}
