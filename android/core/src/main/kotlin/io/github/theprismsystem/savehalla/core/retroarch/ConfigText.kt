package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess

private const val INCLUDE = "#include "

/** How deep files that include others can go (config_file.c, MAX_INCLUDE_DEPTH). */
private const val MAX_DEPTH = 16

/**
 * The text of the RetroArch settings file at [path], with the files that its `#include` lines name in the place of
 * those lines. A name is relative to the folder of the file that has the line. RetroArch passes over one that isn't
 * there (config_file.c, config_file_parse_line).
 */
internal suspend fun SaveRootAccess.configText(
    path: String,
    depth: Int = 0,
): String? {
    suspend fun included(line: String): String {
        val name = line.takeIf { it.startsWith(INCLUDE) }?.let { RetroArchConfig.valueOf(it.removePrefix(INCLUDE)) }
        return when {
            name.isNullOrEmpty() || depth >= MAX_DEPTH -> line
            name.startsWith("/") -> configText(name, depth + 1).orEmpty()
            else -> configText("${path.substringBeforeLast('/')}/$name", depth + 1).orEmpty()
        }
    }
    return readText(path)?.lines()?.map { included(it) }?.joinToString("\n")
}
