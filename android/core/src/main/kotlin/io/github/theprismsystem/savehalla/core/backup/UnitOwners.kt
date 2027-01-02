package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.files.withTemp
import io.github.theprismsystem.savehalla.core.library.upTo
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/**
 * [sigil], without the units of a memory card system that hold saves, but none of the game's. Sigil gives those saves
 * to the game since 2.1.0, and only says so once they are written. [cardIds] gives the IDs on a card file.
 */
class OwnSavesRestorer(
    private val sigil: SaveRestorer,
    cardIds: (File) -> List<String>,
) : SaveRestorer {
    private val owners = UnitOwners(cardIds)

    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult {
        val collect = request.collect
        val ids =
            try {
                // On a card file, sigil can't keep a game and a mod with the same ID apart.
                owners.of(collect.game.platform, unit, collect.game.maker.takeIf { collect.options[SLOT] != CARD_FILE })
            } catch (e: IOException) {
                return RestoreResult.Refused(Refusal.Other(UNREADABLE, e.message))
            }
        // Sigil compares the IDs as they are, and so does this.
        val own = collect.discIds + collect.game.titleId
        return if (ids.isEmpty() || ids.any { it in own }) {
            sigil.restore(request, unit)
        } else {
            RestoreResult.Refused(Refusal.of(NO_SAVES))
        }
    }

    private companion object {
        const val NO_SAVES = "NOT_FOUND"

        /** Dolphin's setting for card A, and its value for a card file. Otherwise it is a GCI folder. */
        const val SLOT = "SlotA"
        const val CARD_FILE = "1"
        const val UNREADABLE = "UNSUPPORTED_FORMAT"
    }
}

/** Reads which games the saves in a unit are from. [cardIds] gives the IDs on a card file. */
internal class UnitOwners(
    private val cardIds: (File) -> List<String>,
) {
    /**
     * The IDs of the saves in [unit]. None for a system without IDs on its saves, and for a unit with a damaged card,
     * which sigil refuses itself. With [maker], the ID of a GameCube save of another maker has that one after it.
     */
    fun of(
        platform: String,
        unit: File,
        maker: String? = null,
    ): List<String> {
        val system = PlatformSlugs.canonical(platform)
        if (system !in SYSTEMS) return emptyList()
        return try {
            unmarked(unit) { idsIn(system, it, maker) }.filter { it.isNotEmpty() }
        } catch (_: UnreadableCard) {
            emptyList()
        }
    }

    private fun idsIn(
        system: String,
        unit: File,
        maker: String?,
    ): List<String> {
        val start = unit.inputStream().use { it.upTo(GAME_CODE + MAKER) }
        return when {
            start.take(ZIP.size) == ZIP -> ZipFile(unit).use { idsIn(system, it, unit, maker) }
            system == GAMECUBE -> listOf(gameCode(start, maker))
            else -> cardIds(unit)
        }
    }

    /** A zip has GameCube saves, or cards, or the save folders of a PlayStation 2 card. */
    private fun idsIn(
        system: String,
        zip: ZipFile,
        unit: File,
        maker: String?,
    ): List<String> =
        zip.entries().toList().filter { !it.isDirectory }.flatMap { entry ->
            val open = { zip.getInputStream(entry) }
            when {
                system == GAMECUBE -> listOf(gameCode(open().use { it.upTo(GAME_CODE + MAKER) }, maker))
                '/' in entry.name -> listOf(folderId(entry.name))
                else -> cardIn(open, unit)
            }
        }

    private fun cardIn(
        open: () -> InputStream,
        unit: File,
    ): List<String> =
        unit.absoluteFile.parentFile.withTemp("${unit.name}.card") { card ->
            open().use { from -> card.outputStream().use(from::copyTo) }
            cardIds(card)
        }

    /** A GameCube save starts with the four letters of its game, which sigil gives in hex, and the two of its maker. */
    private fun gameCode(
        start: ByteArray,
        maker: String?,
    ): String {
        val code = start.take(GAME_CODE).joinToString("") { "%02X".format(it) }
        val theirs = start.drop(GAME_CODE).toByteArray().decodeToString()
        return if (maker == null || theirs.equals(maker, ignoreCase = true)) code else "$code$theirs"
    }

    /** The ID in the name of a PlayStation 2 save folder, which can be in a folder for its card. */
    private fun folderId(path: String): String {
        val folders = path.split('/')
        val name = if (folders[0].endsWith(CARD_FOLDER)) folders[1] else folders[0]
        return SAVE_FOLDER
            .matchEntire(name)
            ?.destructured
            ?.let { (maker, number) -> "$maker-$number" }
            .orEmpty()
    }

    /** Gives [read] the [unit] without the note that Argosy adds to a hardcore save. Sigil skips it too. */
    private fun <T> unmarked(
        unit: File,
        read: (File) -> T,
    ): T {
        val size = unit.length() - noteSize(unit)
        if (size == unit.length()) return read(unit)
        return unit.absoluteFile.parentFile.withTemp("${unit.name}.plain") { plain ->
            unit.copyTo(plain, overwrite = true)
            RandomAccessFile(plain, "rw").use { it.setLength(size) }
            read(plain)
        }
    }

    /** The note is JSON, then its length, then [NOTE]. */
    private fun noteSize(unit: File): Long =
        RandomAccessFile(unit, "r").use { file ->
            val end = Int.SIZE_BYTES + NOTE.size
            if (file.length() < end) return 0
            val tail = ByteArray(end)
            file.seek(file.length() - end)
            file.readFully(tail)
            if (!tail.copyOfRange(Int.SIZE_BYTES, end).contentEquals(NOTE)) return 0
            val json = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN).int
            if (json !in 0..minOf(NOTE_MAX, file.length() - end)) return 0
            val text = ByteArray(json)
            file.seek(file.length() - end - json)
            file.readFully(text)
            if (HARDCORE in text.decodeToString()) end.toLong() + json else 0
        }

    private companion object {
        const val GAMECUBE = "gamecube"
        val SYSTEMS = setOf("psx", "ps2", GAMECUBE)
        val ZIP = listOf<Byte>(0x50, 0x4B, 3, 4)
        const val GAME_CODE = 4
        const val MAKER = 2
        const val CARD_FOLDER = ".ps2"
        val SAVE_FOLDER = Regex("B[AEI]([A-Z]{4}).([0-9]{5}).*")
        val NOTE = "ARGOSY".encodeToByteArray() + byteArrayOf(1, 0)
        const val NOTE_MAX = 1024L
        const val HARDCORE = "\"h\":true"
    }
}
