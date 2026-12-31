package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.json.Json

/** The emulator definitions that ship in the app, plus any [extra] definition JSON texts. */
object DefinitionLoader {
    private val BUILT_IN =
        listOf(
            "aps3e",
            "armsx1",
            "armsx3",
            "asterwake",
            "azahar",
            "banana-native",
            "cemu",
            "dolphin",
            "duckstation",
            "eden",
            "hakux",
            "pcsx2",
            "peanuts",
            "ppsspp",
            "ppsspp-duo",
            "retroarch",
            "vita3k",
            "watermelonds",
            "xendroid",
        )
    private val json = Json { ignoreUnknownKeys = false }

    private val builtIn: List<EmulatorDefinition> by lazy {
        BUILT_IN.map { id ->
            val text =
                requireNotNull(DefinitionLoader::class.java.getResource("/emulators/$id.json")) {
                    "emulators/$id.json is missing"
                }.readText()
            json.decodeFromString<EmulatorDefinition>(text)
        }
    }

    fun loadAll(extra: List<String> = emptyList()): List<EmulatorDefinition> =
        (builtIn + extra.map { json.decodeFromString<EmulatorDefinition>(it) }).also { all ->
            requireDistinct("ID", all.map { it.id })
            requireDistinct("package", all.flatMap { it.packages })
        }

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
