package io.github.theprismsystem.savehalla.work

import androidx.work.ForegroundInfo
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.noteProblem
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.service.attention

/** What Android 11 shows while an expedited job runs. */
@DeviceOnly
internal fun SyncGraph.expeditedInfo() = ForegroundInfo(Notifier.EXPEDITED_ID, notifier.expedited())

/** RomM refused the token: uploads stop, and the player hears that they have to sign in again. */
@DeviceOnly
internal fun SyncGraph.signedOut() {
    account.markSignedOut()
    notifier.attention(AttentionKind.SIGNED_OUT, null)
}

/** Notes [message] as what's wrong with the emulator, and tells the player when it's new. */
@DeviceOnly
internal fun SyncGraph.noteProblem(
    pkg: String,
    message: String,
    ran: Boolean = false,
) {
    val error = EmulatorError(message, System.currentTimeMillis(), ran)
    notifier.attention(listOfNotNull(records.noteProblem(pkg, nameOf(pkg), error)))
}
