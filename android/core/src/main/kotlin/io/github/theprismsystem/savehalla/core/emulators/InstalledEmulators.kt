package io.github.theprismsystem.savehalla.core.emulators

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnknownNames
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.Settings

/** An installed emulator. [definition] is null for one SaveHalla doesn't support yet. */
data class EmulatorRow(
    val definition: EmulatorDefinition?,
    val pkg: String,
    val name: String,
    val version: String,
    /** How many games it has saves of. Null until SaveHalla has found where it keeps them. */
    val gameCount: Int?,
    val saveRoot: String?,
    val watched: Boolean,
    /** The profiles to choose from, when the emulator keeps saves for more than one. */
    val profiles: List<String>,
    /** Its own sync sends saves and states to this RomM server, so SaveHalla leaves it alone. */
    val syncsItself: Boolean = false,
    /** The games in RomM it has a save of but whose file SaveHalla hasn't found, so they aren't backed up. */
    val withoutFile: List<String> = emptyList(),
    /** Its saves that no game is known for, by name. */
    val unknown: UnknownNames = UnknownNames(),
    /** The last sync found no save folder, and none before it did. */
    val notSetUp: Boolean = false,
)

/** An installed app's version and the name Android shows for it. */
data class InstalledApp(
    val version: String,
    val label: String,
)

/** What earlier runs found of each package: how many games have saves, the save root, the profiles. */
data class EmulatorFacts(
    val games: Map<String, Int> = emptyMap(),
    val saveRoots: Map<String, String> = emptyMap(),
    val profiles: Map<String, List<String>> = emptyMap(),
    val ownSync: Set<String> = emptySet(),
    val withoutFile: Map<String, List<String>> = emptyMap(),
    val unknown: Map<String, UnknownNames> = emptyMap(),
    val notSetUp: Set<String> = emptySet(),
)

object InstalledEmulators {
    /**
     * Supported emulators, then installed ones from the emulator catalog that have no definition.
     * [catalogNames] maps catalog packages to names.
     */
    fun rows(
        installed: Map<String, InstalledApp>,
        catalogNames: Map<String, String>,
        definitions: List<EmulatorDefinition>,
        settings: Settings,
        facts: EmulatorFacts,
    ): Pair<List<EmulatorRow>, List<EmulatorRow>> {
        val supported =
            installed.mapNotNull { (pkg, app) ->
                definitions.forPackage(pkg)?.let { definition ->
                    EmulatorRow(
                        definition,
                        pkg,
                        nameOf(pkg, definitions) { installed[it]?.label },
                        app.version,
                        facts.games[pkg] ?: 0.takeIf { pkg in facts.saveRoots },
                        facts.saveRoots[pkg],
                        pkg in settings.watched,
                        facts.profiles[pkg]
                            .orEmpty()
                            .takeIf { it.size > 1 }
                            .orEmpty(),
                        pkg in facts.ownSync,
                        // Of an emulator that is off, they are as its last sync found them.
                        facts.withoutFile[pkg]
                            .orEmpty()
                            .takeIf { pkg in settings.watched }
                            .orEmpty(),
                        facts.unknown[pkg]?.takeIf { pkg in settings.watched } ?: UnknownNames(),
                        pkg in facts.notSetUp,
                    )
                }
            }
        val known = definitions.flatMap { it.packages }.toSet()
        val unsupported =
            installed
                .filterKeys { it !in known }
                .mapNotNull { (pkg, app) ->
                    catalogNames[pkg]?.let { EmulatorRow(null, pkg, it, app.version, null, null, false, emptyList()) }
                }
        return supported.sortedBy { it.name.lowercase() } to unsupported.sortedBy { it.name.lowercase() }
    }

    /**
     * What to call the emulator [pkg]: the name its definition has for it, else the definition's own. When
     * another app without a name there is installed too, each goes by the name Android shows. [labelOf] gives
     * that name, and null for an app that isn't installed.
     */
    fun nameOf(
        pkg: String,
        definitions: List<EmulatorDefinition>,
        labelOf: (String) -> String?,
    ): String {
        val definition = definitions.forPackage(pkg) ?: return pkg
        val label = labelOf(pkg)
        val others = (definition.packages - pkg - definition.names.keys).mapNotNull(labelOf)
        return when {
            label == null || others.isEmpty() || pkg in definition.names -> definition.name
            label in others -> "$label ($pkg)"
            else -> label
        }
    }

    /** How many of [games] each package has saves of, those synced before included. */
    fun gameCounts(
        games: List<LocalGame>,
        records: SyncRecords,
    ): Map<String, Int> {
        val there = games.map { it.path }.toSet()
        val saved = games.flatMap { game -> game.savedIn.map { it to game.path } }
        val synced =
            records.games.keys
                .filter { it.path in there }
                .map { it.pkg to it.path }
        return (saved + synced).distinct().groupingBy { it.first }.eachCount()
    }
}
