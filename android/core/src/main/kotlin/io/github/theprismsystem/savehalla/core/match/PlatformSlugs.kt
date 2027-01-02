package io.github.theprismsystem.savehalla.core.match

/** RomM and sigil name a few platforms differently. These count as the same. */
object PlatformSlugs {
    private val ALIASES =
        listOf(
            setOf("gamecube", "ngc", "gc"),
            setOf("3ds", "n3ds", "new-nintendo-3ds"),
            setOf("nds", "nintendo-dsi"),
            setOf("psp", "psp-minis"),
            setOf("psx", "ps"),
            setOf("genesis", "genesis-slash-megadrive"),
            setOf("32x", "sega32"),
            setOf("dreamcast", "dc"),
            // Sigil reads a Switch 2 game as switch. Its title ID (04...) keeps it apart.
            setOf("switch", "switch-2"),
        )

    /** RomM keeps the games of these apart from those of the system they belong to. */
    private val OFFSHOOTS = setOf("switch-2", "new-nintendo-3ds", "nintendo-dsi", "psp-minis")

    /** Whether [slug] is only a part of its system in RomM, so that a game goes elsewhere when there is a choice. */
    fun isOffshoot(slug: String): Boolean = slug.lowercase() in OFFSHOOTS

    fun canonical(slug: String): String {
        val lower = slug.lowercase()
        return ALIASES.firstOrNull { lower in it }?.first() ?: lower
    }

    fun same(
        a: String,
        b: String,
    ): Boolean = canonical(a) == canonical(b)

    /** Whether [slug] is one of [platforms], aliases counted. A null slug is none of them. */
    fun anyOf(
        platforms: Collection<String>,
        slug: String?,
    ): Boolean = slug != null && platforms.any { same(it, slug) }
}
