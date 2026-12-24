package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.Heartbeat
import io.github.theprismsystem.savehalla.core.romm.RommException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerCheckTest {
    @Test
    fun ok552() {
        assertEquals(ServerCheckResult.Ok, ServerCheck.check(Result.success(Heartbeat("5.5.2"))))
        assertEquals(ServerCheckResult.Ok, ServerCheck.check(Result.success(Heartbeat("5.5.0"))))
        assertEquals(ServerCheckResult.Ok, ServerCheck.check(Result.success(Heartbeat("6.0.0-beta.1"))))
    }

    @Test
    fun tooOld540() {
        assertEquals(ServerCheckResult.TooOld("5.4.0"), ServerCheck.check(Result.success(Heartbeat("5.4.0"))))
    }

    @Test
    fun notRommWithoutVersion() {
        val unreadable = RommException.Http(200, "RomM sent an answer SaveHalla can't read")
        assertEquals(ServerCheckResult.NotRomm, ServerCheck.check(Result.failure(unreadable)))
        assertEquals(ServerCheckResult.NotRomm, ServerCheck.check(Result.success(Heartbeat(""))))
        assertEquals(ServerCheckResult.NotRomm, ServerCheck.check(Result.failure(RommException.Http(404, null))))
    }

    @Test
    fun unknownVersionIsAccepted() {
        assertEquals(ServerCheckResult.Ok, ServerCheck.check(Result.success(Heartbeat("development"))))
    }

    @Test
    fun rommRefusalIsNotUnreachable() {
        // RomM answered: the device sign-in is off, or the token RomM wants isn't there.
        assertEquals(
            ServerCheckResult.Refused("RomM answered 403: Device sign-in is turned off"),
            ServerCheck.signInFailure(RommException.Http(403, "Device sign-in is turned off")),
        )
        assertEquals(
            ServerCheckResult.Unreachable,
            ServerCheck.signInFailure(RommException.Unreachable(IOException("timeout"))),
        )
        assertEquals(
            ServerCheckResult.Refused("RomM didn't accept this device's sign-in"),
            ServerCheck.signInFailure(RommException.Unauthorized()),
        )
    }

    @Test
    fun unreachableOnException() {
        assertEquals(
            ServerCheckResult.Unreachable,
            ServerCheck.check(Result.failure(RommException.Unreachable(IOException("refused")))),
        )
    }
}
