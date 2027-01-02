package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.helper.routedAccess
import io.github.theprismsystem.savehalla.sigil.SaveTools
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.coroutineScope

/** What reads and writes [pkg]'s saves through [session], the same for syncs, restores and the launch check. */
@DeviceOnly
class EmulatorTools(
    graph: SyncGraph,
    client: RommClient,
    session: HelperSession,
    pkg: String,
) {
    val access = routedAccess(session, graph.sdCards)
    val collector = SaveTools.collector(session)
    val sync = graph.emulatorSync(client, collector)
    val puller = graph.pullRunner(client, session, pkg)
}

/** Runs [block] with [pkg]'s saves in reach, or [without] a RomM account or a helper that starts. */
@DeviceOnly
suspend fun <T> SyncGraph.withTools(
    pkg: String,
    without: () -> T,
    block: suspend (EmulatorTools, HelperSession) -> T,
): T =
    coroutineScope {
        val client = romm()
        val session = client?.let { ensureHelper(this, pkg) as? LaunchResult.Running }?.session
        if (client == null || session == null) {
            without()
        } else {
            try {
                block(EmulatorTools(this@withTools, client, session, pkg), session)
            } finally {
                session.close()
            }
        }
    }
