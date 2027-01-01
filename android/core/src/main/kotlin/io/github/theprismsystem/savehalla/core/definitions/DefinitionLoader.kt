package io.github.theprismsystem.savehalla.core.definitions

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
            "aps3e",
            "armsx1",
            "armsx2",
            "armsx3",
            "asterwake",
            "azahar",
            "banana-native",
            "cemu",
            "dolphin",
            "duckstation",
            "eden",
            "hakux",
            "nethersx2",
            "peanuts",
            "ppsspp",
            "retroarch",
            "vita3k",
            "watermelonds",
            "xendroid",
        )
    private val json = Json { ignoreUnknownKeys = false }

    private val builtIn: List<EmulatorDefinition> by lazy {
        BUILT_IN.map { id -> definition(read("$id.json")) }
    }

    fun loadAll(extra: List<String> = emptyList()): List<EmulatorDefinition> =
        (builtIn + extra.map { definition(json.parseToJsonElement(it).jsonObject) }).also { all ->
            requireDistinct("ID", all.map { it.id })
            requireDistinct("package", all.flatMap { it.packages })
        }

    private fun definition(own: JsonObject): EmulatorDefinition =
        json.decodeFromJsonElement(withFamily(own) { read("families/$it.json") })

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
            if (own == null || theirs == null) other in builds else own == theirs
        }.toSet() + pkg
}

/** Whether one of [watched] other than [pkg] saves in the same layout, as another build of the emulator does. */
fun List<EmulatorDefinition>.hasTwin(
    pkg: String,
    watched: Set<String>,
): Boolean {
    val layout = forPackage(pkg)?.layout
    return filter { it.layout == layout }.any { twin -> twin.packages.any { it != pkg && it in watched } }
}
