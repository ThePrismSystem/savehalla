package io.github.theprismsystem.savehalla.core.sync

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class CopyPlacesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val kept by lazy {
        KeptCopy(temp.root).apply { describe(KeptCopy.Manifest("/g/a.gba", "/root", emptyList())) }
    }

    private val places by lazy { CopyPlaces(kept.folder) }

    @Test
    fun aCopyOfAnEarlierVersionHasNoPlaces() = assertEquals(emptyMap(), places.read())

    @Test
    fun theLineThatWasCutOffIsPassedOver() {
        places.note(mapOf("/root/a" to "/sdcard/a"))
        File(temp.root, "places.txt").appendText("[\"/root/b")
        assertEquals(mapOf("/root/a" to "/sdcard/a"), places.read())
    }

    @Test
    fun theFilesCountFromTheFirstWriteByTheirRealPaths() {
        places.note(mapOf("/root/a" to "/sdcard/a"))
        assertEquals(emptySet(), kept.realFiles())
        kept.noteWrite("/root/a", added = true)
        kept.noteWrite("/root/b", added = true)
        assertEquals(setOf("/storage/emulated/0/a", "/root/b"), kept.realFiles())
    }

    @Test
    fun aCopyThatIsGoneHoldsNothing() = assertEquals(emptySet(), KeptCopy(File(temp.root, "gone")).realFiles())
}
