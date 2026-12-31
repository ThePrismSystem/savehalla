package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.TitleIds
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

/**
 * [inner], with the IDs of Switch files it can't tell, and of updates and DLC it takes for games. The ID is in
 * the name of a file's ticket, which isn't encrypted, and in the headers of its content lists (.cnmt.nca),
 * which [keys] open. A file without either stays as [inner] has it.
 */
class SwitchFiles(
    private val inner: GameIdentifier,
    private val keys: GameKeys,
) : GameIdentifier {
    override val version: String get() = "${inner.version}+switch1"

    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? {
        val known = inner.identify(path, platform)
        val system = known?.platform ?: platform
        if (system != null && !PlatformSlugs.same(system, SWITCH)) return known
        val id = RandomAccessFile(File(path), "r").use(::idIn)
        return if (id == null) known else identity(id, known)
    }

    private fun identity(
        id: String,
        known: GameIdentity?,
    ): GameIdentity {
        val game = TitleIds.gameOf(id)
        val same = known?.takeIf { it.titleId.equals(game, ignoreCase = true) }
        return GameIdentity(
            SWITCH,
            same?.titleId ?: game,
            same?.saveId ?: game,
            id,
            known?.features ?: 0,
            TitleIds.isOfAddOn(id),
        )
    }

    /** The ID of the game in [file], else of the update or DLC it is. */
    private fun idIn(file: RandomAccessFile): String? {
        val parts = nspParts(file) ?: xciParts(file) ?: return null
        val lists = parts.filter { it.name.endsWith(CONTENT_LIST) }
        val listed = lists.mapNotNull { idOfList(file, it) }
        val ids =
            listed +
                parts.mapNotNull {
                    TICKET
                        .matchEntire(it.name)
                        ?.groupValues
                        ?.get(1)
                        ?.uppercase()
                }
        val game = ids.filterNot(TitleIds::isOfAddOn).minOrNull()
        // One of several lists that can't be read may be the game's own.
        val mayHoldGame = lists.size > 1 && listed.size < lists.size
        return game ?: ids.firstOrNull().takeIf { !mayHoldGame }
    }

    /** The ID in the header of the content list [part]. Null without the key, or when it isn't one. */
    private fun idOfList(
        file: RandomAccessFile,
        part: Part,
    ): String? {
        val key =
            keys.header
                ?.substringAfterLast(' ')
                ?.chunked(2)
                ?.map { it.toInt(HEX).toByte() }
                ?.toByteArray()
        val encrypted = key?.let { file.readOrNull(part.at + SECTOR, HEADER) } ?: return null
        val header = decrypted(encrypted, key)
        val isList = String(header, 0, NCA.length, Charsets.ISO_8859_1) == NCA && header[TYPE_AT].toInt() == META
        return if (isList) "%016X".format(header.little().getLong(ID_AT)) else null
    }

    /** The start of an NCA's second sector of 512 bytes. It's AES-XTS, with the sector's number as a big-endian tweak. */
    private fun decrypted(
        encrypted: ByteArray,
        key: ByteArray,
    ): ByteArray {
        val data = aes(key.copyOfRange(0, BLOCK), Cipher.DECRYPT_MODE)
        var tweak =
            aes(key.copyOfRange(BLOCK, key.size), Cipher.ENCRYPT_MODE)
                .doFinal(ByteArray(BLOCK).also { it[BLOCK - 1] = 1 })
        return encrypted
            .toList()
            .chunked(BLOCK)
            .flatMap { block ->
                val plain = data.doFinal(ByteArray(BLOCK) { block[it] xor tweak[it] })
                List(BLOCK) { plain[it] xor tweak[it] }.also { tweak = doubled(tweak) }
            }.toByteArray()
    }

    private fun aes(
        key: ByteArray,
        mode: Int,
    ): Cipher = Cipher.getInstance("AES/ECB/NoPadding").apply { init(mode, SecretKeySpec(key, "AES")) }

    /** The tweak of the next block. */
    private fun doubled(tweak: ByteArray): ByteArray {
        val top = tweak.last() < 0
        return ByteArray(BLOCK) { i ->
            val carry = if (i > 0 && tweak[i - 1] < 0) 1 else 0
            ((tweak[i].toInt() shl 1) or carry).toByte()
        }.also { if (top) it[0] = it[0] xor REDUCE }
    }

    /** A file [name] in an NSP or XCI, [at] its offset. */
    private class Part(
        val name: String,
        val at: Long,
    )

    private fun nspParts(file: RandomAccessFile): List<Part>? = partsAt(file, 0, "PFS0", NSP_ENTRY)

    /** The content of a cartridge, which is in its secure partition. Some files have the cartridge's keys first. */
    private fun xciParts(file: RandomAccessFile): List<Part>? =
        listOf(0L, KEY_AREA).firstNotNullOfOrNull { start ->
            file
                .readOrNull(start + CARTRIDGE_AT, CARTRIDGE)
                ?.takeIf { String(it, 0, Int.SIZE_BYTES, Charsets.ISO_8859_1) == "HEAD" }
                ?.little()
                ?.getLong(PARTITIONS_AT)
                ?.let { partsAt(file, start + it, PARTITION, XCI_ENTRY) }
                ?.firstOrNull { it.name == "secure" }
                ?.let { partsAt(file, it.at, PARTITION, XCI_ENTRY) }
        }

    /** What the list at [start] names. Null when there's no list with this [magic], or it can't be true. */
    private fun partsAt(
        file: RandomAccessFile,
        start: Long,
        magic: String,
        entrySize: Int,
    ): List<Part>? {
        val head = if (start < 0) null else file.readOrNull(start, LIST_HEAD)
        if (head == null || String(head, 0, Int.SIZE_BYTES, Charsets.ISO_8859_1) != magic) return null
        val count = head.little().getInt(COUNT_AT)
        val namesSize = head.little().getInt(NAMES_SIZE_AT)
        if (count !in 1..MAX_PARTS || namesSize !in 1..MAX_NAMES) return null
        val names = file.readOrNull(start + LIST_HEAD + count * entrySize, namesSize) ?: return null
        val entries = file.readOrNull(start + LIST_HEAD, count * entrySize)?.little() ?: return null
        val data = start + LIST_HEAD + count * entrySize + namesSize
        return (0 until count).mapNotNull { i ->
            val nameAt = entries.getInt(i * entrySize + NAME_AT)
            val at = data + entries.getLong(i * entrySize)
            if (nameAt !in names.indices || at < data) {
                null
            } else {
                Part(String(names, nameAt, namesSize - nameAt, Charsets.UTF_8).substringBefore('\u0000'), at)
            }
        }
    }

    private companion object {
        const val SWITCH = "switch"
        const val CONTENT_LIST = ".cnmt.nca"
        const val NCA = "NCA"
        const val PARTITION = "HFS0"

        /** A ticket is named after the ID of what it's for, then the number of its key. */
        val TICKET = Regex("([0-9a-f]{16})[0-9a-f]{16}\\.tik", RegexOption.IGNORE_CASE)

        const val HEX = 16
        const val BLOCK = 16
        const val REDUCE = 0x87.toByte()

        // An NCA's header, from its second sector on.
        const val SECTOR = 0x200
        const val HEADER = 0x20
        const val TYPE_AT = 5
        const val META = 1
        const val ID_AT = 0x10

        const val CARTRIDGE_AT = 0x100
        const val CARTRIDGE = 0x38
        const val PARTITIONS_AT = 0x30
        const val KEY_AREA = 0x1000L

        // The list of files both have.
        const val LIST_HEAD = 16
        const val COUNT_AT = 4
        const val NAMES_SIZE_AT = 8
        const val NSP_ENTRY = 24
        const val XCI_ENTRY = 64
        const val NAME_AT = 16
        const val MAX_PARTS = 4096
        const val MAX_NAMES = 1 shl 20
    }
}

private fun ByteArray.little(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
