package io.github.theprismsystem.savehalla.sigil

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Saves and cards in the consoles' own formats, one small save each, their data filled with one byte. */
object SyntheticSaves {
    private const val PS1_FRAME = 128
    private const val PS1_BLOCK = 8192
    private const val PS1_SLOTS = 15
    private const val VMU_BLOCK = 512
    private const val VMU_ENTRY = 32
    private const val VMU_BLOCKS = 256
    private const val VMU_ROOT = 255
    private const val VMU_MAP = 254
    private const val VMU_DIRECTORY = 253
    private const val VMU_DIRECTORY_SIZE = 13
    private const val VMU_USER_BLOCKS = 200
    private const val VMU_FREE = 0xFFFC
    private const val VMU_END = 0xFFFA
    private const val SATURN_INTERNAL = 32 * 1024
    private const val SATURN_BLOCK = 64
    private const val SATURN_DATA = 28
    private const val EDEN_HEADER = 0x10
    private const val EDEN_USER = 0xC8
    private const val EDEN_USERS = 8

    /** A PlayStation card with a one-block save for each name, such as `BASLUS-00594GAME`. */
    fun ps1Card(saves: Map<String, Byte>): ByteArray {
        val card = ByteBuffer.allocate((PS1_SLOTS + 1) * PS1_BLOCK).order(ByteOrder.LITTLE_ENDIAN)
        card.put(0, 'M'.code.toByte()).put(1, 'C'.code.toByte())
        for (slot in 1..PS1_SLOTS) card.put(slot * PS1_FRAME, 0xA0.toByte()).putShort(slot * PS1_FRAME + 8, -1)
        saves.entries.forEachIndexed { index, (name, fill) ->
            val frame = (index + 1) * PS1_FRAME
            card.put(frame, 0x51).putInt(frame + 4, PS1_BLOCK)
            name.toByteArray().forEachIndexed { i, byte -> card.put(frame + 10 + i, byte) }
            for (i in 0 until PS1_BLOCK) card.put((index + 1) * PS1_BLOCK + i, fill)
        }
        // Each frame ends in the xor of its other bytes.
        for (frame in 0..PS1_SLOTS) {
            val start = frame * PS1_FRAME
            val sum = (0 until PS1_FRAME - 1).fold(0) { xor, i -> xor xor card.get(start + i).toInt() }
            card.put(start + PS1_FRAME - 1, sum.toByte())
        }
        return card.array()
    }

    /** A Dreamcast memory unit with a one-block save for each name. */
    fun vmu(saves: Map<String, Byte>): ByteArray {
        val unit = ByteBuffer.allocate(VMU_BLOCKS * VMU_BLOCK).order(ByteOrder.LITTLE_ENDIAN)
        val root = VMU_ROOT * VMU_BLOCK
        for (i in 0 until 16) unit.put(root + i, 0x55)
        unit.putShort(root + 0x40, VMU_ROOT.toShort()).putShort(root + 0x44, VMU_ROOT.toShort())
        unit.putShort(root + 0x46, VMU_MAP.toShort()).putShort(root + 0x48, 1)
        unit.putShort(root + 0x4A, VMU_DIRECTORY.toShort()).putShort(root + 0x4C, VMU_DIRECTORY_SIZE.toShort())
        unit.putShort(root + 0x50, VMU_USER_BLOCKS.toShort())

        fun link(
            block: Int,
            next: Int,
        ) = unit.putShort(VMU_MAP * VMU_BLOCK + block * 2, next.toShort())
        for (block in 0 until VMU_BLOCKS) link(block, VMU_FREE)
        val lastOfDirectory = VMU_DIRECTORY - VMU_DIRECTORY_SIZE + 1
        for (block in lastOfDirectory..VMU_DIRECTORY) link(block, if (block == lastOfDirectory) VMU_END else block - 1)
        link(VMU_MAP, VMU_END)
        link(VMU_ROOT, VMU_END)
        saves.entries.forEachIndexed { index, (name, fill) ->
            val block = VMU_USER_BLOCKS - 1 - index
            val entry = VMU_DIRECTORY * VMU_BLOCK + index * VMU_ENTRY
            unit.put(entry, 0x33).putShort(entry + 2, block.toShort()).putShort(entry + 0x18, 1)
            name.padEnd(12).toByteArray().forEachIndexed { i, byte -> unit.put(entry + 4 + i, byte) }
            link(block, VMU_END)
            for (i in 0 until VMU_BLOCK) unit.put(block * VMU_BLOCK + i, fill)
        }
        return unit.array()
    }

    /** Saturn backup memory of [size] bytes with a one-block save for each name. */
    fun saturn(
        saves: Map<String, Byte>,
        size: Int = SATURN_INTERNAL,
    ): ByteArray {
        val memory = ByteBuffer.allocate(size)
        repeat(4) { memory.put("BackUpRam Format".toByteArray()) }
        saves.entries.forEachIndexed { index, (name, fill) ->
            val block = (index + 2) * SATURN_BLOCK
            memory.putInt(block, 1 shl 31).putInt(block + 0x1E, SATURN_DATA)
            name.toByteArray().forEachIndexed { i, byte -> memory.put(block + 4 + i, byte) }
            // The empty list of further blocks, then the data.
            for (i in 0 until SATURN_DATA) memory.put(block + 0x24 + i, fill)
        }
        return memory.array()
    }

    /** [memory] as the emulators that map it onto a 16-bit bus store it, a filler byte before each. */
    fun expanded(memory: ByteArray): ByteArray =
        ByteArray(memory.size * 2) { if (it % 2 == 0) 0xFF.toByte() else memory[it / 2] }

    /** The user list Eden keeps, naming one user by the folder [id] its saves are in. */
    fun edenUsers(id: String): ByteArray {
        val list = ByteArray(EDEN_HEADER + EDEN_USERS * EDEN_USER)
        id.chunked(2).reversed().forEachIndexed { i, hex -> list[EDEN_HEADER + i] = hex.toInt(16).toByte() }
        "Player".toByteArray().copyInto(list, EDEN_HEADER + 0x28)
        return list
    }
}
