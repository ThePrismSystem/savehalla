package io.github.theprismsystem.savehalla.core.update

/** What Android reads from an APK, or knows of an installed app. [certificates] are the SHA-256 of its signers. */
data class ApkFacts(
    val pkg: String,
    val code: Long,
    val certificates: Set<String>,
)

/** Why a downloaded update isn't installed. */
enum class ApkProblem { CHECKSUM, UNREADABLE, PACKAGE, CERTIFICATE, VERSION }

/**
 * What is wrong with an APK downloaded for [release], or null when it can be installed over [installed]. The
 * certificate is what protects from a changed release: the checksum is from the same page as the APK.
 */
fun checkApk(
    checksumFits: Boolean,
    apk: ApkFacts?,
    installed: ApkFacts,
    release: Release,
): ApkProblem? =
    when {
        !checksumFits -> ApkProblem.CHECKSUM
        apk == null -> ApkProblem.UNREADABLE
        apk.pkg != installed.pkg -> ApkProblem.PACKAGE
        installed.certificates.isEmpty() || apk.certificates != installed.certificates -> ApkProblem.CERTIFICATE
        apk.code <= installed.code || apk.code != release.code -> ApkProblem.VERSION
        else -> null
    }
