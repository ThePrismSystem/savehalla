package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals

class ApprovalLinkTest {
    private fun code(complete: String) = DeviceCode("device-1", "WXYZ-1234", "/pair/device", complete, 600, 5)

    @Test
    fun theLinkCarriesTheCode() {
        assertEquals(
            "https://romm.example/pair/device?user_code=WXYZ-1234",
            ApprovalLink.of("https://romm.example/".toHttpUrl(), code("/pair/device?user_code=WXYZ-1234")),
        )
    }

    @Test
    fun aWholeAddressFromRommStaysAsItIs() {
        assertEquals(
            "https://other.example/pair/device?user_code=WXYZ-1234",
            ApprovalLink.of(
                "https://romm.example/".toHttpUrl(),
                code("https://other.example/pair/device?user_code=WXYZ-1234"),
            ),
        )
    }

    @Test
    fun aLinkThatIsNotAWebAddressStaysAsItIs() {
        assertEquals(
            "ftp://other.example/pair",
            ApprovalLink.of("https://romm.example/".toHttpUrl(), code("ftp://other.example/pair")),
        )
    }
}
