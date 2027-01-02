package io.github.theprismsystem.savehalla.ui.status

import android.content.Context
import android.content.res.Resources
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.data.DataTrouble
import io.github.theprismsystem.savehalla.core.status.Problem
import io.github.theprismsystem.savehalla.work.SyncGraph

/** What the Status list has at its top: a line for each thing that went wrong and that no game's row tells. */
internal fun SyncGraph.problems(context: Context): List<String> {
    val around = Problem.Around(DataTrouble.of(data), catalogReads.problem.value, times.read().catalogMs)
    return Problem.all(records.read(), settings.read(), around, System.currentTimeMillis()).map { textOf(it, context) }
}

private fun SyncGraph.textOf(
    problem: Problem,
    context: Context,
): String {
    val line = { pkg: String, text: String -> context.getString(R.string.status_emulator_failed, nameOf(pkg), text) }
    return when (problem) {
        is Problem.OfEmulator -> line(problem.pkg, problem.reason)
        is Problem.NoGameFile -> line(problem.pkg, context.resources.withoutFile(problem.titles).orEmpty())
        is Problem.OfData -> context.resources.textOf(problem.trouble)
        is Problem.OldCatalog ->
            context.getString(
                if (problem.isAway) R.string.status_old_catalog_away else R.string.status_old_catalog,
                problem.reason,
                context.dateOf(problem.readAtMs),
            )
        is Problem.SignInEnds ->
            context.getString(
                if (problem.hasEnded) R.string.status_sign_in_ended else R.string.status_sign_in_ends,
                context.dateOf(problem.atMs),
            )
    }
}

/** What is wrong with the folder for SaveHalla's data. */
internal fun Resources.textOf(trouble: DataTrouble): String =
    when (trouble) {
        is DataTrouble.Missing -> getString(R.string.data_folder_missing, trouble.folder.path)
        is DataTrouble.NotCopied ->
            getString(
                if (trouble.isFull) R.string.data_folder_full else R.string.data_folder_not_copied,
                trouble.folder.path,
            )
    }

/** The first few of [names], and how many more there are. */
internal fun Resources.someOf(names: List<String>): String {
    val first = names.take(NAMES_SHOWN).joinToString(", ")
    val more = names.size - NAMES_SHOWN
    return if (more > 0) getQuantityString(R.plurals.names_and_more, more, first, more) else first
}

private const val NAMES_SHOWN = 5

/** That SaveHalla hasn't found the game files of the games with [titles]. Null without one. */
internal fun Resources.withoutFile(titles: List<String>): String? {
    val first = titles.firstOrNull() ?: return null
    val more = titles.size - 1
    return if (more == 0) {
        getString(R.string.emu_without_file, first)
    } else {
        getQuantityString(R.plurals.emu_without_file_more, more, first, more)
    }
}
