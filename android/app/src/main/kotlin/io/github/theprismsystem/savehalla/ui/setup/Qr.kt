package io.github.theprismsystem.savehalla.ui.setup

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** QR codes for the sign-in link, dark on white so phone cameras read them on the dark theme. */
object Qr {
    fun bitmap(
        text: String,
        sizePx: Int,
    ): Bitmap {
        val matrix =
            QRCodeWriter().encode(
                text,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                mapOf(EncodeHintType.MARGIN to 1),
            )
        val pixels =
            IntArray(
                matrix.width * matrix.height,
            ) { i -> if (matrix[i % matrix.width, i / matrix.width]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }
}
