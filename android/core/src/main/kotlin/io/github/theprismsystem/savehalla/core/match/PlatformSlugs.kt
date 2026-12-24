package io.github.theprismsystem.savehalla.core.match

/** RomM and sigil name a few platforms differently; these count as the same. */
object PlatformSlugs {
    private val ALIASES =
        listOf(
            setOf("gamecube", "ngc", "gc"),
            setOf("3ds", "n3ds"),
            setOf("psx", "ps"),
            setOf("genesis", "genesis-slash-megadrive"),
            setOf("32x", "sega32"),
            setOf("dreamcast", "dc"),
            // Sigil reads a Switch 2 game as switch; its title ID (04...) keeps it apart.
            setOf("switch", "switch-2"),
        )

    fun canonical(slug: String): String {
        val lower = slug.lowercase()
        return ALIASES.firstOrNull { lower in it }?.first() ?: lower
    }

    fun same(
        a: String,
        b: String,
    ): Boolean = canonical(a) == canonical(b)

    /** Whether [slug] is one of [platforms], aliases counted; a null slug is none of them. */
    fun anyOf(
        platforms: Collection<String>,
        slug: String?,
    ): Boolean = slug != null && platforms.any { same(it, slug) }
}
