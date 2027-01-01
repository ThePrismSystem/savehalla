package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlin.test.Test
import kotlin.test.assertEquals

/** Apps that play only the games they have set up, each in a folder of its own. */
class GameHomesTest : ShippedSyncFixture() {
    private val zeros = "0".repeat(32)
    private val console = "sdmc/Nintendo 3DS/$zeros/$zeros"
    private val save = "$console/title/00040000/00033500/data/00000001"
    private val extra = "$console/extdata/00000000/00000335"

    private fun zelda() = game("a.3ds", GameIdentity("3ds", ID, "00040000/00033500", ID, 0))

    private fun listed(pkg: String) = collected(pkg).listing.filterNot { it.endsWith("/") }.toSet()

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
}
