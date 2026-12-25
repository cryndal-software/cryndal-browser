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
    const val CHROME = "chrome"
    const val EDGE = "edge"
    const val SATA = "sata"
    const val AMOLED = "amoled"
    const val BLUE = "blue"
    const val RED = "red"
    const val ORANGE = "orange"
    const val GREEN = "green"
    const val PURPLE = "purple"
}

data class ThemePresetItem(
    val id: String,
    val nameBn: String,
    val nameEn: String,
    val previewColor: Color,
    val previewBgColor: Color,
    val isDarkPreset: Boolean
)

val AvailableThemePresets = listOf(
    ThemePresetItem(ThemeMode.CHROME, "ক্রোম — সাদা", "Chrome (White)", Color(0xFF1A73E8), Color(0xFFFFFFFF), false),
    ThemePresetItem(ThemeMode.EDGE, "এজ — সাদা", "Edge (White)", Color(0xFF0078D4), Color(0xFFFBFBFD), false),
    ThemePresetItem(ThemeMode.SATA, "সাদা — খাঁটি সাদা", "Pure White", Color(0xFF18181B), Color(0xFFFFFFFF), false),
    ThemePresetItem(ThemeMode.AMOLED, "অ্যামোলেড ব্ল্যাক", "AMOLED Black", Color(0xFF38BDF8), Color(0xFF000000), true),
    ThemePresetItem(ThemeMode.DARK, "ক্লাসিক ডার্ক", "Classic Dark", Color(0xFF6BA6FF), Color(0xFF0B0F17), true),
    ThemePresetItem(ThemeMode.BLUE, "নীল", "Blue", Color(0xFF0284C7), Color(0xFFF0F6FF), false),
    ThemePresetItem(ThemeMode.RED, "লাল", "Red", Color(0xFFDC2626), Color(0xFFFFECEE), false),
    ThemePresetItem(ThemeMode.ORANGE, "কমলা", "Orange", Color(0xFFEA580C), Color(0xFFFFEEDD), false),
    ThemePresetItem(ThemeMode.GREEN, "সবুজ", "Green", Color(0xFF059669), Color(0xFFE7F9F0), false),
    ThemePresetItem(ThemeMode.PURPLE, "বেগুনী", "Purple", Color(0xFF7C3AED), Color(0xFFF3EDFF), false)
)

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
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF94A3B8),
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

val ChromeLightColors = lightColorScheme(
    primary = Color(0xFF1A73E8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD2E3FC),
    onPrimaryContainer = Color(0xFF0D47A1),
    secondary = Color(0xFF188038),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEEAD6),
    onSecondaryContainer = Color(0xFF0D652D),
    tertiary = Color(0xFFD93025),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFCE8E6),
    onTertiaryContainer = Color(0xFFC5221F),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF202124),
    surface = Color(0xFFF1F3F4),
    onSurface = Color(0xFF202124),
    surfaceVariant = Color(0xFFE8EAED),
    onSurfaceVariant = Color(0xFF5F6368),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F9FA),
    surfaceContainer = Color(0xFFF1F3F4),
    surfaceContainerHigh = Color(0xFFE8EAED),
    surfaceContainerHighest = Color(0xFFDADCE0),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF94A3B8)
)

val ChromeDarkColors = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF002B6B),
    primaryContainer = Color(0xFF174EA6),
    onPrimaryContainer = Color(0xFFD2E3FC),
    secondary = Color(0xFF81C995),
    onSecondary = Color(0xFF003919),
    secondaryContainer = Color(0xFF0D652D),
    onSecondaryContainer = Color(0xFFCEEAD6),
    tertiary = Color(0xFFF28B82),
    onTertiary = Color(0xFF601410),
    background = Color(0xFF202124),
    onBackground = Color(0xFFE8EAED),
    surface = Color(0xFF292A2D),
    onSurface = Color(0xFFE8EAED),
    surfaceVariant = Color(0xFF35363A),
    onSurfaceVariant = Color(0xFF9AA0A6),
    surfaceContainerLowest = Color(0xFF181A1B),
    surfaceContainerLow = Color(0xFF242629),
    surfaceContainer = Color(0xFF292A2D),
    surfaceContainerHigh = Color(0xFF35363A),
    surfaceContainerHighest = Color(0xFF3C4043),
    outline = Color(0xFF5F6368),
    outlineVariant = Color(0xFF3C4043)
)

val EdgeLightColors = lightColorScheme(
    primary = Color(0xFF0078D4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCE4F7),
    onPrimaryContainer = Color(0xFF002B52),
    secondary = Color(0xFF008272),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD0F0EC),
    onSecondaryContainer = Color(0xFF003831),
    tertiary = Color(0xFF4F52B2),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFBFBFD),
    onBackground = Color(0xFF18181B),
    surface = Color(0xFFF3F3F7),
    onSurface = Color(0xFF18181B),
    surfaceVariant = Color(0xFFE7E7ED),
    onSurfaceVariant = Color(0xFF5C5C66),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F8FA),
    surfaceContainer = Color(0xFFF0F0F5),
    surfaceContainerHigh = Color(0xFFE5E5EB),
    surfaceContainerHighest = Color(0xFFDCDCE3),
    outline = Color(0xFF8A8A99),
    outlineVariant = Color(0xFFD1D1DB)
)

val EdgeDarkColors = darkColorScheme(
    primary = Color(0xFF4DA2FF),
    onPrimary = Color(0xFF002952),
    primaryContainer = Color(0xFF004578),
    onPrimaryContainer = Color(0xFFCCE4F7),
    secondary = Color(0xFF40E0D0),
    onSecondary = Color(0xFF003831),
    background = Color(0xFF1F1F24),
    onBackground = Color(0xFFF1F1F5),
    surface = Color(0xFF282830),
    onSurface = Color(0xFFF1F1F5),
    surfaceVariant = Color(0xFF33333D),
    onSurfaceVariant = Color(0xFFA1A1AD),
    surfaceContainerLowest = Color(0xFF151518),
    surfaceContainerLow = Color(0xFF23232A),
    surfaceContainer = Color(0xFF282830),
    surfaceContainerHigh = Color(0xFF32323D),
    surfaceContainerHighest = Color(0xFF3D3D4A),
    outline = Color(0xFF6B6B78),
    outlineVariant = Color(0xFF383845)
)

val SataLightColors = lightColorScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4E4E7),
    onPrimaryContainer = Color(0xFF09090B),
    secondary = Color(0xFF27272A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF4F4F5),
    onSecondaryContainer = Color(0xFF18181B),
    tertiary = Color(0xFF3F3F46),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF09090B),
    surface = Color(0xFFFAFAFA),
    onSurface = Color(0xFF09090B),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF52525B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFCFCFD),
    surfaceContainer = Color(0xFFF4F4F6),
    surfaceContainerHigh = Color(0xFFEAEBED),
    surfaceContainerHighest = Color(0xFFE0E1E4),
    outline = Color(0xFF71717A),
    outlineVariant = Color(0xFFCBD5E1)
)

val SataDarkColors = darkColorScheme(
    primary = Color(0xFFF4F4F5),
    onPrimary = Color(0xFF18181B),
    primaryContainer = Color(0xFF3F3F46),
    onPrimaryContainer = Color(0xFFFAFAFA),
    secondary = Color(0xFFA1A1AA),
    onSecondary = Color(0xFF18181B),
    background = Color(0xFF09090B),
    onBackground = Color(0xFFFAFAFA),
    surface = Color(0xFF121215),
    onSurface = Color(0xFFFAFAFA),
    surfaceVariant = Color(0xFF27272A),
    onSurfaceVariant = Color(0xFFA1A1AA),
    surfaceContainerLowest = Color(0xFF050506),
    surfaceContainerLow = Color(0xFF18181B),
    surfaceContainer = Color(0xFF202024),
    surfaceContainerHigh = Color(0xFF27272A),
    surfaceContainerHighest = Color(0xFF323238),
    outline = Color(0xFF71717A),
    outlineVariant = Color(0xFF27272A)
)

val AmoledDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF001E2E),
    primaryContainer = Color(0xFF0369A1),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF022C22),
    secondaryContainer = Color(0xFF065F46),
    onSecondaryContainer = Color(0xFFD1FAE5),
    tertiary = Color(0xFFA78BFA),
    onTertiary = Color(0xFF2E1065),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF121212),
    onSurfaceVariant = Color(0xFFA3A3A3),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF060606),
    surfaceContainer = Color(0xFF0C0C0C),
    surfaceContainerHigh = Color(0xFF141414),
    surfaceContainerHighest = Color(0xFF1E1E1E),
    outline = Color(0xFF525252),
    outlineVariant = Color(0xFF262626)
)

val BlueLightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0369A1),
    secondary = Color(0xFF0284C7),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF0F6FF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F9FF),
    surfaceContainer = Color(0xFFEBF3FF),
    surfaceContainerHigh = Color(0xFFDFEDFF),
    surfaceContainerHighest = Color(0xFFD2E4FA),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFCBD5E1)
)

val BlueDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF002B47),
    primaryContainer = Color(0xFF0369A1),
    onPrimaryContainer = Color(0xFFE0F2FE),
    background = Color(0xFF071324),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0E1E36),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E2E48),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF040C17),
    surfaceContainerLow = Color(0xFF0A182C),
    surfaceContainer = Color(0xFF11223D),
    surfaceContainerHigh = Color(0xFF182D4E),
    surfaceContainerHighest = Color(0xFF213A63),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF1E2E48)
)

val RedLightColors = lightColorScheme(
    primary = Color(0xFFDC2626),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE4E6),
    onPrimaryContainer = Color(0xFF9F1239),
    secondary = Color(0xFFE11D48),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFFF7F7),
    onBackground = Color(0xFF1F0D0F),
    surface = Color(0xFFFFECEE),
    onSurface = Color(0xFF1F0D0F),
    surfaceVariant = Color(0xFFFCE7E7),
    onSurfaceVariant = Color(0xFF6B4547),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1F2),
    surfaceContainer = Color(0xFFFFE6E8),
    surfaceContainerHigh = Color(0xFFFFDCDE),
    surfaceContainerHighest = Color(0xFFFFD0D3),
    outline = Color(0xFFA67C7E),
    outlineVariant = Color(0xFFF3D2D4)
)

val RedDarkColors = darkColorScheme(
    primary = Color(0xFFF87171),
    onPrimary = Color(0xFF4C0519),
    primaryContainer = Color(0xFF991B1B),
    onPrimaryContainer = Color(0xFFFFE4E6),
    background = Color(0xFF1A080A),
    onBackground = Color(0xFFFEE2E2),
    surface = Color(0xFF290E12),
    onSurface = Color(0xFFFEE2E2),
    surfaceVariant = Color(0xFF3D161B),
    onSurfaceVariant = Color(0xFFA67C7E),
    surfaceContainerLowest = Color(0xFF100406),
    surfaceContainerLow = Color(0xFF200B0E),
    surfaceContainer = Color(0xFF2E1015),
    surfaceContainerHigh = Color(0xFF3B161D),
    surfaceContainerHighest = Color(0xFF4D1E26),
    outline = Color(0xFF6B4547),
    outlineVariant = Color(0xFF38151A)
)

val OrangeLightColors = lightColorScheme(
    primary = Color(0xFFEA580C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFEDD5),
    onPrimaryContainer = Color(0xFF9A3412),
    secondary = Color(0xFFD97706),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFFF9F5),
    onBackground = Color(0xFF1F1206),
    surface = Color(0xFFFFEFE5),
    onSurface = Color(0xFF1F1206),
    surfaceVariant = Color(0xFFFCE9DB),
    onSurfaceVariant = Color(0xFF6E5445),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF5ED),
    surfaceContainer = Color(0xFFFFEADE),
    surfaceContainerHigh = Color(0xFFFFE0CE),
    surfaceContainerHighest = Color(0xFFFFD3BC),
    outline = Color(0xFFA58B79),
    outlineVariant = Color(0xFFF2D9C7)
)

val OrangeDarkColors = darkColorScheme(
    primary = Color(0xFFFB923C),
    onPrimary = Color(0xFF431407),
    primaryContainer = Color(0xFF9A3412),
    onPrimaryContainer = Color(0xFFFFEDD5),
    background = Color(0xFF1A0E05),
    onBackground = Color(0xFFFFEDD5),
    surface = Color(0xFF29170A),
    onSurface = Color(0xFFFFEDD5),
    surfaceVariant = Color(0xFF3D2311),
    onSurfaceVariant = Color(0xFFA58B79),
    surfaceContainerLowest = Color(0xFF100802),
    surfaceContainerLow = Color(0xFF201207),
    surfaceContainer = Color(0xFF2E1B0B),
    surfaceContainerHigh = Color(0xFF3B2310),
    surfaceContainerHighest = Color(0xFF4D2F17),
    outline = Color(0xFF6E5445),
    outlineVariant = Color(0xFF38200F)
)

val GreenLightColors = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF065F46),
    secondary = Color(0xFF0D9488),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF6FDF9),
    onBackground = Color(0xFF061A13),
    surface = Color(0xFFE7F9F0),
    onSurface = Color(0xFF061A13),
    surfaceVariant = Color(0xFFDCF4E8),
    onSurfaceVariant = Color(0xFF436555),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0FBF5),
    surfaceContainer = Color(0xFFE2F7ED),
    surfaceContainerHigh = Color(0xFFD4F3E2),
    surfaceContainerHighest = Color(0xFFC3EDD5),
    outline = Color(0xFF759C8A),
    outlineVariant = Color(0xFFC5E9D7)
)

val GreenDarkColors = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF065F46),
    onPrimaryContainer = Color(0xFFD1FAE5),
    background = Color(0xFF061811),
    onBackground = Color(0xFFD1FAE5),
    surface = Color(0xFF0C241B),
    onSurface = Color(0xFFD1FAE5),
    surfaceVariant = Color(0xFF153629),
    onSurfaceVariant = Color(0xFF759C8A),
    surfaceContainerLowest = Color(0xFF030D09),
    surfaceContainerLow = Color(0xFF091F17),
    surfaceContainer = Color(0xFF0E2C20),
    surfaceContainerHigh = Color(0xFF15382B),
    surfaceContainerHighest = Color(0xFF1E4939),
    outline = Color(0xFF436555),
    outlineVariant = Color(0xFF133226)
)

val PurpleLightColors = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF5B21B6),
    secondary = Color(0xFF9333EA),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFAF7FF),
    onBackground = Color(0xFF150A26),
    surface = Color(0xFFF3EDFF),
    onSurface = Color(0xFF150A26),
    surfaceVariant = Color(0xFFEBE2FC),
    onSurfaceVariant = Color(0xFF5A4D73),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F2FF),
    surfaceContainer = Color(0xFFEFE6FF),
    surfaceContainerHigh = Color(0xFFE5D7FE),
    surfaceContainerHighest = Color(0xFFD8C4FD),
    outline = Color(0xFF8B7AA8),
    outlineVariant = Color(0xFFDCD0F7)
)

val PurpleDarkColors = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF2E1065),
    primaryContainer = Color(0xFF5B21B6),
    onPrimaryContainer = Color(0xFFEDE9FE),
    background = Color(0xFF140824),
    onBackground = Color(0xFFEDE9FE),
    surface = Color(0xFF1E0E36),
    onSurface = Color(0xFFEDE9FE),
    surfaceVariant = Color(0xFF2F1750),
    onSurfaceVariant = Color(0xFF8B7AA8),
    surfaceContainerLowest = Color(0xFF0B0414),
    surfaceContainerLow = Color(0xFF180B2B),
    surfaceContainer = Color(0xFF23113D),
    surfaceContainerHigh = Color(0xFF2C164C),
    surfaceContainerHighest = Color(0xFF3B1E63),
    outline = Color(0xFF5A4D73),
    outlineVariant = Color(0xFF271343)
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
        ThemeMode.CHROME, ThemeMode.EDGE, ThemeMode.SATA, ThemeMode.LIGHT -> false
        ThemeMode.AMOLED, ThemeMode.DARK, ThemeMode.FORCE -> true
        ThemeMode.BLUE, ThemeMode.RED, ThemeMode.ORANGE, ThemeMode.GREEN, ThemeMode.PURPLE -> systemDark
        else -> systemDark
    }
    val context = LocalContext.current
    val scheme = if (materialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val raw = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        polishDynamicScheme(raw, isDark)
    } else {
        when (themeMode) {
            ThemeMode.CHROME -> if (isDark) ChromeDarkColors else ChromeLightColors
            ThemeMode.EDGE -> if (isDark) EdgeDarkColors else EdgeLightColors
            ThemeMode.SATA -> if (isDark) SataDarkColors else SataLightColors
            ThemeMode.AMOLED -> AmoledDarkColors
            ThemeMode.DARK -> CryndalDarkColors
            ThemeMode.BLUE -> if (isDark) BlueDarkColors else BlueLightColors
            ThemeMode.RED -> if (isDark) RedDarkColors else RedLightColors
            ThemeMode.ORANGE -> if (isDark) OrangeDarkColors else OrangeLightColors
            ThemeMode.GREEN -> if (isDark) GreenDarkColors else GreenLightColors
            ThemeMode.PURPLE -> if (isDark) PurpleDarkColors else PurpleLightColors
            ThemeMode.LIGHT -> CryndalLightColors
            ThemeMode.FORCE -> CryndalDarkColors
            else -> if (isDark) CryndalDarkColors else CryndalLightColors
        }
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
