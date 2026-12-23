package io.github.theprismsystem.savehalla.core.files

/** Which paths only root can reach: an app's private folder, and every app's folder under Android/data. */
object RootPaths {
    fun needsRoot(path: String): Boolean =
        path.startsWith("/data/") || path.endsWith("/Android/data") || "/Android/data/" in path
}
