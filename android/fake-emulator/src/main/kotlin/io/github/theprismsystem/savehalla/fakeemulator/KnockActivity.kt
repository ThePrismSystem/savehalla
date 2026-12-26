package io.github.theprismsystem.savehalla.fakeemulator

import android.app.Activity
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Bundle
import android.util.Base64
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/**
 * Knocks on SaveHalla's helper as another app would. It connects to the socket named by the
 * "socket" extra and sends the frame in the "frame" extra (base64). Then it writes what came back
 * to knock.txt in its files folder: "answered", "closed", "silent" or "no helper".
 */
class KnockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val result = File(filesDir, "knock.txt").apply { delete() }
        val socket = requireNotNull(intent.getStringExtra("socket")) { "no socket name" }
        val frame = Base64.decode(requireNotNull(intent.getStringExtra("frame")) { "no frame" }, Base64.DEFAULT)
        thread {
            // Renamed into place, so a test polling for the file never reads it half written.
            val part = File(filesDir, "knock.txt.part").apply { writeText(knock(socket, frame)) }
            check(part.renameTo(result)) { "couldn't write ${result.name}" }
            runOnUiThread(::finish)
        }
    }

    private fun knock(
        name: String,
        frame: ByteArray,
    ): String =
        LocalSocket().use { socket ->
            try {
                socket.connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT))
            } catch (_: IOException) {
                return "no helper"
            }
            socket.soTimeout = ANSWER_WAIT_MS
            try {
                socket.outputStream.write(frame)
                if (socket.inputStream.read() < 0) "closed" else "answered"
            } catch (_: SocketTimeoutException) {
                "silent"
            } catch (_: IOException) {
                // A write or read on a socket the helper has already closed.
                "closed"
            }
        }

    private companion object {
        const val ANSWER_WAIT_MS = 5_000
    }
}
