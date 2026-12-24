package io.github.theprismsystem.savehalla.helper

import io.github.theprismsystem.savehalla.core.helper.PathPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PolicyCacheTest {
    private var clock = 0L
    private val built = mutableListOf<Set<String>>()
    private val cache =
        PolicyCache(
            build = { packages -> PathPolicy(packages, emptyList()).also { built += packages } },
            now = { clock },
            refreshMs = MINUTE,
        )

    @Test
    fun policyIsBuiltOncePerHello() {
        cache.hello(setOf("org.pkg"))
        val first = cache.current()
        assertSame(first, cache.current())
        assertSame(first, cache.current())
        assertEquals(listOf(setOf("org.pkg")), built)
        // A new Hello names other packages, so the policy is built again for them.
        cache.hello(setOf("org.pkg", "org.emu"))
        cache.current()
        assertEquals(listOf(setOf("org.pkg"), setOf("org.pkg", "org.emu")), built)
    }

    @Test
    fun volumesAreLookedAtAgainAfterAWhile() {
        cache.hello(setOf("org.pkg"))
        cache.current()
        clock += MINUTE - 1
        cache.current()
        assertEquals(1, built.size)
        // An SD card put in since is served once the policy is built again.
        clock += 1
        cache.current()
        assertEquals(2, built.size)
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
