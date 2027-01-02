package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition

/**
 * Tells which saves are of systems that [definition] doesn't sync, by the [installed] cores and those that RetroArch
 * [listed] games with. A core whose info file names no system tells nothing.
 */
internal class OtherSystems(
    private val definition: EmulatorDefinition,
    private val installed: InstalledCores,
    private val listed: Map<String, PlayedWith>,
) {
    private var others: List<InstalledCore>? = null

    private suspend fun others(): List<InstalledCore> =
        others ?: installed
            .all()
            .filter { core -> core.systems.any(String::isNotEmpty) && definition.platforms.none(core::plays) }
            .also { others = it }

    /** The folders of the cores that play only such systems. */
    suspend fun folders(): Set<String> = others().map { it.library }.toSet() - installed.playing(definition)

    /** What the saves of the games are called, in lower case, that were played with those cores only. */
    suspend fun names(): Set<String> {
        val cores = others().map { it.name }.toSet()
        return listed.entries
            .groupBy({ stemOf(it.value.contentOf(it.key)).lowercase() }, { it.value.core })
            .filterValues { cores.containsAll(it) }
            .keys
    }

    private suspend fun InstalledCores.playing(of: EmulatorDefinition): Set<String> =
        all().filter { of.platforms.any(it::plays) }.map { it.library }.toSet()
}
