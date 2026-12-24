package io.github.theprismsystem.savehalla.core.helper

/** Android package names: dotted words that start with a letter, so never empty, a path or `..`. */
object PackageNames {
    private val PATTERN = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$""")

    fun valid(name: String): Boolean = PATTERN.matches(name)
}
