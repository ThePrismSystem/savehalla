package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.foldersOf
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The emulator definitions that ship in the app, plus any [extra] definition JSON texts. */
object DefinitionLoader {
    private val BUILT_IN =
        listOf(
            "3comp",
            "alpine",
            "aps3e",
            "armsx1",
            "armsx2",
            "armsx3",
            "asterwake",
            "azahar",
            "banana-native",
            "cemu",
            "citra-mmj",
            "citron",
            "ctrnative",
            "dolphin",
            "duckstation",
            "eden",
            "emucorex",
            "flycast",
            "fractal",
            "gopher64",
            "hakux",
            "joey64",
            "lemon",
            "lemuroid",
            "melonds",
            "nethersx2",
            "peanuts",
            "pico8",
            "play",
            "pocket-native",
            "pokedaisy",
            "ppsspp",
            "retroarch",
            "rpcsx",
            "scummvm",
            "seedlessds",
            "vita-native",
            "vita3k",
            "watermelonds",
            "wiids",
            "x1-box",
            "x360-mobile",
            "xendroid",
        )
    private val json = Json { ignoreUnknownKeys = false }

    private val builtIn: List<EmulatorDefinition> by lazy {
        BUILT_IN.map { id -> definition(read("$id.json")) }
    }

    fun loadAll(extra: List<String> = emptyList()): List<EmulatorDefinition> =
        (builtIn + extra.map { definition(json.parseToJsonElement(it).jsonObject) }).also { all ->
            requireDistinct("ID", all.map { it.id })
            val labelled = all.flatMap { it.labels.entries }
            val own = all.flatMap { it.packages - it.labels.keys }
            requireDistinct("package", own)
            requireDistinct("package and label", labelled.map { "${it.key} ${it.value}" })
            require(labelled.none { it.key in own }) { "A package with a label needs one in each definition" }
        }

    /** The layouts that SaveHalla packs itself. */
    val packed: Map<String, PackedSaves> by lazy { packedOf(builtIn) }

    /** Saves are packed by their layout alone, so all that [definitions] say of one layout has to be the same. */
    internal fun packedOf(definitions: List<EmulatorDefinition>): Map<String, PackedSaves> =
        definitions
            .flatMap { all -> all.parts.map { it.layout to it.packed } + (all.layout to all.packed) }
            .mapNotNull { (layout, packed) -> packed?.let { layout to it } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (layout, packed) ->
                requireNotNull(packed.distinct().singleOrNull()) { "Two ways to pack the layout $layout" }
            }

    private fun definition(own: JsonObject): EmulatorDefinition =
        json.decodeFromJsonElement<EmulatorDefinition>(withFamily(own) { read("families/$it.json") }).also { made ->
            // Checked only here: RetroArch's settings name its state folder in any way that Android takes.
            made.states.forEach { requireBelowRoot(it.folder) }
        }

    private fun read(file: String): JsonObject =
        requireNotNull(DefinitionLoader::class.java.getResource("/emulators/$file")) { "emulators/$file is missing" }
            .readText()
            .let { json.parseToJsonElement(it).jsonObject }

    /** With two definitions for one package, the second would never be used. */
    private fun requireDistinct(
        what: String,
        names: List<String>,
    ) {
        val twice =
            names
                .groupingBy { it }
                .eachCount()
                .filterValues { it > 1 }
                .keys
        require(twice.isEmpty()) { "Two definitions have the $what ${twice.joinToString()}" }
    }
}

/**
 * The definition in [own] with what the [family] it names has besides. A field of its own replaces the family's.
 * Only their sources are put together.
 */
internal fun withFamily(
    own: JsonObject,
    family: (String) -> JsonObject,
): JsonObject {
    val name = own["family"]?.jsonPrimitive?.content ?: return own
    val shared = family(name)
    require("family" !in shared) { "The family $name can't have a family" }
    val sources = listOf(shared, own).mapNotNull { it["sources"] }.flatMap { it.jsonArray }
    return JsonObject(shared + (own - "family") + ("sources" to JsonArray(sources)))
}

/**
 * These definitions without the packages that are another app's on this device. Some builds take the package name of
 * a well-known app, so such a package counts only while Android shows the label of the emulator. [label] gives that,
 * or null for an app that isn't installed.
 */
fun List<EmulatorDefinition>.installed(label: (String) -> String?): List<EmulatorDefinition> =
    map { definition ->
        val others = definition.labels.filter { (pkg, expected) -> label(pkg) != expected }.keys
        definition.copy(
            packages = definition.packages - others,
            labels = definition.labels - others,
            names = definition.names - others,
            stateMakers = definition.stateMakers - others,
        )
    }

/** The definition of the emulator [pkg], with the name of that very app where its definition is for several. */
fun List<EmulatorDefinition>.forPackage(pkg: String): EmulatorDefinition? =
    firstOrNull { pkg in it.packages }?.let { it.copy(name = it.names[pkg] ?: it.name) }

/**
 * [pkg] and those of [watched] that keep their saves in its folder, as RetroArch's builds do. [saveRoots]
 * are the folders the last syncs used. Another build of the emulator counts until both are known.
 */
fun List<EmulatorDefinition>.sharingFolder(
    pkg: String,
    watched: Set<String>,
    saveRoots: Map<String, String>,
): Set<String> {
    val own = saveRoots[pkg]
    val builds = forPackage(pkg)?.packages.orEmpty()
    return watched
        .filter { other ->
            val theirs = saveRoots[other]
            if (own == null || theirs == null) other in builds else DocumentTree.real(own) == DocumentTree.real(theirs)
        }.toSet() + pkg
}

/** [sharingFolder], with the watched emulators that have a folder for some of their games in common with [pkg]. */
fun List<EmulatorDefinition>.sharingAnyFolder(
    pkg: String,
    watched: Set<String>,
    records: SyncRecords,
): Set<String> {
    val own = records.foldersOf(pkg).map(DocumentTree::real)
    val beside = watched.filter { other -> records.foldersOf(other).any { DocumentTree.real(it) in own } }
    return sharingFolder(pkg, watched, records.saveRoots) + beside
}
