package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.readSettings
import io.github.theprismsystem.savehalla.core.sync.redirectsFor
import io.github.theprismsystem.savehalla.core.sync.runOf
import io.github.theprismsystem.savehalla.core.sync.saveRoot
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What SaveHalla finds for each package on devices with the folders and settings in `resolved/`. It holds the
 * definitions to the same result while they change shape.
 */
class ResolvedDefinitionsTest {
    @Serializable
    private data class Device(
        val name: String,
        val folders: List<String>,
        val files: Map<String, String>,
        val found: Found? = null,
    )

    @Serializable
    private data class Found(
        val root: String? = null,
        val isNamed: Boolean = false,
        val redirects: Map<String, String> = emptyMap(),
        val options: Map<String, String> = emptyMap(),
        val profile: String? = null,
        val games: List<String> = emptyList(),
        val ownCards: Boolean = false,
        val gamePreferences: Map<String, String> = emptyMap(),
        val error: String? = null,
    )

    @Serializable
    private data class Facts(
        val name: String,
        val layout: String,
        val platforms: List<String>,
        val extensions: Map<String, List<String>>,
        val rest: List<String>,
    )

    private val folder = File(checkNotNull(javaClass.getResource("/resolved")).toURI())
    private val definitions = DefinitionLoader.loadAll()

    private fun access(device: Device) =
        object : SaveRootAccess {
            private val paths = device.files.keys + device.folders

            override suspend fun exists(path: String) = paths.any { it == path || it.startsWith("$path/") }

            override suspend fun readText(path: String) = device.files[path]

            override suspend fun walk(
                root: String,
                maxDepth: Int,
            ): Walked? {
                if (!exists(root) || root in device.files) return null
                val below =
                    paths
                        .filter { it.startsWith("$root/") }
                        .flatMap { path ->
                            val parts = path.removePrefix("$root/").split('/')
                            (1..minOf(parts.size, maxDepth)).map { parts.take(it).joinToString("/") }
                        }.distinct()
                        .sorted()
                return Walked(below.map { FileEntry(it, "$root/$it" !in device.files, 0, 0) })
            }

            override suspend fun copy(
                path: String,
                into: File,
            ) = error("not read")

            override suspend fun sha256(path: String) = error("not read")

            override suspend fun write(
                path: String,
                from: File,
            ) = error("not written")

            override suspend fun remove(path: String) = error("not written")

            override suspend fun cards() = listOf("/storage/1234-ABCD").filter { exists(it) }
        }

    private fun foundOn(
        device: Device,
        pkg: String,
    ): Found =
        try {
            runBlocking { found(pkg, access(device)) }
        } catch (e: IOException) {
            Found(error = e.message)
        }

    private suspend fun found(
        pkg: String,
        access: SaveRootAccess,
    ): Found {
        val definition = checkNotNull(definitions.forPackage(pkg))
        val root = access.saveRoot(definition, pkg) ?: return Found()
        val run = definition.runOf(pkg, root.path, SaveSnapshot(emptyMap()), access, emptyList())
        return Found(
            root.path,
            root.named,
            access.redirectsFor(definition, pkg, root.path).folders.toSortedMap(),
            run.options.toSortedMap(),
            run.profile,
            definition.gameFolders
                .flatMap { source ->
                    val file = PathTemplate.resolve(source.file, pkg, root = root.path)
                    access.readSettings(file)?.let(source::folders).orEmpty()
                }.distinct(),
            run.ownCards,
            run.gamePreferences,
        )
    }

    private fun facts(pkg: String): Facts {
        val it = checkNotNull(definitions.forPackage(pkg))
        return Facts(
            it.name,
            it.layout,
            it.platforms,
            it.extensions,
            listOf<Any?>(
                it.states,
                it.stateMaker(pkg).takeIf { _ -> it.states.isNotEmpty() },
                it.cardsNamedByTitle,
                it.folderGames,
                it.installedGames,
                it.saveModel,
                it.gameSettings,
                it.ownCards,
                it.unread.map { saves -> saves.copy(note = saves.note.replace("{name}", it.name)) },
                it.zipped,
                it.keyFile?.let { key -> PathTemplate.resolve(key, pkg) },
                it.unplayable,
            ).map { fact -> fact.toString() },
        )
    }

    @Test
    fun everyPackageIsFoundAsBefore() {
        folder.listFiles().orEmpty().filter { it.name != FACTS }.sorted().forEach { file ->
            val devices = Json.decodeFromString<List<Device>>(file.readText())
            val now = devices.map { it.copy(found = foundOn(it, file.nameWithoutExtension)) }
            devices.zip(now).forEach { (then, here) -> assertEquals(then, here, file.name) }
        }
    }

    @Test
    fun everyPackageHasTheSameFacts() {
        val before = Json.decodeFromString<Map<String, Facts>>(File(folder, FACTS).readText())
        val now = definitions.flatMap { it.packages }.sorted().associateWith { facts(it) }
        before.forEach { (pkg, facts) -> assertEquals(facts, now[pkg], pkg) }
    }

    /** A package without a record would go unnoticed in both tests above. */
    @Test
    fun everyPackageHasARecord() {
        val packages = definitions.flatMap { it.packages }.toSortedSet()
        val found =
            folder
                .list()
                .orEmpty()
                .filter { it != FACTS }
                .map { it.removeSuffix(".json") }
        assertEquals(packages, found.toSortedSet())
        assertEquals(
            packages,
            Json.decodeFromString<Map<String, Facts>>(File(folder, FACTS).readText()).keys.toSortedSet(),
        )
    }

    private companion object {
        const val FACTS = "facts.json"
    }
}
