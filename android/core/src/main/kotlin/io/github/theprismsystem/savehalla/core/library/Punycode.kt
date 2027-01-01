package io.github.theprismsystem.savehalla.core.library

/** The decoder of RFC 3492. Java's own is only for the names of websites. */
internal object Punycode {
    private const val BASE = 36
    private const val LOWEST = 1
    private const val HIGHEST = 26
    private const val SKEW = 38
    private const val DAMP = 700
    private const val FIRST_BIAS = 72
    private const val FIRST_POINT = 128

    /** The characters of [text], or null when it isn't punycode. */
    fun decode(text: String): List<Int>? =
        try {
            read(text)
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun read(text: String): List<Int> {
        val end = text.lastIndexOf('-')
        val out = text.take(maxOf(end, 0)).map { it.code }.toMutableList()
        val digits = text.drop(end + 1).map { DIGITS.indexOf(it) }
        require(digits.none { it < 0 } && out.none { it >= FIRST_POINT })
        var point = FIRST_POINT
        var place = 0
        var bias = FIRST_BIAS
        var at = 0
        while (at < digits.size) {
            val (step, next) = number(digits, at, bias)
            val size = out.size + 1
            val sum = place + step
            bias = adapted(step, size, isFirst = at == 0)
            point += sum / size
            require(point <= Char.MAX_VALUE.code)
            place = sum % size
            out.add(place++, point)
            at = next
        }
        return out
    }

    /** The number that starts at [start], and where the next one does. */
    private fun number(
        digits: List<Int>,
        start: Int,
        bias: Int,
    ): Pair<Int, Int> {
        var value = 0L
        var weight = 1L
        var at = start
        do {
            require(at < digits.size)
            val digit = digits[at]
            val limit = ((at - start + 1) * BASE - bias).coerceIn(LOWEST, HIGHEST)
            value += digit * weight
            require(value <= LARGEST)
            weight *= BASE - limit
            at++
        } while (digit >= limit)
        return value.toInt() to at
    }

    private fun adapted(
        step: Int,
        size: Int,
        isFirst: Boolean,
    ): Int {
        var delta = if (isFirst) step / DAMP else step / 2
        delta += delta / size
        var steps = 0
        while (delta > (BASE - LOWEST) * HIGHEST / 2) {
            delta /= BASE - LOWEST
            steps += BASE
        }
        return steps + (BASE - LOWEST + 1) * delta / (delta + SKEW)
    }

    private const val DIGITS = "abcdefghijklmnopqrstuvwxyz0123456789"

    /** More than any name gives, and far from where the sums would overflow. */
    private const val LARGEST = 1 shl 28
}
