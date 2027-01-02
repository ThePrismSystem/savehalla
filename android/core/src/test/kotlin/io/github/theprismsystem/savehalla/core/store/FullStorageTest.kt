package io.github.theprismsystem.savehalla.core.store

import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.FileSystemException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FullStorageTest {
    @Test
    fun aFullStorageIsToldFromOtherProblems() {
        assertTrue(IOException("write failed: ENOSPC (No space left on device)").isFullStorage)
        assertTrue(FileSystemException("/data/a.json", null, "No space left on device").isFullStorage)
        assertTrue(IOException("settings.json", FileNotFoundException("open failed: EDQUOT")).isFullStorage)
        assertFalse(IOException("write failed: EIO (I/O error)").isFullStorage)
        assertFalse(IOException().isFullStorage)
    }
}
