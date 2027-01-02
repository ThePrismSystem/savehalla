package io.github.theprismsystem.savehalla.helper

import android.net.LocalServerSocket
import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.helper.AppPresence
import io.github.theprismsystem.savehalla.core.helper.PackagesList
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlin.system.exitProcess

/**
 * The root helper's entry point, started with app_process from the app's APK: `CLASSPATH=<apk>
 * app_process / --nice-name=savehalla-helper io.github.theprismsystem.savehalla.helper.HelperMain
 * --starter <su|thor|script> [--version <versionCode>]`. Without `--starter` it reports `external`.
 * Without `--version` it reports the APK's own version code.
 */
@DeviceOnly
object HelperMain {
    private const val TAG = HelperNames.LOG_TAG
    private const val EXIT_NO_APP = 2
    private const val EXIT_TAKEN = 3
    private const val EXIT_NO_LIST = 4
    private const val ASSET_DEFINITIONS = "assets/emulators/"

    @JvmStatic
    fun main(args: Array<String>) {
        val starter = option(args, "--starter") ?: "external"
        val version = option(args, "--version")?.toLongOrNull() ?: BuildConfig.VERSION_CODE.toLong()
        val appUid =
            when (val lookup = lookUp()) {
                is PackagesList.Lookup.Found -> lookup.uid
                PackagesList.Lookup.NotInstalled -> {
                    Log.e(TAG, "${BuildConfig.APPLICATION_ID} isn't installed")
                    exitProcess(EXIT_NO_APP)
                }
                is PackagesList.Lookup.Unreadable -> {
                    Log.e(TAG, "Can't read ${PackagesList.PATH}, so the app's UID isn't known: ${lookup.reason}")
                    exitProcess(EXIT_NO_LIST)
                }
            }
        val socket =
            try {
                LocalServerSocket(HelperNames.socket(BuildConfig.APPLICATION_ID))
            } catch (e: IOException) {
                Log.i(TAG, "Another helper is already running", e)
                exitProcess(EXIT_TAKEN)
            }
        Log.i(TAG, "Helper $version started by $starter, serving UID $appUid")
        val emulators = DefinitionLoader.loadAll(ownDefinitions()).flatMap { it.packages }.toSet()
        // The device tests use the app's own folder too.
        val known = if (BuildConfig.DEBUG) emulators + BuildConfig.APPLICATION_ID else emulators
        val server = HelperServer(socket, AppPresence(appUid, ::lookUp), starter, version, known)
        val crash = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            // A held emulator would stay frozen once the helper is gone.
            runCatching { server.releaseAll() }
            crash?.uncaughtException(thread, e)
        }
        server.run()
        exitProcess(0)
    }

    private fun lookUp() = PackagesList.lookUp(File(PackagesList.PATH), BuildConfig.APPLICATION_ID)

    /**
     * The extra definitions in this APK's assets/emulators, which the app reads too. The helper
     * runs from the same APK, named by its class path.
     */
    private fun ownDefinitions(): List<String> =
        runCatching {
            ZipFile(System.getProperty("java.class.path").orEmpty()).use { apk ->
                apk
                    .entries()
                    .asSequence()
                    .filter { it.name.startsWith(ASSET_DEFINITIONS) && it.name.endsWith(".json") }
                    .map { entry -> apk.getInputStream(entry).bufferedReader().use { it.readText() } }
                    .toList()
            }
        }.getOrElse {
            Log.w(TAG, "Couldn't read this APK's extra definitions: ${it.javaClass.simpleName}")
            emptyList()
        }

    private fun option(
        args: Array<String>,
        name: String,
    ): String? = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
}
