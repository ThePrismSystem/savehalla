package io.github.theprismsystem.savehalla.core.match

/** RomM and sigil name a few platforms differently; these count as the same. */
object PlatformSlugs {
    private val ALIASES = listOf(setOf("gamecube", "ngc", "gc"), setOf("3ds", "n3ds"), setOf("psx", "ps"))

    fun canonical(slug: String): String {
        val lower = slug.lowercase()
        return ALIASES.firstOrNull { lower in it }?.first() ?: lower
    }

    fun same(
        a: String,
        b: String,
    ): Boolean = canonical(a) == canonical(b)
}
