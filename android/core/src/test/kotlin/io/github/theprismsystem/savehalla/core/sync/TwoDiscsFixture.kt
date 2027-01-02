package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.withSigilState
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import java.time.Instant
import kotlin.test.BeforeTest

/**
 * Two discs with one ID, each a game of its own in RomM, and one GCI for both. Sigil's stand-in keeps the hash that it
 * last synced for the ID, and a save's hash is its text.
 */
abstract class TwoDiscsFixture : EmulatorSyncFixture() {
    protected val save get() = File(root, gci)
    protected val first = File(games, "Two Discs (USA) (Disc 1).iso")
    protected val second = File(games, "Two Discs (USA) (Disc 2).iso")
    protected var minute = 0

    /** The game in RomM whose saves don't come down. */
    protected var failing: Int? = null

    protected val romm =
        object : SaveSource by saveSource {
            override suspend fun downloadSave(
                id: Int,
                deviceId: String,
                into: File,
            ) {
                val save = remoteSaves.single { it.id == id }
                if (save.romId == failing) throw RommException.Http(500, null)
                into.writeText(save.contentHash.orEmpty())
            }
        }

    protected val sigil =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                val here = save.takeIf { it.exists() }?.readText()
                val last = request.collect.state?.decodeToString()
                val theirs = unit.readText()
                val isOver = here == null || here == theirs || request.overwriteLocal
                if (!isOver && here != last) return RestoreResult.Conflict
                if (here != theirs) {
                    request.note(save.path)
                    save.apply { parentFile.mkdirs() }.writeText(theirs)
                }
                return RestoreResult.Restored(theirs.encodeToByteArray())
            }
        }

    @BeforeTest
    fun setUpDiscs() {
        disc.delete()
        roms =
            listOf(first, second)
                .mapIndexed { i, file ->
                    file.writeText("disc number $i")
                    identities[file.name] = gshe
                    val sizes = setOf(file.length())
                    CatalogRom(
                        i + 1,
                        "Two Discs",
                        file.name,
                        "ngc",
                        gshe.titleId,
                        listOf("USA"),
                        null,
                        emptySet(),
                        sizes,
                    )
                }.toMutableList()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        whileCollecting = {
            val hash = save.readText()
            val isLast = requests.last().state?.decodeToString() == hash
            val change = if (isLast) SaveChange.UNCHANGED else SaveChange.CHANGED
            answer =
                if (hash == BLANK || hash.startsWith(ODD)) {
                    CollectResult.NoSaves()
                } else {
                    CollectResult.Collected("save.gci", hash, change, hash.encodeToByteArray())
                }
        }
        storedAt = { add(it.romId, it.contentHash).updatedAt }
    }

    /** RomM gets a save of the disc [romId]. */
    protected fun add(
        romId: Int,
        text: String,
    ): RommSave {
        minute++
        val at = "2026-12-01T10:%02d:00".format(minute)
        val made = RommSave(100 + minute, "s.gci", "autosave", at, text, romId, "dolphin_standalone", "dev-2")
        return made.also { remoteSaves += it }
    }

    protected fun run(): SyncResult {
        val puller =
            PullRunner(
                romm,
                sigil,
                records,
                settings::read,
                PullEnvironment(
                    safetyIn(File(dir, "safety")) { now },
                    { now },
                    File(dir, "tmp"),
                    collector = collector,
                ),
            )
        // Not hashed, as discs of their size aren't.
        return sync(hashLimit = 1, twoWay = TwoWay(romm, puller) { running }).also { now += 60_000 }
    }

    protected fun play(text: String) {
        save.apply { parentFile.mkdirs() }.writeText(text)
        minute++
        save.setLastModified(1_800_000_000_000 + minute * 60_000L)
    }

    protected fun inRomm(romId: Int) = remoteSaves.last { it.romId == romId }.contentHash

    protected fun asked() =
        records
            .read()
            .conflicts.keys
            .map { File(it.game.path) }

    protected fun answer(
        disc: File,
        choice: Choice,
    ) = records.update {
        val key = ConflictKey(GameKey(pkg, disc.path))
        checkNotNull(Conflicts.answer(it, it.conflicts.getValue(key), choice))
    }

    /** What an earlier version left: RomM has each save of the first disc, and only the first two of the second. */
    protected fun secondIsBehind() {
        add(1, "hour 1")
        add(2, "hour 1")
        add(1, "hour 2 .")
        add(2, "hour 2 .")
        add(1, "hour 40 .....")
    }

    /** The records that go with it, when the save here is the one of the disc [here]. */
    protected fun recordsOf(here: Int) {
        val pulledAt = Instant.parse("2026-12-02T10:00:00Z").toEpochMilli()
        val newest = listOf(1, 2).associateWith { rom -> remoteSaves.last { it.romId == rom } }
        play(newest.getValue(here).contentHash.orEmpty())
        run()
        val seen =
            records
                .read()
                .games.values
                .first { it.romId == here }
                .snapshot
        records.update { all ->
            val games =
                listOf(first, second).withIndex().associate { (i, disc) ->
                    val theirs = newest.getValue(i + 1)
                    GameKey(pkg, disc.path) to
                        GameRecord(
                            i + 1,
                            seen,
                            theirs.contentHash,
                            uploadedAtMs = RommTime.epochMs(theirs.updatedAt),
                            // The older save is only in place here because it came down last.
                            pulledAtMs = pulledAt.takeIf { here == 2 && i + 1 == here },
                            pkg = pkg,
                            slot = "autosave",
                            syncedSaveAt = theirs.updatedAt,
                            syncedLayout = "dolphin_standalone",
                        )
                }
            all
                .copy(games = games, conflicts = emptyMap())
                .withSigilState(pkg, gshe, "dolphin_standalone", save.readBytes())
        }
        remoteSaves =
            remoteSaves.filter {
                Instant.parse(
                    "${it.updatedAt}Z",
                ) <= Instant.parse("${newest.getValue(1).updatedAt}Z")
            }
        saves.clear()
    }

    protected fun change(
        disc: File,
        to: (GameRecord) -> GameRecord,
    ) = records.update { all ->
        val key = GameKey(pkg, disc.path)
        all.copy(games = all.games + (key to to(all.games.getValue(key))))
    }

    protected companion object {
        /** A save that holds none. */
        const val BLANK = "\u0000\u0000\u0000"

        /** Starts a save that can't be read. */
        const val ODD = "odd"
    }
}
