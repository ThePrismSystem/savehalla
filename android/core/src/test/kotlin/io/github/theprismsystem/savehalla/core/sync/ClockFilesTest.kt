package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A game that was only opened in RetroArch can have a blank save, with the console's clock in a file beside it. */
class ClockFilesTest : RetroArchSyncFixture() {
    @BeforeTest
    fun setUp() {
        retroArchGame()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        answer = CollectResult.NoSaves()
        remoteSaves =
            listOf(RommSave(1, "save.srm", "autosave", "2026-12-23T10:00:00", "theirs", 9, "mgba", "dev-2"))
    }

    private fun questions(): Int {
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        return records.read().conflicts.size
    }

    private fun file(
        extension: String,
        bytes: ByteArray,
    ) = File(ra, "saves/mGBA/Quest (USA).$extension").apply { parentFile.mkdirs() }.writeBytes(bytes)

    @Test
    fun aBlankSaveWithAClockIsNoSave() {
        file("srm", ByteArray(8) { -1 })
        file("rtc", byteArrayOf(1, 2, 3))
        assertEquals(0 to 1, questions() to restored.size)
    }

    @Test
    fun aClockAloneIsNoSave() {
        file("RTC", byteArrayOf(1, 2, 3))
        assertEquals(0 to 1, questions() to restored.size)
    }

    @Test
    fun aSaveThatCannotBeReadBesideAClockIsAskedAbout() {
        file("srm", byteArrayOf(4, 5, 6))
        file("smpc", byteArrayOf(1, 2, 3))
        assertEquals(1 to 0, questions() to restored.size)
    }
}
