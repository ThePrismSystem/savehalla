package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlinx.serialization.Serializable

/** A core the player can pick: its [name], such as `mgba`, and what RetroArch's list of cores [label]s it. */
@Serializable
data class CoreChoice(
    val name: String,
    val label: String,
)

/** The cores the player said they use: by a game's path, or by a system for its other games. */
@Serializable
data class CoreAnswers(
    val byGame: Map<String, String> = emptyMap(),
    val bySystem: Map<String, String> = emptyMap(),
)

/** Keeps that [core] plays the game of [key], or every game of [system] when that is given. */
fun Settings.withCore(
    key: GameKey,
    core: String,
    system: String?,
): Settings =
    copy(
        coreAnswers =
            if (system == null) {
                coreAnswers.copy(byGame = coreAnswers.byGame + (key.path to core))
            } else {
                coreAnswers.copy(bySystem = coreAnswers.bySystem + (system to core))
            },
    )

/** Without the questions that the answer for the game of [key] settles: its own, or those of the games [alike]. */
fun SyncRecords.withoutCoreQuestion(
    key: GameKey,
    alike: Set<String>,
): SyncRecords =
    copy(
        coreQuestions =
            coreQuestions.filterKeys {
                it != key && !(it.pkg == key.pkg && it.path in alike)
            },
    )
