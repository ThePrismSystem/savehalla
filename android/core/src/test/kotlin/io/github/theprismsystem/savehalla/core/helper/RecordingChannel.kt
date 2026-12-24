package io.github.theprismsystem.savehalla.core.helper

import java.nio.ByteBuffer
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.ReadableByteChannel
import java.nio.channels.WritableByteChannel

/** A channel that passes everything to [inner] and notes each force in [log], with [note]'s answer at that moment. */
class RecordingChannel(
    private val inner: FileChannel,
    private val log: MutableList<String>,
    private val note: () -> String = { "" },
) : FileChannel() {
    override fun force(metaData: Boolean) {
        log += "force($metaData) ${note()}".trim()
        inner.force(metaData)
    }

    override fun read(dst: ByteBuffer): Int = inner.read(dst)

    override fun read(
        dsts: Array<out ByteBuffer>,
        offset: Int,
        length: Int,
    ): Long = inner.read(dsts, offset, length)

    override fun read(
        dst: ByteBuffer,
        position: Long,
    ): Int = inner.read(dst, position)

    override fun write(src: ByteBuffer): Int = inner.write(src)

    override fun write(
        srcs: Array<out ByteBuffer>,
        offset: Int,
        length: Int,
    ): Long = inner.write(srcs, offset, length)

    override fun write(
        src: ByteBuffer,
        position: Long,
    ): Int = inner.write(src, position)

    override fun position(): Long = inner.position()

    override fun position(newPosition: Long): FileChannel = apply { inner.position(newPosition) }

    override fun size(): Long = inner.size()

    override fun truncate(size: Long): FileChannel = apply { inner.truncate(size) }

    override fun transferTo(
        position: Long,
        count: Long,
        target: WritableByteChannel,
    ): Long = inner.transferTo(position, count, target)

    override fun transferFrom(
        src: ReadableByteChannel,
        position: Long,
        count: Long,
    ): Long = inner.transferFrom(src, position, count)

    override fun map(
        mode: MapMode,
        position: Long,
        size: Long,
    ): MappedByteBuffer = inner.map(mode, position, size)

    override fun lock(
        position: Long,
        size: Long,
        shared: Boolean,
    ): FileLock = inner.lock(position, size, shared)

    override fun tryLock(
        position: Long,
        size: Long,
        shared: Boolean,
    ): FileLock? = inner.tryLock(position, size, shared)

    override fun implCloseChannel() = inner.close()
}
