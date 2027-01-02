package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import java.io.IOException

internal fun cardOut(
    definition: EmulatorDefinition,
    path: String,
) = IOException("Can't find ${definition.name}'s saves in $path. Put back the SD card they're on, then sync again.")

/** The first of [paths] on an SD card that isn't in. */
internal suspend fun SaveRootAccess.offMissingCard(paths: List<String>): String? =
    paths.firstOrNull { missingCard(it) != null }

/** Throws when one of [paths] is on an SD card that isn't in. Its saves would pass for none. */
internal suspend fun SaveRootAccess.requireCards(
    definition: EmulatorDefinition,
    paths: List<String>,
) {
    offMissingCard(paths)?.let { throw cardOut(definition, it) }
}

/** The SD card that [path] is on, such as `/storage/1234-ABCD`, when it isn't in. */
internal suspend fun SaveRootAccess.missingCard(path: String): String? =
    volumeOf(path)?.takeIf { it !in cards() && !exists(it) }

private fun volumeOf(path: String): String? {
    val name = path.removePrefix("/storage/").takeIf { it != path }?.substringBefore('/') ?: return null
    return if (name.isEmpty() || name in INTERNAL_VOLUMES) null else "/storage/$name"
}

/** Internal storage, always there: `/storage/emulated` and its alias `/storage/self`. */
private val INTERNAL_VOLUMES = setOf("emulated", "self")

/** Throws without the [folder] that the player chose for the saves. They would pass for deleted ones. */
internal suspend fun SaveRootAccess.requireChosen(
    definition: EmulatorDefinition,
    folder: String,
) {
    if (missingCard(folder) != null) throw cardOut(definition, folder)
    if (!exists(folder)) {
        val name = definition.name
        throw IOException("Can't find $folder, where $name saves. Choose the folder again in $name, then sync.")
    }
}
