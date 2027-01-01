package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.SigilException
import com.nendo.sigil.SigilResult
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.UnreadableCard
import java.io.IOException

/** What the collect and restore adapters both hand sigil, and the names of its error codes. */
@DeviceOnly
internal object SigilCodes {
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

    fun name(code: Int): String = CODES[code] ?: "ERROR_$code"

    /**
     * Why [card] couldn't be listed. An [IOException] when trying again may work. [UnreadableCard]
     * when the card won't read until it changes, such as a damaged one.
     */
    fun cardFailure(
        card: String,
        code: Int,
    ): Exception =
        if (code == SigilException.IO || code == SigilException.OOM) {
            IOException("Couldn't read the memory card $card (${name(code)})")
        } else {
            UnreadableCard(name(code))
        }

    /** Why sigil refused, as [e] tells it. */
    fun refusal(e: SigilException): Refusal =
        Refusal.of(name(e.code), e.problem.ifEmpty { null }, e.profiles.map { it.id }, e.state)

    fun game(request: CollectRequest): SigilResult {
        val game = request.game
        val known = SigilResult.persisted(game.platform, game.titleId, game.saveId, game.features, game.rawSerial)
        return request.n64?.let { known.copy(n64Md5 = it.hash, n64Goodname = it.goodName) } ?: known
    }
}
