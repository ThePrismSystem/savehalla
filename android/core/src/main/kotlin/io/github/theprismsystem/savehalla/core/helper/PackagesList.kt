package io.github.theprismsystem.savehalla.core.helper

/** Reads /data/system/packages.list, whose lines start with a package name and its UID. */
object PackagesList {
    const val PATH = "/data/system/packages.list"

    fun uidOf(
        text: String,
        pkg: String,
    ): Int? =
        text
            .lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.firstOrNull() == pkg }
            ?.getOrNull(1)
            ?.toIntOrNull()
}
