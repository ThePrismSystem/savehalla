package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.upload.GameUpload
import io.github.theprismsystem.savehalla.core.upload.GameUploads
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.RandomAccessFile

/**
 * Sends RomM a game file in chunks, as `POST /api/roms/upload/start`, a `PUT` for each chunk, then
 * `complete`; an upload that fails partway is cancelled so RomM drops what it got.
 */
class RommGames internal constructor(
    private val api: RommHttp,
) : GameUploads {
    override suspend fun platforms(): List<RommPlatform> =
        api
            .get(api.url("api/platforms").build(), ListSerializer(PlatformDto.serializer()))
            .map { RommPlatform(it.id, it.slug, it.name) }

    override suspend fun uploadGame(
        upload: GameUpload,
        progress: (Long) -> Unit,
    ) {
        val size = upload.file.length()
        val chunks = ((size + upload.chunkBytes - 1) / upload.chunkBytes).toInt()
        val start =
            api.send(api.url("api/roms/upload/start").build()) {
                header("x-upload-platform", upload.platformId.toString())
                header("x-upload-filename", upload.fileName.map { if (it in ' '..'~') it else '_' }.joinToString(""))
                header("x-upload-total-size", size.toString())
                header("x-upload-total-chunks", chunks.toString())
                post(
                    json(
                        RommHttp.JSON.encodeToString(
                            UploadStartDto.serializer(),
                            UploadStartDto(upload.romId, upload.fileName),
                        ),
                    ),
                )
            }
        val id = api.decode(api.check(start), UploadStartedDto.serializer()).uploadId
        var done = false
        try {
            sendChunks(id, upload, chunks, progress)
            api.check(api.send(api.url("api/roms/upload/$id/complete").build()) { post(EMPTY) })
            done = true
        } finally {
            if (!done) withContext(NonCancellable) { cancel(id) }
        }
    }

    /** Every chunk but the last is `ceil(size / chunks)` bytes, as RomM counts them. */
    private suspend fun sendChunks(
        id: String,
        upload: GameUpload,
        chunks: Int,
        progress: (Long) -> Unit,
    ) {
        if (chunks == 0) return
        val size = upload.file.length()
        val chunk = (size + chunks - 1) / chunks
        RandomAccessFile(upload.file, "r").use { file ->
            for (index in 0 until chunks) {
                val from = index * chunk
                val bytes = ByteArray(minOf(chunk, size - from).toInt())
                file.seek(from)
                file.readFully(bytes)
                api.check(
                    api.send(api.url("api/roms/upload/$id").build()) {
                        header("x-chunk-index", index.toString())
                        put(bytes.toRequestBody(BINARY))
                    },
                )
                progress(from + bytes.size)
            }
        }
    }

    private suspend fun cancel(id: String) {
        try {
            api.send(api.url("api/roms/upload/$id/cancel").build()) { post(EMPTY) }
        } catch (_: RommException) {
            // RomM drops an upload session it hears nothing more of after a day.
        }
    }

    override suspend fun scan(platformIds: List<Int>): Boolean {
        val body = RommHttp.JSON.encodeToString(ScanDto.serializer(), ScanDto(QUICK, platformIds))
        val answer = api.send(api.url("api/tasks/scan").build()) { post(json(body)) }
        return when (answer.code) {
            FORBIDDEN, CONFLICT -> false
            else -> api.check(answer).let { true }
        }
    }

    private fun json(text: String): RequestBody = text.toRequestBody(JSON_TYPE)

    private companion object {
        const val QUICK = "quick"
        const val FORBIDDEN = 403
        const val CONFLICT = 409
        val JSON_TYPE = "application/json".toMediaType()
        val BINARY = "application/octet-stream".toMediaType()
        val EMPTY = ByteArray(0).toRequestBody(null)
    }
}
