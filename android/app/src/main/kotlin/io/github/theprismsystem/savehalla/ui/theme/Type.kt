package io.github.theprismsystem.savehalla.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.theprismsystem.savehalla.R

/** Figtree for headlines and the numbers in slots. Roboto, the platform face, for the rest. */
val Figtree =
    FontFamily(
        Font(R.font.figtree_light, FontWeight.Light),
        Font(R.font.figtree_regular, FontWeight.Normal),
        Font(R.font.figtree_medium, FontWeight.Medium),
    )

val SaveHallaType =
    Typography(
        // The one-sentence summary.
        displaySmall =
            TextStyle(
                fontFamily = Figtree,
                fontWeight = FontWeight.Light,
                fontSize = 32.sp,
                lineHeight = 36.sp,
                letterSpacing = (-0.01).em,
            ),
        // A slot's time.
        headlineSmall =
            TextStyle(
                fontFamily = Figtree,
                fontWeight = FontWeight.Light,
                fontSize = 26.sp,
                lineHeight = 32.sp,
            ),
        // The app name and the focused game.
        titleLarge =
            TextStyle(
                fontFamily = Figtree,
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
                lineHeight = 24.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = Figtree,
                fontWeight = FontWeight.Medium,
                fontSize = 17.sp,
                lineHeight = 22.sp,
            ),
        // A console over its games.
        titleSmall =
            TextStyle(
                fontFamily = Figtree,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodyLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
        labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
        labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
    )
