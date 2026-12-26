package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.helper.routedAccess
import io.github.theprismsystem.savehalla.sigil.SaveTools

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
