package io.github.theprismsystem.savehalla.core.library

import java.io.File

/**
 * Reads a PICO-8 cart for the name of its save. The cart's own code gives it, by `cartdata("name")`, and PICO-8 keeps
 * the save in `<name>.p8d.txt`. A `.p8` file has the code as text. A `.p8.png` picture has it in the low two bits of
 * each colour, in one of the forms that [Pico8Code] reads.
 */
internal object Pico8Cart {
    private const val WIDTH = 160
    private const val HEIGHT = 205
    private const val CODE_AT = 0x4300
    private const val CODE_END = 0x8000
    private const val LARGEST = 4L shl 20

    /** The call, or a comment or string that can have what looks like one in it. */
    private val CALL =
        Regex(
            """--\[\[[\s\S]*?]]|(?:--|//)[^\n]*|\bcartdata\s*\(?\s*(["'])([A-Za-z0-9_-]{1,64})\1""" +
                """|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])*'""",
        )

    /** The name of the save of the cart in [file]. Null when it saves nothing, or is no cart. */
    fun saveName(file: File): String? {
        if (file.length() > LARGEST) return null
        val code = if (file.ending == CART_PICTURE) codeIn(file) else file.readText()
        return code?.let(CALL::findAll)?.map { it.groupValues[2] }?.firstOrNull { it.isNotEmpty() }
    }

    private fun codeIn(file: File): String? =
        file
            .inputStream()
            .buffered()
            .use { PngPixels.read(it, WIDTH, HEIGHT) }
            ?.let { pixels ->
                Pico8Code.read(ByteArray(CODE_END - CODE_AT) { byteAt(pixels, (CODE_AT + it) * PngPixels.CHANNELS) })
            }

    /** The byte in the pixel at [at]: two bits each of alpha, red, green and blue, the highest first. */
    private fun byteAt(
        pixels: ByteArray,
        at: Int,
    ): Byte =
        HIGHEST_FIRST.fold(0) { byte, channel -> (byte shl 2) or (pixels[at + channel].toInt() and LOW_TWO) }.toByte()

    private const val LOW_TWO = 3

    /** The places of alpha, red, green and blue in a pixel. */
    private val HIGHEST_FIRST = listOf(3, 0, 1, 2)
}

/** The ending of a game's file in lower case. That of a PICO-8 cart in a picture is two, as not every PNG is a cart. */
internal val File.ending: String
    get() = if (name.endsWith(".$CART_PICTURE", ignoreCase = true)) CART_PICTURE else extension.lowercase()

private const val CART_PICTURE = "p8.png"

/** [inner], and the games it doesn't know: PICO-8 carts, whose ID is the name of their save. */
class CartIdentifier(
    private val inner: GameIdentifier,
) : GameIdentifier {
    override val version: String get() = "${inner.version}+carts1"

    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? =
        if (platform == PICO_8) {
            Pico8Cart.saveName(File(path))?.let { GameIdentity(PICO_8, it, it, it, 0) }
        } else {
            inner.identify(path, platform)
        }

    companion object {
        const val PICO_8 = "pico"
    }
}
