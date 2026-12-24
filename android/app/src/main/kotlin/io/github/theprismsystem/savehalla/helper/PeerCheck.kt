package io.github.theprismsystem.savehalla.helper

/**
 * Whether the helper talks to a client connecting as [peerUid]: only SaveHalla itself, running as
 * [appUid]. Anything else, root and the shell included, could read and write emulator data as root.
 */
internal fun accepts(
    peerUid: Int,
    appUid: Int,
): Boolean = peerUid == appUid
