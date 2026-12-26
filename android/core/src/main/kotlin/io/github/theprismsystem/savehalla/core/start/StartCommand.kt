package io.github.theprismsystem.savehalla.core.start

import io.github.theprismsystem.savehalla.core.helper.PackageNames

/**
 * The shell command that starts the root helper from the app's APK. It finds the APK with
 * `pm path`, so the command stays the same length whatever folder Android installed the app in.
 */
object StartCommand {
    /** The longest command the Thor's root service is given. */
    const val MAX_LENGTH = 255

    private const val HELPER_MAIN = "io.github.theprismsystem.savehalla.helper.HelperMain"

    private const val PROCESS_NAME = "savehalla-helper"
    private val WORD = Regex("""^[a-z]+$""")
    private val APK = Regex("""^(/data/app|/mnt/expand/[0-9a-f-]+/app)(/[A-Za-z0-9._~=+-]+)+/base\.apk$""")

    fun build(
        appPackage: String,
        starter: String,
        versionCode: Long,
    ): String {
        require(PackageNames.valid(appPackage)) { "$appPackage isn't a package name" }
        require(WORD.matches(starter)) { "$starter isn't a starter name" }
        // The path first: a shell with another app's folder on its path would find that app's pm.
        val command =
            "PATH=/system/bin;" +
                launch("\$(pm path $appPackage|head -n1|cut -c9-)", starter, " --version $versionCode")
        require(command.length <= MAX_LENGTH) { "The start command is ${command.length} characters, over $MAX_LENGTH" }
        return command
    }

    /**
     * The boot script's line. It starts the helper from [apk] itself, which Android removes when
     * the app is uninstalled or updated. So the line can never start another app's code as root.
     * The helper writes the APK now installed into the line whenever it starts from the script. The
     * helper reports its APK's own version.
     */
    fun bootLine(
        apk: String,
        starter: String,
    ): String {
        require(APK.matches(apk) && "/../" !in apk && "/./" !in apk) { "$apk isn't an installed app" }
        require(WORD.matches(starter)) { "$starter isn't a starter name" }
        return launch(apk, starter, bin = "/system/bin/")
    }

    private fun launch(
        classpath: String,
        starter: String,
        extra: String = "",
        bin: String = "",
    ): String =
        "CLASSPATH=$classpath ${bin}setsid ${bin}app_process / " +
            "--nice-name=$PROCESS_NAME $HELPER_MAIN --starter $starter$extra >/dev/null 2>&1 &"

    /** Whether [line] starts the helper through [starter], for any version. */
    fun startsHelper(
        line: String,
        starter: String,
    ): Boolean = "$HELPER_MAIN --starter $starter " in line
}
