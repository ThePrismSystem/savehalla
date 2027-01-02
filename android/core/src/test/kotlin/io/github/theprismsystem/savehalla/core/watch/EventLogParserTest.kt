package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventLogParserTest {
    /** Each fixture was captured opening, leaving and closing Settings on an emulator of that API level. */
    private val settings = mapOf("api30" to "com.android.tv.settings", "api33" to "com.android.settings")

    private fun lines(fixture: String): List<String> =
        requireNotNull(javaClass.getResource("/eventlog/$fixture.txt")).readText().lines()

    private fun events(
        fixture: String,
        watched: Set<String>,
    ): List<HelperEvent> {
        val parser = EventLogParser(processes)
        return lines(fixture).mapNotNull { parser.parse(it, watched) }
    }

    /** The fixtures' system_server process IDs. Any other process owns what it names unless [strangers] lists it. */
    private val strangers = mutableSetOf<Int>()
    private val strangerUids = mutableSetOf<Int>()
    private val processes =
        object : ProcessCheck {
            override fun isSystemServer(pid: Int) = pid in setOf(477, 486, 530)

            override fun owns(
                pid: Int,
                pkg: String,
            ) = pid !in strangers

            override fun isUidOf(
                uid: Int,
                pkg: String,
            ) = uid !in strangerUids

            override fun hasUidOf(
                pid: Int,
                pkg: String,
            ) = pid !in strangers
        }

    /** Reads a line written without its time, `I/tag(pid): [...]`, as logged at [NOW]. */
    private fun EventLogParser.read(
        short: String,
        watched: Set<String>,
    ): HelperEvent? {
        val stamped = short.replace(Regex("""^I/(\w+)\s*\(\s*(\d+)\):"""), "1798234408.670 $2 $2 I $1:")
        return parse(stamped, watched)
    }

    private fun summary(events: List<HelperEvent>): List<String> = events.map { "${it.type} ${it.pid}" }

    @Test
    fun aProcessAnotherAppNamedLikeTheEmulatorIsIgnored() {
        val parser = EventLogParser(processes)
        strangers += 7000
        strangerUids += 10_300
        val watched = setOf("org.ppsspp.ppsspp")
        // system_server logs these for an app with android:process="org.ppsspp.ppsspp".
        assertNull(parser.read("I/am_proc_start(477): [0,7000,10300,org.ppsspp.ppsspp,service,x]", watched))
        assertNull(parser.read("I/am_proc_bound(477): [0,7000,org.ppsspp.ppsspp]", watched))
        assertEquals(
            7001,
            parser.read("I/am_proc_start(477): [0,7001,10150,org.ppsspp.ppsspp,activity,x]", watched)?.pid,
        )
        assertEquals(7001, parser.read("I/am_proc_bound(477): [0,7001,org.ppsspp.ppsspp]", watched)?.pid)
    }

    @Test
    fun processLinesNotFromSystemServerAreIgnored() {
        val parser = EventLogParser(processes)
        val watched = setOf("io.github.theprismsystem.savehalla.fakeemulator")
        // Written by an ordinary app with EventLog.writeEvent, as captured on the emulator.
        val forged =
            listOf(
                "I/am_proc_bound(10111): [0,424242,io.github.theprismsystem.savehalla.fakeemulator]",
                "I/am_proc_start(10111): [0,424242,10999,io.github.theprismsystem.savehalla.fakeemulator,activity,x]",
                "I/am_proc_died(10111): [0,424242,io.github.theprismsystem.savehalla.fakeemulator]",
                "I/am_kill(10111): [0,424242,io.github.theprismsystem.savehalla.fakeemulator,0,x]",
                "I/wm_create_activity(10111): [0,1,2,io.github.theprismsystem.savehalla.fakeemulator/.Main,x]",
            )
        assertEquals(emptyList(), forged.mapNotNull { parser.read(it, watched) })
    }

    @Test
    fun pauseWrittenByAnotherAppIsIgnored() {
        strangers += 10111
        val line = "I/wm_on_paused_called(10111): [1,org.dolphinemu.dolphinemu.ui.main.MainActivity,performPause]"
        assertNull(EventLogParser(processes).read(line, setOf("org.dolphinemu.dolphinemu")))
    }

    @Test
    fun parsesStartOfWatchedPackage() {
        settings.forEach { (fixture, pkg) ->
            val first = events(fixture, setOf(pkg)).first()
            assertEquals(EventType.STARTED, first.type, fixture)
            assertEquals(pkg, first.pkg, fixture)
            assertEquals(NOW, first.atMs)
        }
    }

    @Test
    fun parsesDeath() {
        assertEquals("DIED 4284", summary(events("api30", setOf("com.android.tv.settings"))).last())
        val api33 = summary(events("api33", setOf("com.android.settings")))
        assertTrue("DIED 4515" in api33, api33.toString())
        assertEquals("DIED 4601", api33.last())
    }

    @Test
    fun parsesResumeAndPause() {
        assertEquals(
            listOf(
                "STARTED 4284",
                "RESUMED 4284",
                "PAUSED 4284",
                "RESUMED 4284",
                "PAUSED 4284",
                "RESUMED 4284",
                "DIED 4284",
            ),
            summary(events("api30", setOf("com.android.tv.settings"))),
        )
        assertEquals(
            listOf(
                "STARTED 4515",
                "RESUMED 4515",
                "PAUSED 4515",
                "RESUMED 4515",
                "PAUSED 4515",
                "DIED 4515",
                "STARTED 4601",
                "RESUMED 4601",
                "DIED 4601",
            ),
            summary(events("api33", setOf("com.android.settings"))),
        )
    }

    @Test
    fun ignoresUnwatched() {
        settings.keys.forEach { assertEquals(emptyList(), events(it, emptySet()), it) }
    }

    @Test
    fun ignoresSubprocessNameSuffix() {
        val chrome = events("api33", setOf("com.android.chrome"))
        assertEquals(listOf("STARTED 3961", "DIED 3961", "DIED 3961"), summary(chrome))
        assertTrue(chrome.all { it.pkg == "com.android.chrome" })
        val line = "I/am_proc_start(  477): [0,5000,10200,org.dolphinemu.dolphinemu:sandbox,service,{x/y}]"
        assertEquals(
            "org.dolphinemu.dolphinemu",
            EventLogParser(processes).read(line, setOf("org.dolphinemu.dolphinemu"))?.pkg,
        )
    }

    @Test
    fun similarPackageNameIsNotWatched() {
        val line = "I/am_kill (  486): [0,4312,com.android.settings.intelligence,0,depends on provider]"
        assertNull(EventLogParser(processes).read(line, setOf("com.android.settings")))
    }

    @Test
    fun ignoresGarbage() {
        val parser = EventLogParser(processes)
        listOf(
            "",
            "--------- beginning of events",
            "I/am_proc_start(  477): [0,notapid,1000,com.android.settings,x,{y}]",
            "I/am_proc_start(  477): [0]",
            "I/wm_on_resume_called( 1): []",
            "not a log line at all",
        ).forEach { assertNull(parser.read(it, setOf("com.android.settings")), it) }
    }

    @Test
    fun resumeOfSeededPidUsesItsPackage() {
        val parser = EventLogParser(processes)
        parser.seed(mapOf(4000 to "dev.eden.eden_emulator"), emptyMap())
        val line = "I/wm_on_resume_called( 4000): [1,org.yuzu.yuzu_emu.activities.EmulationActivity,RESUME_ACTIVITY]"
        val event = parser.read(line, setOf("dev.eden.eden_emulator"))
        assertEquals(HelperEvent(EventType.RESUMED, "dev.eden.eden_emulator", 4000, NOW), event)
    }

    @Test
    fun resumeOfUnknownPidMatchesByClassName() {
        val line = "I/am_on_paused_called( 77): [1,org.dolphinemu.dolphinemu.ui.main.MainActivity,performPause]"
        val event = EventLogParser(processes).read(line, setOf("org.dolphinemu.dolphinemu"))
        assertEquals(HelperEvent(EventType.PAUSED, "org.dolphinemu.dolphinemu", 77, NOW), event)
    }

    @Test
    fun deathForgetsThePid() {
        val parser = EventLogParser(processes)
        val watched = setOf("dev.eden.eden_emulator")
        parser.seed(mapOf(4000 to "dev.eden.eden_emulator"), emptyMap())
        parser.read("I/am_proc_died(  477): [0,4000,dev.eden.eden_emulator,0,10]", watched)
        val resume = "I/wm_on_resume_called( 4000): [1,org.yuzu.yuzu_emu.activities.EmulationActivity,RESUME_ACTIVITY]"
        assertNull(parser.read(resume, watched))
    }

    /** Settings started cold, closed with Back and started again while its process lived, on API 33. */
    private val launch = "launch-api33"

    @Test
    fun boundAndCreatedFollowTheProcess() {
        assertEquals(
            listOf(
                "STARTED 5316",
                "BOUND 5316",
                "RESUMED 5316",
                "PAUSED 5316",
                "CREATED 5316",
                "RESUMED 5316",
                "DIED 5316",
            ),
            summary(events(launch, setOf("com.android.settings"))),
        )
    }

    @Test
    fun boundOfASubprocessIsIgnored() {
        val parser = EventLogParser(processes)
        val line = "I/am_proc_bound(  530): [0,5400,com.android.settings:remote]"
        assertNull(parser.read(line, setOf("com.android.settings")))
    }

    @Test
    fun createdNamesTheMainProcess() {
        val parser = EventLogParser(processes)
        val watched = setOf("com.android.settings")
        val lines =
            listOf(
                "I/am_proc_start(  530): [0,5316,1000,com.android.settings,next-top-activity,{x}]",
                "I/am_proc_start(  530): [0,5400,1000,com.android.settings:remote,service,{y}]",
                CREATE_SETTINGS,
            )
        val events = lines.mapNotNull { parser.read(it, watched) }
        assertEquals(HelperEvent(EventType.CREATED, "com.android.settings", 5316, NOW), events.last())
    }

    @Test
    fun createdBeforeTheProcessStartsIsIgnored() {
        assertNull(EventLogParser(processes).read(CREATE_SETTINGS, setOf("com.android.settings")))
    }

    @Test
    fun createdAfterTheMainProcessDiedIsIgnored() {
        val parser = EventLogParser(processes)
        val watched = setOf("com.android.settings")
        parser.seed(mapOf(5316 to "com.android.settings"), mapOf("com.android.settings" to 5316))
        assertEquals(EventType.CREATED, parser.read(CREATE_SETTINGS, watched)?.type)
        parser.read("I/am_proc_died(  530): [0,5316,com.android.settings,900,0]", watched)
        assertNull(parser.read(CREATE_SETTINGS, watched))
    }

    @Test
    fun aDestroyedActivityIsToldWhileAProcessLives() {
        val parser = EventLogParser(processes)
        val watched = setOf("com.android.settings")
        val line = "_destroy_activity(  530): [0,75024936,957,com.android.settings/.Settings,finish-imm:idle]"
        assertNull(parser.read("I/wm$line", watched))
        parser.seed(mapOf(5400 to "com.android.settings"), emptyMap())
        val told = HelperEvent(EventType.DESTROYED, "com.android.settings", 5400, NOW)
        assertEquals(told, parser.read("I/wm$line", watched))
        assertEquals(told, parser.read("I/am$line", watched))
        assertNull(parser.read("I/wm$line", setOf("org.dolphinemu.dolphinemu")))
        assertNull(parser.read("I/wm$line".replace("  530", "10111"), watched))
        assertNull(parser.read("I/wm_destroy_activity(  530): [0,75024936]", watched))
    }

    @Test
    fun createdOfAnUnwatchedPackageIsIgnored() {
        val parser = EventLogParser(processes)
        parser.seed(mapOf(5316 to "com.android.settings"), mapOf("com.android.settings" to 5316))
        assertNull(parser.read(CREATE_SETTINGS, setOf("org.dolphinemu.dolphinemu")))
    }

    @Test
    fun anEventIsAsOldAsItsLine() {
        val line = "1700000000.250   530   530 I am_proc_bound: [0,5316,com.android.settings]"
        val event = EventLogParser(processes).parse(line, setOf("com.android.settings"))
        assertEquals(HelperEvent(EventType.BOUND, "com.android.settings", 5316, 1_700_000_000_250), event)
    }

    @Test
    fun anotherUsersCloneOfTheEmulatorIsIgnored() {
        val parser = EventLogParser(processes)
        val watched = setOf("org.emu")
        parser.read("I/am_proc_start(477): [0,7001,10150,org.emu,activity,x]", watched)
        val clones =
            listOf(
                "I/am_proc_start(477): [10,7002,1010150,org.emu,activity,x]",
                "I/am_proc_bound(477): [10,7002,org.emu]",
                "I/wm_create_activity(477): [10,1,2,org.emu/.Main,x]",
                "I/wm_destroy_activity(477): [10,1,2,org.emu/.Main,x]",
                "I/am_kill(477): [10,7002,org.emu,0,x]",
                "I/am_proc_died(477): [10,7002,org.emu]",
            )
        assertEquals(emptyList(), clones.mapNotNull { parser.read(it, watched) })
        assertEquals(EventType.DIED, parser.read("I/am_proc_died(477): [0,7001,org.emu]", watched)?.type)
    }

    private companion object {
        const val CREATE_SETTINGS =
            "I/wm_create_activity(  530): [0,75024936,957,com.android.settings/.homepage.SettingsHomepageActivity," +
                "android.settings.SETTINGS,NULL,NULL,NULL,268435456]"
        const val NOW = 1_798_234_408_670L
    }

    private val eden = "dev.eden.eden_emulator"

    private fun activity(
        what: String,
        name: String,
        pid: Int = 4000,
    ) = "I/wm_on_${what}_called( $pid): [1,org.yuzu.yuzu_emu.$name,X]"

    /** An emulator can have an activity on each screen. The one on the second screen goes behind another app. */
    @Test
    fun aPauseCountsOnceNoOtherActivityIsInFront() {
        val parser = EventLogParser(processes)
        parser.seed(mapOf(4000 to eden, 4001 to eden), emptyMap())
        val type = { line: String -> parser.read(line, setOf(eden))?.type }
        assertEquals(EventType.RESUMED, type(activity("resume", "Game")))
        assertEquals(EventType.RESUMED, type(activity("resume", "Second", pid = 4001)))
        assertNull(type(activity("paused", "Second", pid = 4001)))
        assertEquals(EventType.RESUMED, type(activity("resume", "Second", pid = 4001)))
        assertNull(type(activity("paused", "Game")))
        assertEquals(EventType.PAUSED, type(activity("paused", "Second", pid = 4001)))
    }

    /** A process that died, or a restart of the log, has paused nothing. */
    @Test
    fun whatWasInFrontIsForgottenWithItsProcess() {
        val parser = EventLogParser(processes)
        val running = mapOf(4000 to eden, 4001 to eden)
        parser.seed(running, emptyMap())
        val type = { line: String -> parser.read(line, setOf(eden))?.type }
        type(activity("resume", "Second", pid = 4001))
        type(activity("resume", "Game"))
        type("I/am_proc_died(  477): [0,4001,dev.eden.eden_emulator,0,10]")
        assertEquals(EventType.PAUSED, type(activity("paused", "Game")))
        type(activity("resume", "Second"))
        parser.seed(running, emptyMap())
        type(activity("resume", "Game"))
        assertEquals(EventType.PAUSED, type(activity("paused", "Game")))
    }
}
