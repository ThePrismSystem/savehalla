package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefinitionLoaderTest {
    @Test
    fun retroArchNamesTheSystemsItLeavesOut() {
        val leftOut = DefinitionLoader.loadAll().filter { it.leftOutSystems.isNotEmpty() }
        assertEquals(listOf("retroarch"), leftOut.map { it.id })
        assertEquals(
            listOf("SNES", "NES", "PC Engine", "Neo Geo Pocket", "WonderSwan", "Lynx"),
            leftOut.single().leftOutSystems,
        )
    }

    private val all = DefinitionLoader.loadAll()

    @Test
    fun loadsEveryDefinition() {
        assertEquals(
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
            ),
            all.map { it.id }.sorted(),
        )
    }

    @Test
    fun everyFileIsListed() {
        val folder = File(checkNotNull(javaClass.getResource("/emulators")).toURI())
        val files =
            folder
                .list()
                .orEmpty()
                .filter { it.endsWith(".json") }
                .map { it.removeSuffix(".json") }
        assertEquals(all.map { it.id }.toSet() + "catalog", files.toSet())
        val families = File(folder, "families").list().orEmpty().map { it.removeSuffix(".json") }
        val used = files.mapNotNull { Regex("\"family\": \"(.+)\"").find(File(folder, "$it.json").readText()) }
        assertEquals(families.toSet(), used.map { it.groupValues[1] }.toSet())
    }

    private fun merged(
        own: String,
        family: String,
    ) = withFamily(Json.parseToJsonElement(own).jsonObject) { name ->
        check(name == "a") { "no family $name" }
        Json.parseToJsonElement(family).jsonObject
    }

    @Test
    fun aFieldReplacesThatOfTheFamily() {
        val own = """{"family":"a","id":"x","saveFolders":{"moves":[1]}}"""
        assertEquals(
            Json.parseToJsonElement("""{"layout":"l","saveFolders":{"moves":[1]},"id":"x","sources":[]}"""),
            merged(own, """{"layout":"l","saveFolders":{"perGame":2}}"""),
        )
        assertEquals(Json.parseToJsonElement("""{"id":"x"}"""), merged("""{"id":"x"}""", "{}"))
    }

    @Test
    fun sourcesAreAddedTogether() {
        val both = merged("""{"family":"a","sources":["own"]}""", """{"sources":["shared"]}""")
        assertEquals(Json.parseToJsonElement("""{"sources":["shared","own"]}"""), both)
    }

    @Test
    fun aFamilyIsThereAndHasNoFamilyItself() {
        assertFailsWith<IllegalArgumentException> { merged("""{"family":"a"}""", """{"family":"b"}""") }
        assertFailsWith<IllegalArgumentException> { DefinitionLoader.loadAll(listOf("""{"family":"none"}""")) }
    }

    @Test
    fun everyLayoutIsOneSigilOrSaveHallaReads() {
        all.forEach { assertTrue(it.packed != null || it.layout in SIGIL_LAYOUTS, "${it.id} has layout ${it.layout}") }
        // A layout sigil has must not be packed in another way.
        // X1 BOX can have its drive as an image, for sigil, or as folders.
        assertEquals(setOf("x1box"), DefinitionLoader.packed.keys intersect SIGIL_LAYOUTS)
    }

    @Test
    fun packagesAreUnique() {
        val packages = all.flatMap { it.packages - it.labels.keys }
        assertEquals(packages.size, packages.toSet().size)
    }

    @Test
    fun aPackageOfAnotherAppIsToldByItsLabel() {
        val game = "com.miHoYo.Yuanshen"

        fun named(label: String?) = all.installed { pkg -> label.takeIf { pkg == game } }.forPackage(game)?.name
        assertEquals("Eden", named("Eden Optimized"))
        assertEquals("Lemon", named("Lemon Optimized"))
        assertNull(named("Genshin Impact"))
        assertNull(named(null))
        val others = all.installed { null }
        assertEquals("Eden", others.forPackage("dev.eden.eden_emulator")?.name)
    }

    @Test
    fun aSharedPackageNeedsADifferentLabelInEachDefinition() {
        fun definition(
            id: String,
            labels: String,
        ) = """{"id":"$id","name":"X","packages":["com.x"],"layout":"x","platforms":["n64"],$labels""" +
            """"extensions":{"n64":["z64"]},"saveRoot":["/x"]}"""

        fun label(name: String) = """"labels":{"com.x":"$name"},"""
        assertEquals(
            all.size + 2,
            DefinitionLoader.loadAll(listOf(definition("a", label("A")), definition("b", label("B")))).size,
        )
        listOf(label("A"), "").forEach { second ->
            assertFailsWith<IllegalArgumentException> {
                DefinitionLoader.loadAll(listOf(definition("a", label("A")), definition("b", second)))
            }
        }
        assertFailsWith<IllegalArgumentException> {
            DefinitionLoader.loadAll(listOf(definition("a", """"labels":{"com.y":"Y"},""")))
        }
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

    private val fake =
        """{"id":"fake","name":"Fake","packages":["com.example.fake"],"layout":"dolphin_standalone",""" +
            """"platforms":["gamecube"],"extensions":{"gamecube":["iso"]},"saveRoot":["{android_data}/files"],""" +
            """"sources":["test"]}"""

    @Test
    fun extraDefinitionsAreAdded() {
        assertEquals("fake", DefinitionLoader.loadAll(listOf(fake)).forPackage("com.example.fake")?.id)
    }

    @Test
    fun sourceMissingItsKeyFailsAtLoad() {
        // Without the check, it would fail at the first sync instead, as no save root found.
        val noKey =
            """{"id":"x","name":"X","packages":[],"layout":"eden","platforms":[],"extensions":{},""" +
                """"saveRoot":[],""" +
                """"saveRootFrom":[{"setting":{"file":"{app_data}/p.xml","format":"prefs"}}],"sources":[]}"""
        assertFails { DefinitionLoader.loadAll(listOf(noKey)) }
    }

    @Test
    fun gameFolderListMissingItsElementFailsAtLoad() {
        val noElement =
            """{"id":"x","name":"X","packages":[],"layout":"eden","platforms":[],"extensions":{},""" +
                """"saveRoot":[],"gameFolders":[{"file":"{app_data}/f.xml","format":"xml"}],"sources":[]}"""
        assertFails { DefinitionLoader.loadAll(listOf(noElement)) }
    }

    @Test
    fun pathsUseOnlyKnownPlaceholders() {
        // A typo such as {app-data} would stay in the path, and the emulator would seem to have no saves.
        val known =
            setOf("shared", "android_data", "app_data", "package", "root", "above_root", "sd", "serial", "name") +
                setOf("profile", "settings", "game", "volume") +
                GamePart.entries.map { it.name.lowercase() }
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
    fun perCoreAndFileSavesTogetherFailAtLoad() {
        // Either alone settles how saves are found. With both, one would win without a word.
        val melon = all.first { it.fileSaves != null }
        assertFails { melon.copy(perCore = true) }
        assertEquals(SaveModel.FileNamed(checkNotNull(melon.fileSaves)), melon.saveModel)
        assertEquals(SaveModel.PerCore, all.first { it.perCore }.saveModel)
        assertEquals(SaveModel.Plain, all.first { it.id == "dolphin" }.saveModel)
    }

    @Test
    fun factsThatContradictEachOtherFailAtLoad() {
        val all = DefinitionLoader.loadAll()
        val ps2 = all.first { it.cardSlots.isNotEmpty() }
        val melon = all.first { it.id == "melonds" }
        val saves = checkNotNull(melon.fileSaves)
        val content =
            all
                .first { it.id == "xendroid" }
                .saveFolders
                ?.places
                .orEmpty()
        val second = content.first { it.depth != null }
        val relative = content.first { it.depth == null }
        val badState = """{"folder":"/states","pattern":"(?<id>.+)(?<slot>.)","id":"${IdForm.CONTENT_STEM.name}"}"""
        listOf<() -> Any>(
            { melon.copy(names = mapOf("com.other" to "Other")) },
            { melon.copy(stateMakers = mapOf("com.other" to "other")) },
            { ps2.copy(cardSlots = ps2.cardSlots + "no option") },
            { second.copy(onlyIfThere = true) },
            { second.copy(relativeTo = "") },
            { FileSaves(appFolder = "a", placeKey = "key") },
            { FileSaves(appFolder = "a", file = "f", places = mapOf("x" to SavePlace.APP)) },
            // A path that leaves the save root would be read as one below it.
            { relative.copy(at = "/content") },
            { relative.copy(relativeTo = "/content") },
            { melon.copy(installedGames = listOf("/games")) },
            { melon.copy(ownGames = listOf("../games")) },
            { saves.copy(appStates = "/states") },
            { GameMove("/card", "Card", "Path", "memcards") },
            { DefinitionLoader.loadAll(listOf(fake.replace("\"sources\"", "\"states\":[$badState],\"sources\""))) },
            { SavePart("wii", "x", "{root}", folders = mapOf("/saves" to "{root}")) },
        ).forEachIndexed { at, made -> assertFailsWith<IllegalArgumentException>("$at") { made() } }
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
            { Setting("f", SettingFormat.INI, "k", onlyIf = condition) },
            { Setting("f", SettingFormat.YAML, "k", section = "s") },
            { Setting("f", SettingFormat.PREFS_LIST, "k", section = "s") },
            { Setting("f", SettingFormat.PREFS, "k", keyPattern = "k") },
            { Setting("f", SettingFormat.INI, keyPattern = "k", element = "e") },
            { StateRule("states", "^(?<id>.*)$", IdForm.TITLE_ID) },
            { StateRule("states", "^(?<id>.*)(?<slot>$", IdForm.TITLE_ID) },
        ).forEach { definition -> assertFailsWith<IllegalArgumentException> { definition() } }
    }

    @Test
    fun aTomlGameFolderIsReadInItsTable() {
        val source = Setting("f", SettingFormat.TOML, key = "games", section = "Storage")
        assertEquals(listOf("/right"), source.folders("games = '/wrong'\n[Storage]\ngames = '/right'\n"))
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
        // Two names of one folder.
        val linked = mapOf(ppsspp to "/sdcard/PSP", gold to "/storage/emulated/0/PSP")
        assertEquals(setOf(ppsspp, gold), all.sharingFolder(ppsspp, watched, linked))
        // Not known until both have synced once.
        assertEquals(setOf(ppsspp, gold), all.sharingFolder(ppsspp, watched, roots - gold))
        assertEquals(setOf(ppsspp, gold), all.sharingFolder(ppsspp, watched, emptyMap()))
        assertEquals(setOf("com.example.unknown"), all.sharingFolder("com.example.unknown", watched, emptyMap()))
    }

    @Test
    fun oneLayoutIsPackedInOneWay() {
        val hakux = DefinitionLoader.loadAll().first { it.layout == "hakux" }
        val other = hakux.copy(packed = PackedSaves(listOf("UDATA/{save_id}/")))
        assertEquals(setOf("hakux"), DefinitionLoader.packedOf(listOf(hakux, hakux)).keys)
        assertFailsWith<IllegalArgumentException> { DefinitionLoader.packedOf(listOf(hakux, other)) }
    }
}
