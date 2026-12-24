package io.github.theprismsystem.savehalla.helper

import io.github.theprismsystem.savehalla.core.helper.PathPolicy

/**
 * One connection's path policy, built when its Hello names the packages and again every
 * [refreshMs], so an SD card put in since is served. Building one lists the volumes and resolves
 * every allowed folder, too much to do for each 1 MB read.
 */
internal class PolicyCache(
    private val build: (packages: Set<String>) -> PathPolicy,
    private val now: () -> Long = System::currentTimeMillis,
    private val refreshMs: Long = REFRESH_MS,
) {
    private var packages: Set<String> = emptySet()
    private var built: PathPolicy? = null
    private var builtAt = 0L

    @Synchronized
    fun hello(packages: Set<String>) {
        this.packages = packages
        built = null
    }

    @Synchronized
    fun current(): PathPolicy {
        val at = now()
        val cached = built?.takeIf { at - builtAt < refreshMs }
        return cached ?: build(packages).also {
            built = it
            builtAt = at
        }
    }

    private companion object {
        const val REFRESH_MS = 60_000L
    }
}
