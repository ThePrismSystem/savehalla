package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** The folder for all games in the apps made from nxnative. Alpine and Banana Native name its setting differently. */
class NativeSwitchFoldersTest : ShippedSyncFixture() {
    private val apps =
        listOf(
            "dev.nxnative.android.thormesh" to "folder_save_root",
            "dev.bananative.android" to "folder_saves_root",
            "dev.bananative.app" to "folder_saves_root",
        )

    init {
        game("Kirby.nsp", GameIdentity("switch", KIRBY, KIRBY, KIRBY, 0))
    }

    private fun eachApp(test: (pkg: String, key: String) -> Unit) =
        apps.forEach { (pkg, key) ->
            device.deleteRecursively()
            stores.records.update { SyncRecords() }
            stores.times.update { RefreshTimes() }
            put("${data(pkg)}/saves/$KIRBY/old")
            test(pkg, key)
        }

    @Test
    fun theFolderForAllGamesIsInUse() =
        eachApp { pkg, key ->
            prefs(pkg, text(key, ALL), "launcher")
            put("$ALL/$KIRBY/file0")
            put("$ALL/${KIRBY}_device/file1")
            val request = collected(pkg)
            assertEquals(mapOf("saves" to ALL), request.redirects, pkg)
            assertContains(request.listing, "saves/$KIRBY/file0")
            assertContains(request.listing, "saves/${KIRBY}_device/file1")
            assertFalse("saves/$KIRBY/old" in request.listing, pkg)
        }

    /** Only Peanuts Native goes back to the save in the app's folder. */
    @Test
    fun anOldSaveInTheAppIsNotInUse() =
        eachApp { pkg, key ->
            prefs(pkg, text(key, ALL), "launcher")
            put("$ALL/readme")
            run(pkg)
            assertEquals(emptyList(), requests, pkg)
        }

    @Test
    fun aGamesOwnFolderComesFirst() =
        eachApp { pkg, key ->
            prefs(pkg, text(key, ALL) + text("folder_save_$KIRBY", "$SHARED/Kirby"), "launcher")
            put("$ALL/$KIRBY/file0")
            put("$SHARED/Kirby/file2")
            val listing = collected(pkg).listing
            assertContains(listing, "saves/$KIRBY/file2")
            assertFalse("saves/$KIRBY/file0" in listing, pkg)
        }

    @Test
    fun aFolderThatIsGoneStopsTheSync() =
        eachApp { pkg, key ->
            prefs(pkg, text(key, ALL), "launcher")
            val error = assertFailsWith<IOException> { run(pkg) }
            assertContains(error.message.orEmpty(), "Choose the folder again")
            assertEquals(emptyList(), requests, pkg)
        }

    /** SaveHalla 0.1.0-beta.1 synced the save in the app's folder, as it didn't read the setting. */
    private fun upgraded(
        pkg: String,
        key: String,
        mode: SyncMode,
    ) {
        settings.update { it.copy(watched = setOf(pkg), mode = mode) }
        answer = null
        sync(definitions, forPackage = pkg, twoWay = twoWay())
        val record =
            records
                .read()
                .games.values
                .single()
        assertEquals(setOf(data(pkg)), record.saveFolders)
        saves.clear()
        prefs(pkg, text(key, ALL), "launcher")
        put("$ALL/$KIRBY/file0", "other")
        File(at("$ALL/$KIRBY/file0")).setLastModified(1_000)
        answer = CollectResult.Collected("save.zip", "another", SaveChange.CHANGED, byteArrayOf(2))
        sync(definitions, forPackage = pkg, twoWay = twoWay())
    }

    @Test
    fun anotherSaveInTheChosenFolderIsAQuestionAfterTheUpdate() =
        eachApp { pkg, key ->
            remoteSaves = listOf(RommSave(5, "s", "autosave", "2026-12-23T10:00:00", "content", 20, "peanuts", "dev-1"))
            upgraded(pkg, key, SyncMode.TWO_WAY)
            assertEquals(
                listOf(pkg),
                records
                    .read()
                    .conflicts.values
                    .map { it.pkg },
            )
            assertEquals(emptyList(), saves)
            assertEquals(emptyList(), restored)
        }

    @Test
    fun anOlderSaveInTheChosenFolderStaysHereInBackUpOnly() =
        eachApp { pkg, key ->
            upgraded(pkg, key, SyncMode.BACKUP_ONLY)
            assertEquals(emptyList(), saves)
            // The player saves there, so it goes up.
            File(at("$ALL/$KIRBY/file0")).setLastModified(System.currentTimeMillis() + DAY)
            sync(definitions, forPackage = pkg, twoWay = twoWay())
            assertEquals(listOf("another"), saves.map { it.contentHash })
        }

    private companion object {
        const val KIRBY = "01004D300C5AE000"
        const val ALL = "$SHARED/Saves"
    }
}
