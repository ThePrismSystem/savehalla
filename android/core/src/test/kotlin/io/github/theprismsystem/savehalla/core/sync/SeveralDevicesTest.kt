package io.github.theprismsystem.savehalla.core.sync

import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Devices that go on with one game in turns. [Player] knows which save each one was played from, so it sees a save
 * that is replaced by one that doesn't come from it. The player may be asked about that, and nothing else may do it.
 */
class SeveralDevicesTest {
    private val dir: File = Files.createTempDirectory("several").toFile()
    private var romm = RommSlots()
    private var worlds = 0

    /** The saves that each one was played from, or that the player put it over. */
    private val from = HashMap<String, Set<String>>()

    /** What was replaced without a question. */
    private val lost = mutableListOf<String>()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun start() {
        romm = RommSlots()
        from.clear()
        worlds++
    }

    private inner class Player(
        id: String,
        vararg val layouts: String,
        private val same: Boolean = false,
    ) {
        val device = SyncedDevice(id, File(dir, "$worlds").also { it.mkdirs() }, romm, layouts.toSet(), same)
        var asked = 0

        /** The answer in hand for each emulator: the save in RomM it was about, when that one is to come down. */
        private val taken = HashMap<String, String>()

        fun play(
            layout: String,
            save: String,
        ) {
            from[save] = device.saveIn(layout)?.let { from[it].orEmpty() + it }.orEmpty()
            device.play(layout, save)
        }

        /** Syncs [layout], and with "same save" on, the other emulator too. */
        fun sync(layout: String) {
            val others = if (same) layouts.filter { it != layout } else emptyList()
            (listOf(layout) + others).forEach(::syncOne)
        }

        private fun syncOne(layout: String) {
            val before = device.saveIn(layout)
            device.sync(layout)
            val after = device.saveIn(layout)
            // An answer stands until RomM's save is in place, also when that fails at first.
            val isTaken = after == taken[layout]
            if (isTaken) taken -= layout
            val isFine = before == null || before == after || isTaken || before in from[after].orEmpty()
            if (!isFine) lost += "${device.id} $layout: $before, then $after"
        }

        fun question(layout: String) = device.questions.find { it.pkg == layout }

        fun answer(
            layout: String,
            choice: Choice,
        ) {
            val question = question(layout) ?: return
            asked++
            val shown = romm.contentOf(romm.rows.single { it.id == question.remoteId })
            val mine = device.saveIn(layout)
            if (choice == Choice.KEEP_ROMM) {
                taken[layout] = shown
            } else if (mine != null) {
                from[mine] = from[mine].orEmpty() + from[shown].orEmpty() + shown
            }
            device.answer(layout, choice)
            sync(layout)
        }

        fun turn(
            layout: String,
            save: String,
        ) {
            sync(layout)
            layouts.forEach { answer(it, Choice.KEEP_DEVICE) }
            play(layout, save)
            sync(layout)
            layouts.forEach { answer(it, Choice.KEEP_DEVICE) }
        }
    }

    /** [rounds] in which each of [turns] plays once, in an emulator. Gives how often each was asked. */
    private fun rounds(
        vararg turns: Pair<Player, String>,
        rounds: Int = 4,
    ): List<Int> {
        repeat(rounds) { round ->
            turns.forEachIndexed { i, (player, layout) -> player.turn(layout, "$round.$i ${player.device.id} $layout") }
        }
        assertEquals(emptyList(), lost)
        // Nobody plays, so nothing is left to ask about once each has looked.
        val players = turns.map { it.first }.distinct()
        repeat(2) { players.forEach { player -> player.layouts.forEach { player.turnIdle(it) } } }
        val before = players.map { it.asked }
        players.forEach { player -> player.layouts.forEach { player.turnIdle(it) } }
        assertEquals(before, players.map { it.asked })
        assertEquals(emptyList(), lost)
        return before
    }

    private fun Player.turnIdle(layout: String) {
        sync(layout)
        answer(layout, Choice.KEEP_DEVICE)
    }

    private fun Player.begin(
        layout: String,
        save: String,
    ) {
        play(layout, save)
        sync(layout)
    }

    @Test
    fun theSameLayoutInTurns() {
        start()
        val phone = Player("phone", DUCK)
        val handheld = Player("handheld", DUCK)
        phone.begin(DUCK, "start")
        assertEquals(listOf(0, 0), rounds(phone to DUCK, handheld to DUCK))
        val third = Player("third", DUCK)
        assertEquals(listOf(0, 0, 0), rounds(phone to DUCK, handheld to DUCK, third to DUCK))
    }

    @Test
    fun theSameSaveInDifferentEmulators() {
        start()
        val phone = Player("phone", SWAN, same = true)
        val handheld = Player("handheld", DUCK, same = true)
        phone.begin(SWAN, "start")
        assertEquals(listOf(0, 0), rounds(phone to SWAN, handheld to DUCK))
    }

    @Test
    fun theSameSaveInBothEmulatorsOfEachDevice() {
        start()
        val phone = Player("phone", DUCK, SWAN, same = true)
        val handheld = Player("handheld", DUCK, SWAN, same = true)
        phone.begin(SWAN, "start")
        assertEquals(listOf(0, 0), rounds(phone to SWAN, handheld to DUCK, phone to DUCK, handheld to SWAN))
    }

    /** With a lost label or an older version, each step to the other layout is asked about. */
    @Test
    fun theSameSaveWithoutALabel() {
        start()
        val phone = Player("phone", SWAN, same = true)
        val handheld = Player("handheld", DUCK, same = true)
        romm.withoutLabel = setOf("handheld")
        phone.begin(SWAN, "start")
        assertEquals(listOf(4, 0), rounds(phone to SWAN, handheld to DUCK))
    }

    @Test
    fun twoPlaythroughsOnTwoDevices() {
        start()
        val phone = Player("phone", SWAN)
        val handheld = Player("handheld", DUCK)
        phone.begin(SWAN, "swan")
        handheld.begin(DUCK, "duck")
        assertEquals(listOf(0, 0), rounds(phone to SWAN, handheld to DUCK))
    }

    @Test
    fun twoPlaythroughsOnEachDevice() {
        start()
        val phone = Player("phone", DUCK, SWAN)
        val handheld = Player("handheld", DUCK, SWAN)
        phone.begin(DUCK, "duck")
        phone.begin(SWAN, "swan")
        assertEquals(listOf(0, 0), rounds(phone to DUCK, handheld to DUCK, phone to SWAN, handheld to SWAN))
    }

    /** The phone keeps two lines, and the tablet wants one. RomM notes that the phone had the tablet's save. */
    @Test
    fun aLineKeptApartElsewhereIsAskedAbout() {
        listOf(emptySet(), setOf("phone"), setOf("phone", "tablet")).forEach { without ->
            start()
            romm.withoutLabel = without
            val phone = Player("phone", DUCK, SWAN)
            val tablet = Player("tablet", DUCK, same = true)
            tablet.begin(DUCK, "duck")
            phone.sync(DUCK)
            phone.begin(SWAN, "swan")
            tablet.sync(DUCK)
            assertEquals("duck" to 1, tablet.device.saveIn(DUCK) to tablet.device.questions.size)
            tablet.answer(DUCK, Choice.KEEP_DEVICE)
            // The tablet's answers are about "swan", so the phone asks about the "duck" that wasn't shown.
            assertEquals(listOf(3, 5), rounds(phone to SWAN, tablet to DUCK, phone to DUCK))
        }
    }

    @Test
    fun theSwitchOnOneDeviceOnly() {
        start()
        val phone = Player("phone", SWAN, same = true)
        val handheld = Player("handheld", DUCK)
        handheld.begin(DUCK, "start")
        assertEquals(listOf(4, 0), rounds(phone to SWAN, handheld to DUCK))
    }

    /** Any order of play, syncs, answers, lost labels and saves that can't be put in place. */
    @Test
    fun noOrderOfEventsReplacesASaveUnasked() {
        repeat(SEEDS) { seed ->
            start()
            val random = Random(seed)
            val players =
                List(random.nextInt(2, 4)) { i ->
                    val layouts = listOf(arrayOf(DUCK), arrayOf(SWAN), arrayOf(DUCK, SWAN)).random(random)
                    Player("device$i", *layouts, same = random.nextBoolean())
                }
            romm.withoutLabel = players.map { it.device.id }.filter { random.nextInt(4) == 0 }.toSet()
            repeat(STEPS) { step ->
                val player = players.random(random)
                val layout = player.layouts.random(random)
                player.device.refusesRestores = random.nextInt(8) == 0
                when (random.nextInt(5)) {
                    0 -> player.play(layout, "$step ${player.device.id} $layout")
                    1 -> player.answer(layout, Choice.entries.random(random))
                    else -> player.sync(layout)
                }
            }
            assertTrue(lost.isEmpty(), "seed $seed: $lost")
        }
    }

    private companion object {
        const val DUCK = "duckstation"
        const val SWAN = "swanstation"
        const val SEEDS = 40
        const val STEPS = 30
    }
}
