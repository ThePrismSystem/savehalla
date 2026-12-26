package io.github.theprismsystem.savehalla.core.watch

import java.io.Reader

/**
 * logcat's lines. It starts each with the tag and process ID of the app that wrote it, but only
 * after `\n`. It copies the app's text as it is. So an app can put a `\r` and a made-up line in its
 * text, and reading by lines would take that for a real one. So lines end at `\n` alone here. One
 * with a `\r` is dropped, as is one longer than [LONGEST].
 */
object LogLines {
    private const val LONGEST = 16 * 1024

    fun read(
        from: Reader,
        each: (String) -> Unit,
    ) {
        val text = from.buffered()
        val line = StringBuilder()
        var good = true
        var char = text.read()
        while (char >= 0) {
            if (char == '\n'.code) {
                if (good) each(line.toString())
                line.clear()
                good = true
            } else {
                good = good && char != '\r'.code && line.length < LONGEST
                if (good) line.append(char.toChar())
            }
            char = text.read()
        }
    }
}
