package io.github.theprismsystem.savehalla.core.start

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StartCommandTest {
    @Test
    fun buildsCommand() {
        assertEquals(
            "CLASSPATH=\$(pm path io.github.theprismsystem.savehalla|head -n 1|cut -c9-) " +
                "setsid app_process /system/bin " +
                "--nice-name=savehalla-helper io.github.theprismsystem.savehalla.helper.HelperMain " +
                "--starter thor --version 7 >/dev/null 2>&1 &",
            StartCommand.build("io.github.theprismsystem.savehalla", "thor", 7),
        )
    }

    @Test
    fun staysUnderLimitForTheDebugBuild() {
        val command = StartCommand.build("io.github.theprismsystem.savehalla.debug", "external", 9_999_999)
        assertTrue(command.length <= StartCommand.MAX_LENGTH, "${command.length} characters")
    }

    @Test
    fun rejectsTooLong() {
        assertFailsWith<IllegalArgumentException> { StartCommand.build("a".repeat(200), "thor", 7) }
    }

    @Test
    fun rejectsPackageThatIsNotAPackageName() {
        assertFailsWith<IllegalArgumentException> { StartCommand.build("x;reboot", "thor", 7) }
        assertFailsWith<IllegalArgumentException> {
            StartCommand.build(
                "io.github.theprismsystem.savehalla",
                "th or",
                7,
            )
        }
    }
}
