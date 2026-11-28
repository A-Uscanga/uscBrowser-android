package com.uscbrowser.app.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private fun rgb(r: Int, g: Int, b: Int) = Color(r, g, b)

/**
 * A full browser theme — the same palette fields (and the same built-in values) as the desktop AppTheme /
 * AppThemeStore: accent, surface, nav bar, hover, border, text, idle text, tab strip, tab hover, address pill and the
 * two pastel bands behind the start screen. [SISTEMA] follows the Claro/Oscuro mode instead of overriding it.
 */
enum class AppThemePreset(
    val label: String,
    val dark: Boolean,
    val accent: Color, val surface: Color, val navBar: Color, val hover: Color, val border: Color,
    val text: Color, val textIdle: Color, val tabStrip: Color, val tabHover: Color, val pill: Color,
    val bandA: Color, val bandB: Color,
) {
    SISTEMA("Sistema", false, rgb(26, 115, 232), rgb(255, 255, 255), rgb(248, 249, 250), rgb(232, 234, 237), rgb(223, 225, 229),
        rgb(32, 33, 36), rgb(95, 99, 104), rgb(222, 225, 231), rgb(236, 238, 242), rgb(241, 243, 244), rgb(188, 168, 255), rgb(255, 205, 195)),
    CLARO("Claro", false, rgb(26, 115, 232), rgb(255, 255, 255), rgb(248, 249, 250), rgb(232, 234, 237), rgb(223, 225, 229),
        rgb(32, 33, 36), rgb(95, 99, 104), rgb(222, 225, 231), rgb(236, 238, 242), rgb(241, 243, 244), rgb(188, 168, 255), rgb(255, 205, 195)),
    OSCURO("Oscuro", true, rgb(90, 148, 255), rgb(32, 33, 36), rgb(41, 42, 45), rgb(60, 62, 66), rgb(63, 63, 70),
        rgb(235, 235, 235), rgb(170, 172, 176), rgb(22, 23, 26), rgb(44, 45, 49), rgb(48, 49, 52), rgb(90, 70, 230), rgb(160, 80, 200)),
    MEDIANOCHE("Medianoche", true, rgb(96, 150, 255), rgb(15, 20, 36), rgb(21, 28, 48), rgb(36, 46, 78), rgb(42, 52, 86),
        rgb(232, 236, 248), rgb(150, 162, 196), rgb(9, 13, 26), rgb(26, 34, 60), rgb(28, 36, 62), rgb(60, 90, 220), rgb(110, 70, 200)),
    OCEANO("Océano", false, rgb(0, 150, 175), rgb(244, 250, 252), rgb(232, 244, 248), rgb(210, 232, 240), rgb(200, 222, 230),
        rgb(16, 40, 52), rgb(70, 100, 115), rgb(205, 228, 236), rgb(222, 240, 246), rgb(226, 241, 246), rgb(120, 214, 226), rgb(150, 190, 255)),
    BOSQUE("Bosque", true, rgb(88, 200, 130), rgb(22, 30, 26), rgb(28, 38, 32), rgb(44, 60, 50), rgb(52, 68, 58),
        rgb(226, 240, 230), rgb(150, 176, 158), rgb(14, 20, 17), rgb(32, 44, 37), rgb(34, 46, 39), rgb(50, 140, 90), rgb(120, 170, 60)),
    ATARDECER("Atardecer", false, rgb(232, 92, 64), rgb(255, 250, 247), rgb(252, 241, 235), rgb(248, 224, 214), rgb(240, 214, 204),
        rgb(60, 36, 32), rgb(130, 96, 88), rgb(246, 222, 212), rgb(251, 236, 228), rgb(250, 233, 226), rgb(255, 170, 140), rgb(255, 120, 160)),
    VIOLETA("Violeta", true, rgb(176, 140, 255), rgb(28, 22, 40), rgb(36, 29, 52), rgb(58, 46, 84), rgb(64, 52, 92),
        rgb(238, 232, 252), rgb(168, 156, 200), rgb(18, 14, 28), rgb(44, 35, 64), rgb(46, 37, 68), rgb(130, 80, 230), rgb(210, 80, 180)),
    SYNTHWAVE("Synthwave", true, rgb(255, 60, 200), rgb(24, 12, 44), rgb(32, 16, 58), rgb(62, 32, 100), rgb(80, 40, 120),
        rgb(250, 232, 255), rgb(190, 150, 225), rgb(16, 8, 32), rgb(44, 22, 76), rgb(40, 20, 70), rgb(255, 60, 200), rgb(60, 200, 255)),
    CYBER("Cyber Neón", true, rgb(0, 229, 255), rgb(10, 14, 28), rgb(14, 20, 38), rgb(28, 40, 70), rgb(34, 50, 84),
        rgb(225, 245, 255), rgb(130, 170, 200), rgb(6, 9, 20), rgb(20, 30, 54), rgb(18, 26, 48), rgb(0, 229, 255), rgb(255, 0, 128)),
    MATRIX("Matrix", true, rgb(0, 255, 90), rgb(6, 14, 8), rgb(9, 20, 12), rgb(22, 48, 28), rgb(26, 60, 34),
        rgb(200, 255, 215), rgb(90, 160, 110), rgb(3, 8, 5), rgb(14, 32, 18), rgb(12, 28, 16), rgb(0, 255, 90), rgb(0, 120, 60)),
    SAKURA("Sakura", false, rgb(232, 100, 150), rgb(255, 247, 249), rgb(253, 236, 242), rgb(249, 218, 230), rgb(242, 206, 220),
        rgb(74, 40, 54), rgb(150, 104, 122), rgb(250, 222, 232), rgb(252, 232, 239), rgb(252, 230, 238), rgb(255, 183, 210), rgb(255, 224, 200)),
    LAVANDA("Lavanda", false, rgb(140, 100, 210), rgb(250, 247, 255), rgb(240, 234, 252), rgb(226, 216, 246), rgb(214, 202, 238),
        rgb(52, 40, 80), rgb(120, 104, 156), rgb(228, 218, 248), rgb(236, 228, 252), rgb(236, 229, 251), rgb(190, 160, 240), rgb(255, 190, 220)),
    AURORA("Aurora Boreal", true, rgb(80, 230, 180), rgb(10, 20, 32), rgb(14, 28, 42), rgb(28, 52, 72), rgb(34, 62, 84),
        rgb(225, 246, 244), rgb(130, 176, 178), rgb(6, 13, 22), rgb(20, 38, 54), rgb(18, 34, 50), rgb(60, 220, 170), rgb(110, 120, 240)),
}

/** Colors beyond Material's scheme that the desktop UI uses (tab strip, address pill, start-screen bands...). */
data class UscBrowserExtraColors(
    val adBlockOn: Color,
    val adBlockOff: Color,
    val tabStrip: Color,
    val tabHover: Color,
    val pill: Color,
    val navBar: Color,
    val textIdle: Color,
    val border: Color,
    val hover: Color,
    val bandA: Color,
    val bandB: Color,
    val dark: Boolean,
)

val LocalUscBrowserExtraColors = staticCompositionLocalOf {
    paletteExtras(AppThemePreset.CLARO)
}

private fun paletteExtras(p: AppThemePreset) = UscBrowserExtraColors(
    adBlockOn = if (p.dark) DarkAdBlockOn else LightAdBlockOn,
    adBlockOff = if (p.dark) DarkAdBlockOff else LightAdBlockOff,
    tabStrip = p.tabStrip, tabHover = p.tabHover, pill = p.pill, navBar = p.navBar, textIdle = p.textIdle,
    border = p.border, hover = p.hover, bandA = p.bandA, bandB = p.bandB, dark = p.dark,
)

@Composable
fun UscBrowserTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    preset: AppThemePreset = AppThemePreset.SISTEMA,
    content: @Composable () -> Unit,
) {
    // "Sistema" keeps following Claro/Oscuro; any named theme brings its own light/dark nature.
    val palette = if (preset == AppThemePreset.SISTEMA) {
        val dark = when (themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        if (dark) AppThemePreset.OSCURO else AppThemePreset.CLARO
    } else preset

    val onAccent = if (palette.accent.luminance() > 0.55f) Color(0xFF101114) else Color.White
    val base = if (palette.dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = palette.accent,
        onPrimary = onAccent,
        primaryContainer = palette.accent.copy(alpha = 0.22f).compositeOver(palette.surface),
        onPrimaryContainer = palette.text,
        secondaryContainer = palette.accent.copy(alpha = 0.16f).compositeOver(palette.surface),
        onSecondaryContainer = palette.text,
        background = palette.surface,
        onBackground = palette.text,
        surface = palette.surface,
        onSurface = palette.text,
        surfaceVariant = palette.navBar,
        onSurfaceVariant = palette.textIdle,
        surfaceTint = palette.accent,
        outline = palette.border,
        outlineVariant = palette.border,
        surfaceContainerLowest = palette.surface,
        surfaceContainerLow = palette.navBar,
        surfaceContainer = palette.navBar,
        surfaceContainerHigh = palette.hover,
        surfaceContainerHighest = palette.hover,
    )

    CompositionLocalProvider(LocalUscBrowserExtraColors provides paletteExtras(palette)) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
