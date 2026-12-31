package io.github.theprismsystem.savehalla.core.update

import io.github.theprismsystem.savehalla.core.library.FileHasher
import java.io.File
import java.io.IOException

/** Downloads updates to [dir], a private folder, and checks each before anything installs it. */
class UpdateDownload(
    private val source: GitHubReleases,
    private val dir: File,
    private val read: (File) -> ApkFacts?,
    private val installed: () -> ApkFacts,
) {
    sealed interface Result {
        data class Ready(
            val apk: File,
        ) : Result

        data class Refused(
            val problem: ApkProblem,
        ) : Result
    }

    /**
     * The checked APK of [release]. One from an earlier try is used only when it passes every check now. A
     * refused one is deleted. Throws [UpdateException] when the download fails.
     */
    suspend fun get(
        release: Release,
        onBytes: (Long) -> Unit = {},
    ): Result {
        val expected = source.sha256(release)
        if (!dir.isDirectory && !dir.mkdirs()) throw UpdateException.NotWritten(IOException("No folder $dir"))
        val apk = File(dir, "savehalla-${release.code}.apk")
        dir
            .listFiles()
            .orEmpty()
            .filter { it != apk }
            .forEach { it.delete() }
        if (problemOf(apk, expected, release) != null) source.download(release, apk, onBytes)
        val problem = problemOf(apk, expected, release) ?: return Result.Ready(apk)
        apk.delete()
        return Result.Refused(problem)
    }

    /** Removes what was downloaded, once it is installed or no longer wanted. */
    fun clear() {
        dir.deleteRecursively()
    }

    private fun problemOf(
        apk: File,
        expected: String,
        release: Release,
    ): ApkProblem? {
        val fits = apk.isFile && FileHasher.sha256(apk) == expected
        return checkApk(fits, if (fits) read(apk) else null, installed(), release)
    }
}
