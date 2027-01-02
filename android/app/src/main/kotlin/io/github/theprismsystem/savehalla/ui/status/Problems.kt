package io.github.theprismsystem.savehalla.ui.status

import android.content.Context
import android.content.res.Resources
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.StatusModel
import io.github.theprismsystem.savehalla.work.SyncGraph

/** What the Status list has at its top: a line for each thing that went wrong and that no game's row tells. */
internal fun SyncGraph.problems(context: Context): List<String> {
    val records = records.read()
    val watched = settings.read().watched
    val line = { pkg: String, text: String -> context.getString(R.string.status_emulator_failed, nameOf(pkg), text) }
    return buildList {
        StatusModel.emulatorFailures(records, watched).forEach { (pkg, reason) -> add(line(pkg, reason)) }
        records.withoutFile.filterKeys { it in watched }.forEach { (pkg, titles) ->
            context.resources.withoutFile(titles)?.let { add(line(pkg, it)) }
        }
        data.missing?.let { add(context.getString(R.string.data_folder_missing, it.path)) }
    }
}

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
