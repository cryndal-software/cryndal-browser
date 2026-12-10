/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryndal.browser.R

object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
    const val FORCE = "force"
}

val PlusJakartaFamily = FontFamily(Font(R.font.plus_jakarta_sans))
val InterFamily = FontFamily(Font(R.font.inter))
val JetBrainsMonoFamily = FontFamily(Font(R.font.jetbrains_mono))

val CryndalLightColors = lightColorScheme(
    primary = Color(0xFF0A58CA),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E6FF),
    onPrimaryContainer = Color(0xFF001C47),
    secondary = Color(0xFF007A5A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCF2E4),
    onSecondaryContainer = Color(0xFF00291D),
    tertiary = Color(0xFF5B3CC4),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE9E0FF),
    onTertiaryContainer = Color(0xFF1F0061),
    background = Color(0xFFF8FAFE),
    onBackground = Color(0xFF0D131D),
    surface = Color(0xFFF3F6FB),
    onSurface = Color(0xFF0D131D),
    surfaceVariant = Color(0xFFE1E8F3),
    onSurfaceVariant = Color(0xFF475467),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F7FC),
    surfaceContainer = Color(0xFFECF1F9),
    surfaceContainerHigh = Color(0xFFE2E9F4),
    surfaceContainerHighest = Color(0xFFD6DFED),
    outline = Color(0xFF8C99AD),
    outlineVariant = Color(0xFFCFD8E6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val CryndalDarkColors = darkColorScheme(
    primary = Color(0xFF6BA6FF),
    onPrimary = Color(0xFF002B6B),
    primaryContainer = Color(0xFF0F3E8E),
    onPrimaryContainer = Color(0xFFD8E6FF),
    secondary = Color(0xFF3FD6A4),
    onSecondary = Color(0xFF003828),
    secondaryContainer = Color(0xFF09513B),
    onSecondaryContainer = Color(0xFFBEF5DF),
    tertiary = Color(0xFFC2B2FF),
    onTertiary = Color(0xFF2B0F75),
    tertiaryContainer = Color(0xFF42249A),
    onTertiaryContainer = Color(0xFFEAE2FF),
    background = Color(0xFF0B0F17),
    onBackground = Color(0xFFEDF2FA),
    surface = Color(0xFF111722),
    onSurface = Color(0xFFEDF2FA),
    surfaceVariant = Color(0xFF222B3A),
    onSurfaceVariant = Color(0xFF9AA8BE),
    surfaceContainerLowest = Color(0xFF070A10),
    surfaceContainerLow = Color(0xFF121824),
    surfaceContainer = Color(0xFF171F2E),
    surfaceContainerHigh = Color(0xFF1F283A),
    surfaceContainerHighest = Color(0xFF283347),
    outline = Color(0xFF546277),
    outlineVariant = Color(0xFF2B3548),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

val CryndalTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

val CryndalShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

fun Color.toCssHex(): String = String.format("#%06X", 0xFFFFFF and this.toArgb())
fun Color.toBareHex6(): String = String.format("%06x", 0xFFFFFF and this.toArgb())

private fun Color.blendToward(target: Color, ratio: Float): Color {
    val t = ratio.coerceIn(0f, 1f)
    return Color(
        red = red + (target.red - red) * t,
        green = green + (target.green - green) * t,
        blue = blue + (target.blue - blue) * t,
        alpha = 1f
    )
}

private fun polishDynamicScheme(base: ColorScheme, isDark: Boolean): ColorScheme {
    return if (isDark) {
        val deepBg = base.background.blendToward(Color(0xFF0A0D12), 0.35f)
        base.copy(
            background = deepBg,
            surface = deepBg.blendToward(base.primary, 0.04f),
            surfaceContainerLowest = Color(0xFF06080C),
            surfaceContainerLow = deepBg.blendToward(base.primary, 0.06f),
            surfaceContainer = deepBg.blendToward(base.primary, 0.10f),
            surfaceContainerHigh = deepBg.blendToward(base.primary, 0.15f),
            surfaceContainerHighest = deepBg.blendToward(base.primary, 0.21f),
            outlineVariant = base.outlineVariant.blendToward(base.onSurface, 0.08f)
        )
    } else {
        val crispBg = base.background.blendToward(Color(0xFFFCFDFF), 0.45f)
        base.copy(
            background = crispBg,
            surface = crispBg.blendToward(base.primary, 0.03f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = crispBg.blendToward(base.primary, 0.05f),
            surfaceContainer = crispBg.blendToward(base.primary, 0.09f),
            surfaceContainerHigh = crispBg.blendToward(base.primary, 0.13f),
            surfaceContainerHighest = crispBg.blendToward(base.primary, 0.18f),
            outlineVariant = base.outlineVariant.blendToward(base.primary, 0.12f)
        )
    }
}

@Composable
fun resolveCryndalColors(
    themeMode: String,
    materialYou: Boolean
): Pair<ColorScheme, Boolean> {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.FORCE -> true
        else -> systemDark
    }
    val context = LocalContext.current
    val scheme = if (materialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val raw = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        polishDynamicScheme(raw, isDark)
    } else {
        if (isDark) CryndalDarkColors else CryndalLightColors
    }
    return scheme to isDark
}

@Composable
fun CryndalTheme(
    themeMode: String = ThemeMode.SYSTEM,
    materialYou: Boolean = true,
    content: @Composable () -> Unit
) {
    val (scheme, _) = resolveCryndalColors(themeMode, materialYou)
    MaterialTheme(
        colorScheme = scheme,
        typography = CryndalTypography,
        shapes = CryndalShapes,
        content = content
    )
}
