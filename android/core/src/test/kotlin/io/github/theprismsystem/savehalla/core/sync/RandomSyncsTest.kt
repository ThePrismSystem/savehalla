package io.github.theprismsystem.savehalla.core.sync

import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Devices that play one game in any order, with everything that can go wrong in between. Each save knows which ones it
 * was made from. One may only take the place of another unasked when it was made from that.
 */
class RandomSyncsTest {
    private val dir: File = Files.createTempDirectory("random").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    /** A save with its [text], and the texts of all that it was made from or that the player put it over. */
    private class Version(
        val text: String,
        val line: Set<String>,
    ) {
        fun over(other: Version) = Version(text, line + other.line + other.text)
    }

    private inner class World(
        private val seed: Int,
    ) {
        private val random = Random(seed)
        private val romm = RommSlots()
        private val rows = HashMap<Int, Version>()
        private val discs = if (random.nextInt(4) == 0) 2 else 1
        private val keep = listOf(2, 3, 10).random(random)
        private val log = mutableListOf<String>()
        private var step = 0
        private var backup: () -> Unit = {}
        private val players =
            List(random.nextInt(2, 4)) { i ->
                val layouts = listOf(listOf(DUCK), listOf(SWAN), listOf(DUCK, SWAN)).random(random)
                val home = File(dir, "$seed").also { it.mkdirs() }
                val device = SyncedDevice("device$i", home, romm, layouts.toSet(), random.nextBoolean(), discs)
                device.settings = device.settings.copy(keepVersions = keep)
                Player(device, layouts)
            }

        private inner class Player(
            val device: SyncedDevice,
            val layouts: List<String>,
        ) {
            private val here = HashMap<String, Version>()

            /** The saves of RomM's that the player chose, until they are in place. */
            private val chosen = HashMap<String, Set<String>>()

            fun play(layout: String) {
                val before = here[layout]
                val text = "$step ${device.id} $layout"
                here[layout] = Version(text, before?.let { it.line + it.text }.orEmpty())
                device.play(layout, text)
            }

            fun lose(layout: String) {
                here -= layout
                device.lose(layout)
            }

            fun sync(layout: String) {
                romm.onNew = {
                    rows[it.id] = here.getValue(layout)
                    val of = "${it.romId}/${it.id}, made from ${it.madeFrom}"
                    log += "  ${device.id} $layout sends $of: ${rows[it.id]?.text}"
                }
                device.sync(layout)
                log +=
                    "  ${device.id} $layout synced, has ${device.saveIn(
                        layout,
                    )}, asks ${device.questions.map { "${it.pkg} ${it.romId}/${it.remoteId}" }}"
                val before = here[layout]
                val text = device.saveIn(layout)
                if (text == null || text == before?.text) return
                val now = device.rowsIn(layout).map(rows::getValue).first { it.text == text }
                val isFine = before == null || before.text in now.line || text in chosen.remove(layout).orEmpty()
                val names = "${before?.text} lost to $text"
                check(isFine) { "seed $seed: $names on ${device.id}\n${log.joinToString("\n")}" }
                here[layout] = now
            }

            fun answer(
                layout: String,
                choice: Choice,
            ): Boolean {
                val question = device.questions.firstOrNull { it.pkg == layout } ?: return false
                val shown = rows.getValue(checkNotNull(question.remoteId))
                if (choice == Choice.KEEP_ROMM) {
                    chosen[layout] = chosen[layout].orEmpty() + shown.text
                } else {
                    here[layout]?.let { here[layout] = it.over(shown) }
                }
                log += "  ${device.id} $layout $choice over ${question.romId}/${question.remoteId}"
                device.answer(layout, choice, question.romId)
                return true
            }

            fun putBack(layout: String) {
                val version = romm.rows.filter { it.emulator == layout }.randomOrNull(random) ?: return
                device.putBack(layout, version)
                val old = rows.getValue(version.id).takeIf { it.text == device.saveIn(layout) } ?: return
                here[layout] = here[layout]?.let(old::over) ?: old
            }

            /** Nobody plays. Each question is answered once, and then nothing may be left to ask or to send. */
            fun settle(layout: String) {
                device.refusesRestores = false
                repeat(ROUNDS) {
                    sync(layout)
                    answer(layout, Choice.entries.random(random))
                }
                val sent = romm.log.size
                repeat(2) { sync(layout) }
                check(device.questions.none { it.pkg == layout } && romm.log.size == sent) {
                    "seed $seed: ${device.id} $layout doesn't settle: ${romm.log.drop(sent)}\n${log.joinToString("\n")}"
                }
            }
        }

        fun run() {
            repeat(STEPS) {
                step++
                val player = players.random(random)
                act(player, player.layouts.random(random))
            }
            log += "settle"
            players.forEach { player -> player.layouts.forEach(player::settle) }
        }

        private fun act(
            player: Player,
            layout: String,
        ) {
            val device = player.device
            device.refusesRestores = random.nextInt(8) == 0
            val event = EVENTS.random(random)
            log += "$step ${device.id} $layout $event"
            when (event) {
                in Event.OF_ROMM -> ofRomm(event)
                Event.PLAY -> player.play(layout)
                Event.SYNC -> player.sync(layout)
                Event.KEEP_DEVICE -> player.answer(layout, Choice.KEEP_DEVICE)
                Event.KEEP_ROMM -> player.answer(layout, Choice.KEEP_ROMM)
                Event.LOSE -> player.lose(layout)
                Event.PUT_BACK -> player.putBack(layout)
                Event.IGNORE_POPUP -> device.ignorePopup(layout)
                Event.OLD_RECORDS -> device.forgetRows()
                else -> device.keepTheSame(random.nextBoolean())
            }
        }

        private fun ofRomm(event: Event) =
            when (event) {
                Event.BACK_UP_ROMM -> backup = romm.backup()
                Event.RESTORE_ROMM -> backup().also { backup = {} }
                Event.MOVE_UP -> romm.rows.randomOrNull(random)?.let { romm.moveUp(romm.contentOf(it)) }
                else ->
                    romm.withoutLabel = players.map { it.device.id }.filter { random.nextInt(4) == 0 }.toSet()
            }
    }

    private enum class Event(
        val weight: Int,
    ) {
        PLAY(20),
        SYNC(45),
        KEEP_DEVICE(8),
        KEEP_ROMM(6),
        LOSE(2),
        PUT_BACK(3),
        IGNORE_POPUP(3),
        BACK_UP_ROMM(2),
        RESTORE_ROMM(2),
        MOVE_UP(2),
        OLD_RECORDS(2),
        SWITCH(2),
        LABELS(3),
        ;

        companion object {
            /** What happens to RomM, or to all that is sent. */
            val OF_ROMM = setOf(BACK_UP_ROMM, RESTORE_ROMM, MOVE_UP, LABELS)
        }
    }

    @Test
    fun noOrderOfEventsReplacesASaveUnasked() {
        val failures = SEEDS.mapNotNull { seed -> runCatching { World(seed).run() }.exceptionOrNull() }
        assertEquals(emptyList(), failures.map { "${it.message} ${it.stackTrace.take(3)}" })
    }

    private companion object {
        const val DUCK = "duckstation"
        const val SWAN = "swanstation"

        /** The last ones each found a loss once. */
        val SEEDS = (0 until 60) + listOf(217, 561, 1163)
        const val STEPS = 40
        const val ROUNDS = 6
        val EVENTS = Event.entries.flatMap { event -> List(event.weight) { event } }
    }
}
