package io.github.theprismsystem.savehalla.core.helper

import java.nio.ByteBuffer

/** Writes [payload] into a file that is there. Nothing is made, and a range that starts past the end is refused. */
internal fun HelperFiles.writeAt(
    policy: PathPolicy,
    request: WriteAt,
    payload: ByteArray,
): HelperResponse {
    val file = policy.check(request.path)
    val refused = Failure(request.id, FailureCode.BAD_REQUEST, "Can't write ${request.path} that way")
    return ifThere {
        inFolderOf(policy.rootOf(file), file) { dir, name ->
            openRegular(dir, name, forWriting = true)?.use { channel ->
                if (request.offset !in 0..channel.size()) return@use refused
                val bytes = ByteBuffer.wrap(payload)
                while (bytes.hasRemaining()) channel.write(bytes, request.offset + bytes.position())
                channel.force(true)
                Ok(request.id)
            } ?: refused
        }
    } ?: Failure(request.id, FailureCode.NOT_FOUND, "${request.path} doesn't exist")
}
