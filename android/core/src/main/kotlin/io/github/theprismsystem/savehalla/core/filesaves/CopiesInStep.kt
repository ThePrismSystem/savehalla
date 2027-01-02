package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.definitions.PrefsXml
import io.github.theprismsystem.savehalla.core.definitions.WorkingCopies
import io.github.theprismsystem.savehalla.core.definitions.jsonField
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.readSettings
import java.io.IOException

/**
 * Tells which saves in the folder the player chose can sync, for an app that plays from copies of them. A copy that
 * isn't in step has progress the folder lacks. The app would put it aside if the folder's save changed meanwhile.
 */
internal class CopiesInStep(
    private val access: SaveRootAccess,
    private val copies: WorkingCopies,
    private val pkg: String,
) {
    /**
     * Why games can't sync with the folder of the [link], by path. [saves] has the path of each game's save there, and
     * [times] when each copy in [app] was last changed.
     */
    suspend fun leftOut(
        prefs: PrefsXml,
        link: String,
        saves: Map<String, String>,
        app: String,
        times: Map<String, Long>,
    ): Map<String, LeftOut> {
        val format = prefs.value(copies.formatKey + link)?.let { formatIn(it).orEmpty() } ?: copies.format
        val isChanging = copies.changingKey?.let { prefs.value(it + link) } != null
        if (isChanging || format != copies.format) {
            return saves.mapValues { if (isChanging) LeftOut.NEWER_IN_APP else LeftOut.OTHER_FORMAT }
        }
        val stamps = PrefsXml(access.readSettings(copies.stamps, pkg))
        return saves
            .filter { (_, save) ->
                val name = save.substringAfterLast('/')
                val stamp = stamps.value(name.substringBeforeLast('.'))?.toLongOrNull()
                name in times && times[name] != stamp && !sameFile(save, "$app/$name")
            }.mapValues { LeftOut.NEWER_IN_APP }
    }

    private suspend fun sameFile(
        save: String,
        copy: String,
    ): Boolean = access.exists(save) && access.sha256(save) == access.sha256(copy)

    private fun formatIn(text: String): String? =
        try {
            jsonField(text, "format")
        } catch (_: IOException) {
            // Of an unknown format, no save syncs.
            null
        }
}
