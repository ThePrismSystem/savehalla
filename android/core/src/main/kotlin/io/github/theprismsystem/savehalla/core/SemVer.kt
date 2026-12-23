package io.github.theprismsystem.savehalla.core

/** A `major.minor.patch` version, such as the one RomM reports. Anything after the patch is ignored. */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int = ORDER.compare(this, other)

    companion object {
        private val LEADING = Regex("""^(\d+)\.(\d+)\.(\d+)""")
        private val ORDER = compareBy<SemVer>({ it.major }, { it.minor }, { it.patch })

        fun parse(text: String): SemVer? {
            val match = LEADING.find(text.trim()) ?: return null
            val (major, minor, patch) = match.destructured
            return SemVer(major.toInt(), minor.toInt(), patch.toInt())
        }
    }
}
