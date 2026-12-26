package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry

/** When the latest of these files changed; null for none. */
fun Map<String, FileEntry>.changedAtMs(): Long? = values.maxOfOrNull { it.mtimeMs }
