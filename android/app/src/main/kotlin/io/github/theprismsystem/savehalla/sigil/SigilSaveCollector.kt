package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.Sigil
import com.nendo.sigil.SigilException
import com.nendo.sigil.SigilFileAccess
import com.nendo.sigil.SigilResult
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.File

/** Sigil's collect, card and profile calls; [access] picks how sigil reaches each save root. */
@DeviceOnly
class SigilSaveCollector(
    private val access: (saveRoot: String) -> SigilFileAccess,
) : SaveCollector {
    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult =
        try {
            val result =
                Sigil.collectTo(
                    into,
                    sigil(request.game),
                    request.layout,
                    request.contentPath,
                    request.saveRoot,
                    request.listing.ifEmpty { null },
                    request.options,
                    emptyList(),
                    request.state,
                    emptyList(),
                    emptyList(),
                    false,
                    request.profile,
                    access(request.saveRoot),
                )
            if (result.unitSize == 0L || result.artifact.isEmpty()) {
                into.delete()
                CollectResult.NoSaves
            } else {
                CollectResult.Collected(
                    result.artifact,
                    result.contentHash,
                    result.identityHash,
                    result.changed,
                    result.state,
                    result.unitSize,
                )
            }
        } catch (e: SigilException) {
            CollectResult.Refused(codeName(e.code), e.problem.ifEmpty { null }, e.profiles.map { it.id })
        }

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String> =
        try {
            Sigil
                .listCard(cardPath, access(saveRoot))
                .entries
                .map { it.ownerId }
                .filter { it.isNotEmpty() }
                .distinct()
        } catch (_: SigilException) {
            // Not a card sigil reads, or one too damaged to list: no game can be told from it.
            emptyList()
        }

    override fun profiles(
        layout: String,
        saveRoot: String,
    ): List<String> =
        try {
            Sigil.listProfiles(layout, saveRoot, access(saveRoot)).map { it.id }
        } catch (e: SigilException) {
            if (e.code == SigilException.UNSUPPORTED_FORMAT) emptyList() else throw e
        }

    override fun subdirs(layout: String): List<String> = Sigil.layoutSubdirs(layout)

    private fun sigil(game: GameIdentity): SigilResult =
        SigilResult.persisted(game.platform, game.titleId, game.saveId, game.features, game.rawSerial)

    private companion object {
        val CODES =
            mapOf(
                SigilException.INVALID_ARG to "INVALID_ARG",
                SigilException.IO to "IO",
                SigilException.UNKNOWN_PLATFORM to "UNKNOWN_PLATFORM",
                SigilException.UNSUPPORTED_FORMAT to "UNSUPPORTED_FORMAT",
                SigilException.NOT_FOUND to "NOT_FOUND",
                SigilException.NEEDS_KEY to "NEEDS_KEY",
                SigilException.CRYPTO to "CRYPTO",
                SigilException.OOM to "OOM",
                SigilException.CONFLICT to "CONFLICT",
                SigilException.EXISTS to "EXISTS",
                SigilException.NO_SPACE to "NO_SPACE",
                SigilException.UNCOLLECTED to "UNCOLLECTED",
                SigilException.DAMAGED to "DAMAGED",
                SigilException.REGION to "REGION",
                SigilException.NO_TARGET to "NO_TARGET",
                SigilException.AMBIGUOUS to "AMBIGUOUS",
                SigilException.KEYS_INCOMPATIBLE to "KEYS_INCOMPATIBLE",
            )

        fun codeName(code: Int): String = CODES[code] ?: "ERROR_$code"
    }
}
