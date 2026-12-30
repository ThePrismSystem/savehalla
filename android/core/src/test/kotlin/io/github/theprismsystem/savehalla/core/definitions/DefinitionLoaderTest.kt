package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.xbox.XboxSaveUnit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefinitionLoaderTest {
    private val all = DefinitionLoader.loadAll()

    @Test
    fun loadsEveryDefinition() {
        assertEquals(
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
            ),
            all.map { it.id }.sorted(),
        )
    }

    @Test
    fun everyLayoutIsOneSigilOrSaveHallaReads() {
        // hakuX's drive is folders, which SaveHalla reads itself. Sigil reads Xbox saves only from
        // an image.
        all.forEach { assertTrue(it.layout in SIGIL_LAYOUTS + XboxSaveUnit.LAYOUT, "${it.id} has layout ${it.layout}") }
    }

    @Test
    fun packagesAreUnique() {
        val packages = all.flatMap { it.packages }
        assertEquals(packages.size, packages.toSet().size)
    }

    @Test
    fun stateMakersNameEveryPackageOrNone() {
        all.filter { it.stateMakers.isNotEmpty() }.forEach {
            assertEquals(it.packages.toSet(), it.stateMakers.keys, it.id)
        }
    }

    @Test
    fun forPackageFindsDolphin() {
        assertEquals("dolphin", DefinitionLoader.loadAll().forPackage("org.dolphinemu.dolphinemu")?.id)
    }

    @Test
    fun forPackageOfUnknownAppIsNull() {
        assertNull(DefinitionLoader.loadAll().forPackage("com.example.notanemulator"))
    }

    @Test
    fun stateRegexesCompile() {
        all.flatMap { it.states }.forEach { Regex(it.pattern) }
    }

    @Test
    fun everyDefinitionNamesItsSources() {
        all.forEach { assertTrue(it.sources.isNotEmpty(), it.id) }
    }

    @Test
    fun extensionsAreLowerCaseWithoutDots() {
        all.flatMap { it.extensions.values.flatten() }.forEach {
            assertEquals(it.lowercase(), it)
            assertTrue(!it.startsWith("."), it)
        }
    }

    @Test
    fun extraDefinitionsAreAdded() {
        val extra =
            """{"id":"fake","name":"Fake","packages":["com.example.fake"],"layout":"dolphin_standalone",""" +
                """"platforms":["gamecube"],"extensions":{"gamecube":["iso"]},"saveRoot":["{android_data}/files"],""" +
                """"sources":["test"]}"""
        assertEquals("fake", DefinitionLoader.loadAll(listOf(extra)).forPackage("com.example.fake")?.id)
    }

    @Test
    fun sourceMissingItsKeyFailsAtLoad() {
        // Without the check, it would fail at the first sync instead, as no save root found.
        val noKey =
            """{"id":"x","name":"X","packages":[],"layout":"eden","platforms":[],"extensions":{},""" +
                """"saveRoot":[],"saveRootFrom":[{"file":"{app_data}/p.xml","format":"prefs-xml"}],"sources":[]}"""
        assertFails { DefinitionLoader.loadAll(listOf(noKey)) }
    }

    @Test
    fun gameFolderListMissingItsElementFailsAtLoad() {
        val noElement =
            """{"id":"x","name":"X","packages":[],"layout":"eden","platforms":[],"extensions":{},""" +
                """"saveRoot":[],"gameFolders":[{"file":"{app_data}/f.xml","format":"xml-list"}],"sources":[]}"""
        assertFails { DefinitionLoader.loadAll(listOf(noElement)) }
    }

    @Test
    fun pathsUseOnlyKnownPlaceholders() {
        // A typo such as {app-data} would stay in the path, and the emulator would seem to have no saves.
        val known = setOf("shared", "android_data", "app_data", "package", "root", "sd", "serial")
        all.forEach { definition ->
            val paths =
                Json
                    .encodeToJsonElement(EmulatorDefinition.serializer(), definition.copy(sources = emptyList()))
                    .strings()
                    .filterNot { it.startsWith("^") }
            // A count in a pattern, such as {16}, is no placeholder.
            val used = paths.flatMap { path -> Regex("""\{([^}\d]*)\}""").findAll(path).map { it.groupValues[1] } }
            assertTrue(known.containsAll(used), "${definition.id}: ${used - known}")
        }
    }

    @Test
    fun perCoreAndMelonSavesTogetherFailAtLoad() {
        // Either alone settles how saves are found. With both, one would win without a word.
        val melon = all.single { it.melonSaves != null }
        assertFails { melon.copy(perCore = true) }
        assertEquals(SaveModel.Melon(checkNotNull(melon.melonSaves)), melon.saveModel)
        assertEquals(SaveModel.PerCore, all.first { it.perCore }.saveModel)
        assertEquals(SaveModel.Plain, all.first { it.id == "dolphin" }.saveModel)
    }

    @Test
    fun unknownKeyFails() {
        val typo =
            """{"id":"x","name":"X","packages":[],"layout":"eden","platforms":[],"extensions":{},""" +
                """"saveRoot":[],"sources":[],"savRoot":[]}"""
        assertFailsWith<SerializationException> { DefinitionLoader.loadAll(listOf(typo)) }
    }

    private fun JsonElement.strings(): List<String> =
        when (this) {
            is JsonObject -> values.flatMap { it.strings() }
            is JsonArray -> flatMap { it.strings() }
            is JsonPrimitive -> listOfNotNull(contentOrNull)
        }

    @Test
    fun fieldsAFormatIgnoresAreRefused() {
        val condition = PreferenceCondition("a", "b")
        listOf(
            { SaveRootSource("f", SourceFormat.INI, "k", onlyIf = condition) },
            { SaveRootSource("f", SourceFormat.YAML_KEY, "k", section = "s") },
            { GameFolderSource("f", SourceFormat.PREFS_XML, key = "k", section = "s") },
            { GameFolderSource("f", SourceFormat.PREFS_XML, key = "k", keyPattern = "k") },
            { GameFolderSource("f", SourceFormat.INI, keyPattern = "k", element = "e") },
            { StateRule("states", "^(?<id>.*)$", IdForm.TITLE_ID) },
            { StateRule("states", "^(?<id>.*)(?<slot>$", IdForm.TITLE_ID) },
        ).forEach { definition -> assertFailsWith<IllegalArgumentException> { definition() } }
    }

    @Test
    fun aTomlGameFolderIsReadInItsTable() {
        val source = GameFolderSource("f", SourceFormat.TOML, section = "Storage", key = "games")
        assertEquals(listOf("/right"), source.read("games = '/wrong'\n[Storage]\ngames = '/right'\n"))
    }

    @Test
    fun aSecondDefinitionOfAnIdOrPackageIsRefused() {
        fun definition(
            id: String,
            pkg: String,
        ) = """{"id":"$id","name":"X","packages":["$pkg"],"layout":"x","platforms":["n64"],""" +
            """"extensions":{"n64":["z64"]},"saveRoot":["/x"]}"""
        assertFailsWith<IllegalArgumentException> { DefinitionLoader.loadAll(listOf(definition("dolphin", "org.x"))) }
        val taken =
            DefinitionLoader
                .loadAll()
                .first()
                .packages
                .first()
        assertFailsWith<IllegalArgumentException> { DefinitionLoader.loadAll(listOf(definition("x", taken))) }
        assertEquals("x", DefinitionLoader.loadAll(listOf(definition("x", "org.x"))).last().id)
    }

    @Test
    fun buildsWithOneSaveFolderShareIt() {
        val all = DefinitionLoader.loadAll()
        val ppsspp = "org.ppsspp.ppsspp"
        val gold = "org.ppsspp.ppssppgold"
        val dolphin = "org.dolphinemu.dolphinemu"
        val watched = setOf(ppsspp, gold, dolphin)
        val roots = mapOf(ppsspp to "/sd/PSP", gold to "/sd/PSP", dolphin to "/data/dolphin")
        assertEquals(setOf(ppsspp, gold), all.sharingFolder(ppsspp, watched, roots))
        assertEquals(setOf(dolphin), all.sharingFolder(dolphin, watched, roots))
        assertEquals(setOf(ppsspp), all.sharingFolder(ppsspp, watched, roots + (gold to "/sd/Gold")))
        // Not known until both have synced once.
        assertEquals(setOf(ppsspp, gold), all.sharingFolder(ppsspp, watched, roots - gold))
        assertEquals(setOf(ppsspp, gold), all.sharingFolder(ppsspp, watched, emptyMap()))
        assertEquals(setOf("com.example.unknown"), all.sharingFolder("com.example.unknown", watched, emptyMap()))
    }

    @Test
    fun aTwinIsAnotherWatchedPackageWithTheSameLayout() {
        val all = DefinitionLoader.loadAll()
        val gold = "org.ppsspp.ppssppgold"
        assertTrue(all.hasTwin("org.ppsspp.ppsspp", setOf("org.ppsspp.ppsspp", gold)))
        assertFalse(all.hasTwin("org.ppsspp.ppsspp", setOf("org.ppsspp.ppsspp", "org.dolphinemu.dolphinemu")))
        assertFalse(all.hasTwin("com.example.unknown", setOf(gold)))
    }
}
