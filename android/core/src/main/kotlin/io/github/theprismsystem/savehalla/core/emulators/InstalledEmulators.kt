package io.github.theprismsystem.savehalla.core.emulators

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.settings.Settings

/** An installed emulator; [definition] is null for one SaveHalla doesn't support yet. */
data class EmulatorRow(
    val definition: EmulatorDefinition?,
    val pkg: String,
    val name: String,
    val version: String,
    val gameCount: Int,
    val saveRoot: String?,
    val watched: Boolean,
    /** The profiles to pick from, when the emulator keeps saves for more than one. */
    val profiles: List<String>,
    /** Its own sync sends saves and states to this RomM server, so SaveHalla leaves it alone. */
    val syncsItself: Boolean = false,
)

/** What earlier runs found: games per definition ID, save roots and profiles per package. */
data class EmulatorFacts(
    val games: Map<String, Int> = emptyMap(),
    val saveRoots: Map<String, String> = emptyMap(),
    val profiles: Map<String, List<String>> = emptyMap(),
    val ownSync: Set<String> = emptySet(),
)

object InstalledEmulators {
    /**
     * Supported emulators, then installed ones from the emulator catalog that have no definition.
     * [installed] maps each installed package to its version; [catalogNames] maps catalog packages to names.
     */
    fun rows(
        installed: Map<String, String>,
        catalogNames: Map<String, String>,
        definitions: List<EmulatorDefinition>,
        settings: Settings,
        facts: EmulatorFacts,
    ): Pair<List<EmulatorRow>, List<EmulatorRow>> {
        val supported =
            installed.mapNotNull { (pkg, version) ->
                definitions.forPackage(pkg)?.let { definition ->
                    EmulatorRow(
                        definition,
                        pkg,
                        definition.name,
                        version,
                        facts.games[definition.id] ?: 0,
                        facts.saveRoots[pkg],
                        pkg in settings.watched,
                        facts.profiles[pkg]
                            .orEmpty()
                            .takeIf { it.size > 1 }
                            .orEmpty(),
                        pkg in facts.ownSync,
                    )
                }
            }
        val known = definitions.flatMap { it.packages }.toSet()
        val unsupported =
            installed
                .filterKeys { it !in known }
                .mapNotNull { (pkg, version) ->
                    catalogNames[pkg]?.let { EmulatorRow(null, pkg, it, version, 0, null, false, emptyList()) }
                }
        return supported.sortedBy { it.name.lowercase() } to unsupported.sortedBy { it.name.lowercase() }
    }

    /** Games in the library for each definition, by the platforms it plays. */
    fun gameCounts(
        index: LibraryIndex,
        definitions: List<EmulatorDefinition>,
    ): Map<String, Int> =
        definitions
            .associate { definition -> definition.id to index.games.count(definition::plays) }
            .filterValues { it > 0 }
}
