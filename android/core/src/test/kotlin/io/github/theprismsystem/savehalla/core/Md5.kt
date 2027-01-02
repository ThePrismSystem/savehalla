package io.github.theprismsystem.savehalla.core

import io.github.theprismsystem.savehalla.core.library.FileHasher

/** The MD5 of [text], as RomM gives it for a file that holds only that. */
internal fun md5(text: String): String = FileHasher.md5(text.byteInputStream())
