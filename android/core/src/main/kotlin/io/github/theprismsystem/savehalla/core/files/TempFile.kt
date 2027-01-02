package io.github.theprismsystem.savehalla.core.files

import java.io.File

/** Runs [block] with the file [name] in this folder, which is made when needed. The file is gone afterwards. */
internal inline fun <T> File.withTemp(
    name: String,
    block: (File) -> T,
): T {
    mkdirs()
    val file = File(this, name)
    return try {
        block(file)
    } finally {
        file.delete()
    }
}
