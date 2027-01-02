package io.github.theprismsystem.savehalla

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

/** What [command] prints, run as the shell user without quoting. All of it is read, so the command has ended. */
internal fun shell(command: String): String =
    ParcelFileDescriptor
        .AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command))
        .bufferedReader()
        .use { it.readText() }
