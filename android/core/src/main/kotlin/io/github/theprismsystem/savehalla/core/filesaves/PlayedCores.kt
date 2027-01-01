package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.HarmonyPrefs
import io.github.theprismsystem.savehalla.core.definitions.OtherCore
import io.github.theprismsystem.savehalla.core.definitions.PlatformCore
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess

/** Tells which core plays a game, and so which file is its save, for an app that has a core for each platform. */
internal class PlayedCores(
    private val access: SaveRootAccess,
    private val definition: EmulatorDefinition,
    private val path: (String) -> String,
) {
    private val cores = definition.fileSaves?.cores.orEmpty()

    /** The layout of each game's save. [times] is when each file in the app's folder was last changed. */
    suspend fun layouts(times: Map<String, Long>): (LocalGame) -> String {
        val others =
            cores
                .mapNotNull { (platform, core) ->
                    core.other?.takeIf { isPicked(it, times) }?.let { platform to it.layout }
                }.toMap()
        return { game ->
            others[game.platform]
                ?: cores[game.platform]?.let { layoutOf(it, stemOf(game), times) }
                ?: definition.layout
        }
    }

    private suspend fun isPicked(
        core: OtherCore,
        times: Map<String, Long>,
    ): Boolean {
        val folder = path(core.folder)
        val data = access.readText("$folder/${HarmonyPrefs.DATA}")
        val picked = HarmonyPrefs.value(data, access.readText("$folder/${HarmonyPrefs.LOG}"), core.key)
        return if (picked == null) times.keys.any { it.endsWith(endingOf(core.layout)) } else picked == core.value
    }

    private fun layoutOf(
        core: PlatformCore,
        name: String,
        times: Map<String, Long>,
    ): String {
        val there = (listOf(core.layout) + core.orNewer).filter { name + endingOf(it) in times }
        return there.maxByOrNull { times.getValue(name + endingOf(it)) }
            ?: core.orElse?.takeIf { name + endingOf(it) in times }
            ?: core.layout
    }
}
