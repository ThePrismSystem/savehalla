package io.github.theprismsystem.savehalla.core.start

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StartCommandTest {
    @Test
    fun buildsCommand() {
        assertEquals(
            "PATH=/system/bin;CLASSPATH=\$(pm path io.github.theprismsystem.savehalla|head -n1|cut -c9-) " +
                "setsid app_process / " +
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

    @Test
    fun bootLineNamesTheApkItselfAndNoVersion() {
        val apk = "/data/app/~~Ab-c_9==/io.github.theprismsystem.savehalla-Xy_Z1==/base.apk"
        assertEquals(
            "CLASSPATH=$apk /system/bin/setsid /system/bin/app_process / " +
                "--nice-name=savehalla-helper io.github.theprismsystem.savehalla.helper.HelperMain " +
                "--starter script >/dev/null 2>&1 &",
            StartCommand.bootLine(apk, "script"),
        )
        assertTrue(StartCommand.startsHelper(StartCommand.bootLine(apk, "script"), "script"))
    }

    @Test
    fun bootLineTakesAnAppMovedToAnSdCard() {
        val apk = "/mnt/expand/0a1b2c3d-4e5f-6789-abcd-ef0123456789/app/~~Q==/io.x-Y==/base.apk"
        assertTrue(StartCommand.bootLine(apk, "script").startsWith("CLASSPATH=$apk "))
    }

    @Test
    fun bootLineRefusesAnythingButAnInstalledApk() {
        for (apk in listOf("/sdcard/evil.apk", "/data/app/x/base.apk;reboot", "/data/app/../local/tmp/base.apk", "")) {
            assertFailsWith<IllegalArgumentException>(apk) { StartCommand.bootLine(apk, "script") }
        }
    }

    @Test
    fun bootLineRefusesAStarterThatIsntAWord() {
        assertFailsWith<IllegalArgumentException> {
            StartCommand.bootLine("/data/app/~~A==/io.x-B==/base.apk", "script;reboot")
        }
    }
}
