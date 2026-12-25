package io.github.theprismsystem.savehalla.core.definitions

/**
 * Fills in a path from an emulator definition: `{shared}` (shared storage), `{android_data}`
 * (the package's folder under Android/data), `{app_data}` (its private folder), `{package}`, and
 * with a [root] given, `{root}` (the emulator's save root).
 */
object PathTemplate {
    const val SHARED = "/storage/emulated/0"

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
            .let { if (root == null) it else it.replace("{root}", root) }
}
