package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.foldersOf
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Apps that play only the games they have set up, each in a folder of its own. */
class GameHomesTest : ShippedSyncFixture() {
    private val zeros = "0".repeat(32)
    private val console = "sdmc/Nintendo 3DS/$zeros/$zeros"
    private val save = "$console/title/00040000/00033500/data/00000001"
    private val extra = "$console/extdata/00000000/00000335"

    private fun zelda() = game("a.3ds", GameIdentity("3ds", ID, "00040000/00033500", ID, 0))

    private fun listed(pkg: String) = filesIn(collected(pkg).listing)

    private fun filesIn(listing: List<String>) = listing.filter { it.startsWith("sdmc/") && !it.endsWith("/") }.toSet()

    /** The real path of [at], below the save root, in the last run. */
    private fun real(at: String) = requests.single().redirects[at]

    @Test
    fun pocketNativeHasSavesInTheFolderWithTheGamesBuild() {
        zelda()
        val own = data(POCKET)
        val shared = "$SHARED/PocketNative"
        put("$own/saves/$ID/user/savedata/$ID/main")
        put("$own/games/$ID/title.so")
        put("$shared/saves/$ID/user/savedata/$ID/main")
        put("$shared/roms/$ID.3ds")
        assertEquals(setOf("$save/main"), listed(POCKET))
        assertEquals("$own/saves/$ID/user/savedata/$ID", real(save))
        File(at("$own/games")).deleteRecursively()
        put("$shared/games/$ID/title.so")
        put("$shared/saves/$ID/user/savedata/$ID.format")
        put("$shared/saves/$ID/user/extdata/0000000000000335/x")
        put("$shared/saves/$ID/user/extdata/0000000000000335.format")
        stores.records.update { SyncRecords() }
        assertEquals(
            setOf("$save/main", "$save.metadata", "$extra/user/x", "$extra/metadata"),
            listed(POCKET),
        )
        assertEquals("$shared/saves/$ID/user/savedata/$ID", real(save))
    }

    @Test
    fun aGameTakenOutOfTheAppIsLeftAloneWithoutANote() {
        zelda()
        val build = "${data(POCKET)}/games/$ID/title.so"
        put(build)
        put("${data(POCKET)}/games/download-play/icon.png")
        put("${data(POCKET)}/games/build.log")
        put("${data(POCKET)}/saves/$ID/user/savedata/$ID/main")
        collected(POCKET)
        File(at(build)).parentFile.deleteRecursively()
        assertEquals(null, assertIs<SyncResult.Ran>(run(POCKET)).fallback)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aGameWithoutAnIdIsLeftAlone() {
        zelda()
        put("${data(POCKET)}/games/$ID/title.so")
        put("${data(POCKET)}/saves/$ID/user/savedata/$ID/main")
        collected(POCKET)
        identities.clear()
        library.update { LibraryIndex(it.games.map { game -> game.copy(identity = null) }) }
        run(POCKET)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun pocketNativeCanBeOnTheSdCard() {
        zelda()
        sdCards = listOf(CARD)
        put("${data(POCKET)}/config/icon.png")
        put("$CARD/PocketNative/games/$ID/title.so")
        put("$CARD/PocketNative/saves/$ID/user/savedata/$ID/main")
        assertEquals(setOf("$save/main"), listed(POCKET))
        assertEquals("$CARD/PocketNative/saves/$ID/user/savedata/$ID", real(save))
    }

    @Test
    fun aGameTheAppHasNotSetUpIsLeftAlone() {
        zelda()
        put("${data(POCKET)}/saves/$ID/user/savedata/$ID/main")
        put("${data(POCKET)}/games/download-play/0004000100033500/title.so")
        run(POCKET)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun ctrnativeNamesFoldersAsThePlayerDid() {
        zelda()
        val user = "${data(CTR)}/Zelda/user"
        put("${data(CTR)}/Zelda/rom.3ds")
        // A copy that the app doesn't list has no game file.
        put("${data(CTR)}/Backup/user/savedata/$ID/main", "old")
        put("$user/savedata/$ID/main")
        put("$user/savedata/$ID.format")
        put("$user/savedata/$ID.secure")
        put("$user/savedata/$ID.work/main")
        put("$user/extdata/game/0000000000000335/x")
        assertEquals(setOf("$save/main", "$save.metadata", "$save.secure", "$extra/user/x"), listed(CTR))
    }

    @Test
    fun ctrnativeHasItsFirstGameInTheAppsFolder() {
        zelda()
        put("${data(CTR)}/user/savedata/$ID/main")
        run(CTR)
        assertEquals(emptyList(), requests)
        put("${data(CTR)}/rom.3ds")
        assertEquals(setOf("$save/main"), listed(CTR))
        assertEquals("${data(CTR)}/user/savedata/$ID", real(save))
    }

    @Test
    fun wiidsHasANandForEachGame() {
        val kart = "/data/data/$WIIDS/files/WiiCompiled"
        game("kart.iso", wii("RMCP", "00010004"), id = 20)
        game("mario.iso", wii("SMNE", "00010000"), id = 21)
        game("zelda.iso", wii("SOUE", "00010000"), id = 22)
        put("$kart/NAND/title/00010004/524d4350/data/rksys.dat")
        put("${data(WIIDS)}/nsmbw/NAND/title/00010000/534d4e45/data/wiimj2d.sav")
        // Another game's save in the same NAND is none that the app plays from there.
        put("$kart/NAND/title/00010000/534f5545/data/zeldaTp.dat")
        run(WIIDS)
        assertEquals(
            mapOf(
                "524D4350" to "$kart/NAND/title/00010004/524d4350/data",
                "534D4E45" to "${data(WIIDS)}/nsmbw/NAND/title/00010000/534d4e45/data",
            ),
            requests.associate { it.game.titleId to it.redirects["Wii/title/${it.game.saveId}/data"] },
        )
    }

    @Test
    fun wiidsFollowsANandThePlayerMoved() {
        val kart = "/data/data/$WIIDS/files/WiiCompiled"
        game("kart.iso", wii("RMCP", "00010004"))
        put("$kart/NAND/title/00010004/524d4350/data/rksys.dat")
        put("$kart/Config.toml", "[paths]\nnand_root = \"$SHARED/Wii\"\n")
        run(WIIDS)
        assertEquals(emptyList(), requests)
        put("$SHARED/Wii/title/00010004/524d4350/data/rksys.dat")
        run(WIIDS)
        assertEquals("$SHARED/Wii/title/00010004/524d4350/data", real("Wii/title/00010004/524d4350/data"))
        assertTrue(
            stores.records
                .read()
                .foldersOf(WIIDS)
                .any { it.startsWith("$SHARED/Wii") },
        )
    }

    @Test
    fun wiidsGamesWithSeveralSaveFoldersAreLeftAlone() {
        val base = "${data(WIIDS)}/nsmbw"
        put("/data/data/$WIIDS/files/keep")
        game("mario.iso", wii("SMNE", "00010000"))
        put("$base/NAND/title/00010000/534d4e45/data/wiimj2d.sav")
        put("$base/Saves/0123456789abcdef/NAND/title/00010000/534d4e45/data/wiimj2d.sav")
        val result = assertIs<SyncResult.Ran>(run(WIIDS))
        assertEquals(emptyList(), requests)
        assertContains(result.fallback.orEmpty(), "WiiDS has more than one save folder for the game in $base/NAND")
    }

    @Test
    fun aNandOnACardThatIsOutStopsTheSync() {
        val kart = "/data/data/$WIIDS/files/WiiCompiled"
        game("kart.iso", wii("RMCP", "00010004"))
        put("$kart/NAND/title/00010004/524d4350/data/rksys.dat")
        put("$kart/Config.toml", "[paths]\nnand_root = \"$CARD/Wii\"\n")
        assertContains(assertFailsWith<IOException> { run(WIIDS) }.message.orEmpty(), "Put back the SD card")
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aNandFolderCanBeBelowTheSettingsFile() {
        val kart = "/data/data/$WIIDS/files/WiiCompiled"
        game("kart.iso", wii("RMCP", "00010004"))
        put("$kart/Config.toml", "[paths]\nnand_root = \"Mine\"\n")
        put("$kart/Mine/title/00010004/524d4350/data/rksys.dat")
        run(WIIDS)
        assertEquals("$kart/Mine/title/00010004/524d4350/data", real("Wii/title/00010004/524d4350/data"))
    }

    @Test
    fun aGameInTwoFoldersOfAnAppWithAKnownOrderIsNamed() {
        zelda()
        listOf("A", "B").forEach {
            put("${data(CTR)}/$it/rom.3ds")
            put("${data(CTR)}/$it/user/savedata/$ID/main")
        }
        val result = assertIs<SyncResult.Ran>(run(CTR))
        assertEquals("${data(CTR)}/A/user/savedata/$ID", real(save))
        assertContains(result.fallback.orEmpty(), "Only the save in ${data(CTR)}/A/user syncs.")
    }

    @Test
    fun aGameOnACardThatIsOutIsNamedAndWaitsToBePutBack() {
        zelda()
        sdCards = listOf(CARD)
        put("${data(POCKET)}/config/icon.png")
        put("$CARD/PocketNative/games/$ID/title.so")
        put("$CARD/PocketNative/saves/$ID/user/savedata/$ID/main")
        collected(POCKET)
        sdCards = emptyList()
        File(at(CARD)).deleteRecursively()
        val key =
            stores.records
                .read()
                .games.keys
                .single()
        val result = assertIs<SyncResult.Ran>(run(POCKET))
        assertContains(
            result.fallback.orEmpty(),
            "Pocket Native had saves in $CARD/PocketNative/saves/$ID/user/savedata",
        )
        stores.records.update { it.copy(pendingPutBacks = mapOf(key to "/safety/copy")) }
        assertFailsWith<IOException> { run(POCKET) }
        assertEquals(
            setOf(key),
            stores.records
                .read()
                .pendingPutBacks.keys,
        )
    }

    private fun wii(
        code: String,
        type: String,
    ): GameIdentity {
        val hex = code.toByteArray().joinToString("") { "%02x".format(it) }
        return GameIdentity("wii", hex.uppercase(), "$type/$hex", code, 0)
    }

    private companion object {
        const val ID = "0004000000033500"
        const val CARD = "/storage/1234-5678"
        const val POCKET = "io.github.pocketnative"
        const val CTR = "fr.portnatif.ctrnative"
        const val WIIDS = "io.github.maddex712.wiids"
    }

    @Test
    fun aSaveThatPocketNativeHasNotMovedYetIsLeftAlone() {
        zelda()
        put("${data(POCKET)}/made")
        put("$SHARED/PocketNative/games/$ID/title.so")
        put("$SHARED/PocketNative/games/$ID/data/user/savedata/$ID/main")
        val note = assertIs<SyncResult.Ran>(run(POCKET)).fallback.orEmpty()
        assertEquals(emptyList(), requests)
        assertContains(note, "Update Pocket Native and open it one time")
        // The app has moved it, and left a file that it couldn't.
        put("$SHARED/PocketNative/saves/$ID/user/savedata/$ID/main")
        assertEquals(ID, collected(POCKET).game.titleId)
    }

    @Test
    fun aGameThatPocketNativeHasOnTwoVolumesIsLeftAlone() {
        zelda()
        listOf(data(POCKET), "$SHARED/PocketNative").forEach {
            put("$it/games/$ID/title.so")
            put("$it/saves/$ID/user/savedata/$ID/main")
        }
        val note = assertIs<SyncResult.Ran>(run(POCKET)).fallback.orEmpty()
        assertEquals(emptyList(), requests)
        assertContains(note, "can't tell which one it uses")
        assertContains(note, "$SHARED/PocketNative/saves/$ID/user")
    }

    /** The app renames its new save into place, and finishes that at its next start when it was cut off. */
    @Test
    fun aSaveThatCtrnativeIsStillPuttingInPlaceIsLeftAlone() {
        zelda()
        val saves = "${data(CTR)}/Zelda/user/savedata"
        put("${data(CTR)}/Zelda/rom.3ds")
        put("$saves/$ID.new/main")
        put("$saves/$ID.old/main")
        settings.update { it.copy(watched = setOf(CTR), mode = SyncMode.TWO_WAY) }
        remoteSaves = listOf(RommSave(5, "s", "autosave", "2026-12-23T10:00:00", "theirs", 20, "azahar", "dev-2"))
        sync(definitions, forPackage = CTR, twoWay = twoWay())
        assertEquals(emptyList(), requests)
        assertEquals(emptyList(), restored)
    }
}
