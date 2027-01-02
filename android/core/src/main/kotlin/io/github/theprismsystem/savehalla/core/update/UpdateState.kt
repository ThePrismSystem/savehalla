package io.github.theprismsystem.savehalla.core.update

import kotlinx.serialization.Serializable

/** Why the last check or update didn't work, for the player. */
@Serializable
enum class UpdateProblem {
    UNREACHABLE,
    BUSY,
    UNUSABLE,
    NOT_WRITTEN,

    /** The file isn't the one the release names. */
    CHECKSUM,

    /** The file isn't a SaveHalla its makers signed, or not the version the release names. */
    NOT_OURS,

    /** Android didn't install it. */
    NOT_INSTALLED,

    /** SaveHalla was working with saves or sending a game. */
    WORKING,
    ;

    /** Whether it is about the version itself, so it still counts after the next check. */
    val ofVersion: Boolean get() = this == CHECKSUM || this == NOT_OURS || this == NOT_INSTALLED

    companion object {
        fun of(e: UpdateException): UpdateProblem =
            when (e) {
                is UpdateException.Unreachable -> UNREACHABLE
                is UpdateException.Busy -> BUSY
                is UpdateException.Unusable -> UNUSABLE
                is UpdateException.NotWritten -> NOT_WRITTEN
            }

        fun of(problem: ApkProblem): UpdateProblem = if (problem == ApkProblem.CHECKSUM) CHECKSUM else NOT_OURS
    }
}

/** What SaveHalla knows of its updates. [newer] are the versions after the installed one, the newest first. */
@Serializable
data class UpdateState(
    val checkedAtMs: Long = 0,
    val newer: List<Release> = emptyList(),
    val problem: UpdateProblem? = null,
    /** The versions that failed a check, by code. No automatic update tries them again. */
    val refused: Set<Long> = emptySet(),
    /** The version Android wants to ask the player about, or didn't install automatically, by code. */
    val asksFor: Long? = null,
    /** The update handed to Android. Installing it ends the app, so only the next start can tell how it went. */
    val installing: Installing? = null,
    /** What an automatic update changed, until the player has seen it. */
    val whatsNew: WhatsNew? = null,
) {
    /** Whether the newest version is only installed when the player says so. */
    val waitsForPlayer: Boolean get() = newer.firstOrNull()?.code.let { it != null && (it in refused || it == asksFor) }
}

@Serializable
data class Installing(
    val from: String,
    val releases: List<Release>,
    val automatic: Boolean,
)

/** The [releases] an automatic update went through, the newest first, from the version [from], at [atMs]. */
@Serializable
data class WhatsNew(
    val from: String,
    val releases: List<Release>,
    val atMs: Long,
)

/** This state once the version with the code [installed] runs. Players who updated themselves saw what's new before. */
fun UpdateState.afterStart(
    installed: Long,
    nowMs: Long,
): UpdateState {
    val done = installing?.takeIf { (it.releases.firstOrNull()?.code ?: Long.MAX_VALUE) <= installed }
    // What went wrong with a version says nothing once that one or a later one runs.
    val isPast = newer.none { it.code > installed }
    return copy(
        problem = problem?.takeUnless { isPast && it.ofVersion },
        newer = newer.filter { it.code > installed },
        refused = refused.filter { it > installed }.toSet(),
        asksFor = asksFor?.takeIf { it > installed },
        installing = null,
        whatsNew = done?.takeIf { it.automatic }?.let { WhatsNew(it.from, it.releases, nowMs) } ?: whatsNew,
    )
}

/** Why SaveHalla can't update itself without the player. */
enum class AutoBlock {
    /** The player starts the helper by hand. An update stops it, and backups with it. */
    RUN_SCRIPT,

    /** Obtainium or a store installed SaveHalla and updates it. */
    OTHER_INSTALLER,

    /** This Android asks the player before each install. */
    ANDROID_ASKS,

    /** The player turned automatic updates on, but SaveHalla may not install apps yet. */
    NOT_ALLOWED,
}

/** What an install would interrupt. [emulatorRuns] is only asked when nothing else is. */
class InstallBlockers(
    val isOnScreen: Boolean,
    val isUploading: Boolean,
    val isSyncing: Boolean,
    val emulatorRuns: suspend () -> Boolean,
)

/** What a turn of the automatic updates does. */
enum class AutoTurn { NONE, LATER, NOW }

/** The turn when the player turned the updates [on] and [block] stands in their way. */
suspend fun autoTurn(
    on: Boolean,
    block: AutoBlock?,
    blockers: InstallBlockers,
): AutoTurn {
    val busy = blockers.isOnScreen || blockers.isUploading || blockers.isSyncing
    return when {
        !on || (block != null && block != AutoBlock.NOT_ALLOWED) -> AutoTurn.NONE
        block != null || busy || blockers.emulatorRuns() -> AutoTurn.LATER
        else -> AutoTurn.NOW
    }
}

/** Whether [installer] is the app [ownPackage] or Android's own installer, by which a player opens an APK. */
fun autoBlock(
    startsByHand: Boolean,
    installer: String?,
    ownPackage: String,
    androidAsks: Boolean = false,
    mayInstall: Boolean = true,
): AutoBlock? {
    val byHand =
        installer == null || installer == ownPackage || installer == SHELL || installer.endsWith(PACKAGE_INSTALLER)
    return when {
        !byHand -> AutoBlock.OTHER_INSTALLER
        androidAsks -> AutoBlock.ANDROID_ASKS
        startsByHand -> AutoBlock.RUN_SCRIPT
        !mayInstall -> AutoBlock.NOT_ALLOWED
        else -> null
    }
}

private const val SHELL = "com.android.shell"
private const val PACKAGE_INSTALLER = "packageinstaller"
