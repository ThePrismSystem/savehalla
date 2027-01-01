package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.Sigil
import com.nendo.sigil.SigilException
import com.nendo.sigil.SigilFileAccess
import com.nendo.sigil.SigilPartFileAccess
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.files.noting
import java.io.File

/**
 * Sigil's restore, with the arguments the collect adapter passes. [access] chooses how sigil
 * reaches each save root.
 */
@DeviceOnly
class SigilSaveRestorer(
    private val access: (saveRoot: String) -> SigilFileAccess,
) : SaveRestorer {
    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult {
        val collect = request.collect
        val files = accessFor(collect, access).noting(request.note)
        return try {
            val result =
                Sigil.restoreFrom(
                    unit,
                    SigilCodes.game(collect),
                    collect.layout,
                    collect.contentPath,
                    collect.saveRoot,
                    collect.listing.ifEmpty { null },
                    collect.options,
                    collect.discIds,
                    collect.state,
                    request.overwriteLocal,
                    collect.claimed,
                    emptyList(),
                    false,
                    collect.profile,
                    files,
                    files is SigilPartFileAccess && collect.layout == X1_BOX,
                    request.unitName,
                )
            RestoreResult.Restored(result.state)
        } catch (e: SigilException) {
            if (e.code == SigilException.CONFLICT) {
                RestoreResult.Conflict
            } else {
                RestoreResult.Refused(SigilCodes.refusal(e))
            }
        }
    }

    private companion object {
        /** A drive image of 8 GB, of which sigil writes only what changes. */
        const val X1_BOX = "x1box"
    }
}
