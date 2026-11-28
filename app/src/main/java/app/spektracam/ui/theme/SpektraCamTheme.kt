// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CamColors {
    val Obsidian = Color(0xFF0C0C0E)
    val ChassisDark = Color(0xFF151518)
    val ChassisMetal = Color(0xFF232328)
    val ChassisBorder = Color(0xFF34343B)
    val Leatherette = Color(0xFF111113)
    val LeicaRed = Color(0xFFE03E2D)
    val KodakAmber = Color(0xFFF2B705)
    val LcdOrange = Color(0xFFFF7A26)
    val PaperIvory = Color(0xFFECE8DF)
    val SilverMuted = Color(0xFF9A9CA6)
    val FujiGreen = Color(0xFF2FA86E)
}

private val DarkScheme = darkColorScheme(
    primary = CamColors.LeicaRed,
    secondary = CamColors.KodakAmber,
    tertiary = CamColors.FujiGreen,
    background = CamColors.Obsidian,
    surface = CamColors.ChassisDark,
    surfaceVariant = CamColors.ChassisMetal,
    onPrimary = Color.White,
    onBackground = CamColors.PaperIvory,
    onSurface = CamColors.PaperIvory,
    onSurfaceVariant = CamColors.SilverMuted,
    outline = CamColors.ChassisBorder
)

@Composable
fun SpektraCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
