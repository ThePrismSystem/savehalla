package io.github.theprismsystem.savehalla.core.data

import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DataTroubleTest {
    private val folder = File("/storage/1234-5678/SaveHalla")

    @Test
    fun aPrivateFolderHasNoTrouble() = assertNull(DataTrouble.of(null, isMissing = false, IOException("ENOSPC")))

    @Test
    fun aFolderThatWorksHasNone() = assertNull(DataTrouble.of(folder, isMissing = false, null))

    @Test
    fun aFolderThatIsAwayIsNotCalledFull() =
        assertEquals(
            DataTrouble.Missing(folder),
            DataTrouble.of(folder, isMissing = true, IOException("write failed: ENOSPC")),
        )

    @Test
    fun aFailedCopySaysWhetherTheFolderIsFull() {
        val full = DataTrouble.of(folder, isMissing = false, IOException("write failed: ENOSPC"))
        assertEquals(DataTrouble.NotCopied(folder, isFull = true), full)
        val other = DataTrouble.of(folder, isMissing = false, IOException("write failed: EIO"))
        assertEquals(DataTrouble.NotCopied(folder, isFull = false), other)
    }
}
