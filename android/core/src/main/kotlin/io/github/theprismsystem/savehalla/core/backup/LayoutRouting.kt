package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import java.io.File

/** Sigil collects every layout but those SaveHalla reads itself, such as hakuX's drive, in [own]. */
class RoutedCollector(
    private val sigil: SaveCollector,
    private val own: Map<String, SaveCollector>,
) : SaveCollector {
    private fun pick(layout: String) = own[layout] ?: sigil

    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult = pick(request.layout).collect(request, into)

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String> = pick(layout).cardIds(layout, saveRoot, cardPath)

    override fun isBlankCard(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): Boolean = pick(layout).isBlankCard(layout, saveRoot, cardPath)

    override fun subdirs(layout: String): List<String> = pick(layout).subdirs(layout)
}

/** Sigil restores every layout but those SaveHalla writes itself, in [own]. */
class RoutedRestorer(
    private val sigil: SaveRestorer,
    private val own: Map<String, SaveRestorer>,
) : SaveRestorer {
    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult = (own[request.collect.layout] ?: sigil).restore(request, unit)
}
