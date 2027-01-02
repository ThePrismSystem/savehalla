package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class OpenAppsTest {
    private val adj = mutableMapOf(1 to 905, 2 to 905, 3 to 0, 4 to 975)
    private var asked = 0
    private var dump: String? =
        """
        ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
          * Task{df4b2cb #402 type=standard A=10209:org.front}
            * Hist  #0: ActivityRecord{1da0b4a u0 org.front/.MainActivity} t402}
          * Task{cd05b60 #403 type=standard A=10124:org.home}
            * Hist  #1: ActivityRecord{b3d89c1 u0 org.home/org.other.ui.GameActivity t403}
            source=ActivityRecord{c626af9 u0 org.left/.MainActivity} t405} SCREEN_ORIENTATION_UNSPECIFIED
        """.trimIndent()

    private val apps =
        OpenApps(adj::get) {
            asked++
            dump
        }

    private fun open(vararg processes: Pair<String, Set<Int>>) = apps.of(mapOf(*processes))

    @Test
    fun onlyAnAppThatClosedIsTold() {
        val ending = mapOf("org.left" to setOf(1), "org.home" to setOf(2))
        assertEquals(listOf(HelperEvent(EventType.ENDED, "org.left", 1, 50)), apps.ended(ending, 50))
        assertEquals(emptyList(), apps.ended(emptyMap(), 50))
        assertEquals(1, asked)
    }

    @Test
    fun aProcessInUseIsNeitherCachedNorGone() {
        assertEquals(true, apps.anyInUse(setOf(1, 3)))
        assertEquals(false, apps.anyInUse(setOf(1, 4)))
        // Android let go of it just now.
        assertEquals(false, apps.anyInUse(setOf(99)))
        assertEquals(false, apps.anyInUse(emptySet()))
    }

    @Test
    fun aCachedProcessWithoutAnActivityIsClosed() {
        assertEquals(emptySet(), open("org.left" to setOf(1)))
        assertEquals(emptySet(), open("org.left" to setOf(1, 4)))
    }

    @Test
    fun aGameInTheBackgroundIsOpen() =
        assertEquals(
            setOf("org.home"),
            open(
                "org.home" to setOf(2),
                "org.left" to setOf(1),
            ),
        )

    @Test
    fun aProcessThatIsNotCachedIsOpen() {
        assertEquals(setOf("org.busy"), open("org.busy" to setOf(3)))
        assertEquals(setOf("org.busy"), open("org.busy" to setOf(1, 3)))
        assertEquals(0, asked)
    }

    @Test
    fun whatIsLeftOfAClosedAppEndsBeforeItsSavesAreWritten() {
        val processes = mapOf("org.left" to setOf(1, 4), "org.home" to setOf(2))
        val ended = mutableListOf<Pair<String, Set<Int>>>()

        fun open(
            look: String,
            ends: Boolean,
            settling: Set<String> = emptySet(),
        ) = apps.afterEnding(processes, listOf(look), settling) { pkg, pids -> ends.also { ended += pkg to pids } }
        assertEquals(setOf("org.home"), open("org.left", ends = true))
        assertEquals(listOf("org.left" to setOf(1, 4)), ended)
        assertEquals(setOf("org.home", "org.left"), open("org.left", ends = false))
        ended.clear()
        // It closed a moment ago and can still be writing.
        assertEquals(setOf("org.home", "org.left"), open("org.left", ends = true, settling = setOf("org.left")))
        assertEquals(emptyList(), ended)
        assertEquals(setOf("org.home"), open("org.home", ends = true))
        assertEquals(emptyList(), ended)
    }

    @Test
    fun whatCannotBeToldIsOpen() {
        assertEquals(setOf("org.new"), open("org.new" to setOf(9)))
        val whole = dump
        dump = "$whole\n*** SERVICE 'activity' DUMP TIMEOUT (10000ms) EXPIRED ***"
        assertEquals(setOf("org.left"), open("org.left" to setOf(1)))
        dump = null
        assertEquals(setOf("org.left"), open("org.left" to setOf(1)))
        dump = "Can't find service: activity"
        assertEquals(setOf("org.left"), open("org.left" to setOf(1)))
    }
}
