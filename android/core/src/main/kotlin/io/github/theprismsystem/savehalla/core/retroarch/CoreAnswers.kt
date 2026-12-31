package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlinx.serialization.Serializable

/** A core the player can pick: its [name], such as `mgba`, and what RetroArch's list of cores [label]s it. */
@Serializable
data class CoreChoice(
    val name: String,
    val label: String,
)

/** The cores the player said they use: by a game's path, or by a system for its games but those to [ask] about. */
@Serializable
data class CoreAnswers(
    val byGame: Map<String, String> = emptyMap(),
    val bySystem: Map<String, String> = emptyMap(),
    val ask: Set<String> = emptySet(),
) {
    /** The core said for the system of [game]. */
    fun forSystemOf(game: LocalGame): String? = bySystem[game.platform].takeIf { game.path !in ask }
}

/** Keeps that [core] plays the game of [key], or every game of [system] when that is given. */
fun Settings.withCore(
    key: GameKey,
    core: String,
    system: String?,
): Settings =
    copy(
        coreAnswers =
            if (system == null) {
                coreAnswers.copy(byGame = coreAnswers.byGame + (key.path to core), ask = coreAnswers.ask - key.path)
            } else {
                coreAnswers.copy(bySystem = coreAnswers.bySystem + (system to core), ask = coreAnswers.ask - key.path)
            },
    )

/** Whether an answer of the player's can name the core of [game]. */
fun CoreAnswers.isFor(game: LocalGame): Boolean = game.path in byGame || forSystemOf(game) != null

/** Forgets the answer for [game], also that for its system. The next sync asks about it again. */
fun Settings.withoutCore(game: LocalGame): Settings =
    copy(coreAnswers = coreAnswers.copy(byGame = coreAnswers.byGame - game.path, ask = coreAnswers.ask + game.path))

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
