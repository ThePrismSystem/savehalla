package io.github.theprismsystem.savehalla

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Stat
import io.github.theprismsystem.savehalla.core.helper.StatResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first

/** The stand-in emulator, and the save it writes. */
internal object StandIn {
    const val FAKE = "io.github.theprismsystem.savehalla.fakeemulator"
    const val SAVE = "/storage/emulated/0/Android/data/$FAKE/files/GC/USA/Card A/01-GSHE-SaveHalla.gci"

    /** The next [type] event of the stand-in, listened for from now on. */
    fun CoroutineScope.next(
        session: HelperSession,
        type: EventType,
    ): Deferred<HelperEvent> =
        async(start = CoroutineStart.UNDISPATCHED) { session.events.first { it.pkg == FAKE && it.type == type } }

    suspend fun HelperSession.saveSize(): Long? = (call { Stat(it, SAVE) }.first as? StatResult)?.entry?.size
}
