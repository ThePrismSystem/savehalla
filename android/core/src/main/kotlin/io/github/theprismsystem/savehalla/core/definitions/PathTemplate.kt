package io.github.theprismsystem.savehalla.core.definitions

/**
 * Fills in a path from an emulator definition: `{shared}` (shared storage), `{android_data}`
 * (the package's folder under Android/data), `{app_data}` (its private folder) and `{package}`. With a [root]
 * given, also `{root}` (the emulator's save root) and `{above_root}` (the folder that holds it). `{sd}` (the SD
 * card) is filled in where the card is known.
 */
object PathTemplate {
    const val SHARED = "/storage/emulated/0"
    const val SD_CARD = "{sd}"

    fun resolve(
        template: String,
        pkg: String,
        shared: String = SHARED,
        root: String? = null,
    ): String =
        template
            .replace("{android_data}", "$shared/Android/data/$pkg")
            .replace("{app_data}", "/data/data/$pkg")
            .replace("{shared}", shared)
            .replace("{package}", pkg)
            .let { path ->
                root?.let { path.replace("{root}", it).replace("{above_root}", it.substringBeforeLast('/')) } ?: path
            }
}
