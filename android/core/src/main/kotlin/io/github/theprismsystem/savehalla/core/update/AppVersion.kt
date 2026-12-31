package io.github.theprismsystem.savehalla.core.update

/**
 * A version of SaveHalla: its [name], and the [code] Android orders versions by. The code is worked out as
 * scripts/release-version.sh does for a release.
 */
data class AppVersion(
    val name: String,
    val code: Long,
) {
    /** Whether this is no alpha, beta or release candidate. */
    val isStable: Boolean get() = isStable(code)

    companion object {
        private const val NUMBER = "(0|[1-9][0-9]?)"
        private val TAG = Regex("v$NUMBER\\.$NUMBER\\.$NUMBER(?:-(alpha|beta|rc)\\.$NUMBER)?")
        private const val NUMBERS = 3
        private const val PART = 100L
        private const val STAGES = 1000L
        private const val STABLE = 9
        private val STAGE = mapOf("alpha" to 0, "beta" to 1, "rc" to 2)

        /** The version a release's [tag] names, or null for any other tag. */
        fun ofTag(tag: String): AppVersion? {
            val parts = TAG.matchEntire(tag)?.groupValues?.drop(1) ?: return null
            val number = parts.take(NUMBERS).fold(0L) { number, part -> number * PART + part.toLong() }
            val code = number * STAGES + (STAGE[parts[NUMBERS]] ?: STABLE) * PART + (parts.last().toLongOrNull() ?: 0)
            return AppVersion(tag.removePrefix("v"), code)
        }

        fun isStable(code: Long): Boolean = code % STAGES / PART == STABLE.toLong()
    }
}
