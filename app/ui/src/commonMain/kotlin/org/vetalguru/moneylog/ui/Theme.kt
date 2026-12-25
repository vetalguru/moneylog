package org.vetalguru.moneylog.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/** Blue is mine, orange is the family's, everywhere. */
@Immutable
data class Palette(
    val background: Color,
    val card: Color,
    val ink: Color,
    val mute: Color,
    val line: Color,
    val onInk: Color,
    val mineText: Color,
    val sharedText: Color,
    val mineSoft: Color,
    val sharedSoft: Color,
    val bad: Color,
) {
    val mine = Color(0xFF2443C9)
    val shared = Color(0xFFB8400A)
}

private val Light = Palette(
    background = Color(0xFFF2F3F0),
    card = Color.White,
    ink = Color(0xFF141A18),
    mute = Color(0xFF5A6460),
    line = Color(0xFFDFE2DD),
    onInk = Color.White,
    mineText = Color(0xFF2443C9),
    sharedText = Color(0xFFA83A08),
    mineSoft = Color(0xFFE6EAFF),
    sharedSoft = Color(0xFFFFE9DD),
    bad = Color(0xFFB3142D),
)

private val Dark = Palette(
    background = Color(0xFF111413),
    card = Color(0xFF1C211F),
    ink = Color(0xFFEEF1EE),
    mute = Color(0xFFA5AFAA),
    line = Color(0xFF303734),
    onInk = Color(0xFF111413),
    mineText = Color(0xFF9DB0FF),
    sharedText = Color(0xFFFFAB7D),
    mineSoft = Color(0xFF222C55),
    sharedSoft = Color(0xFF4A2413),
    bad = Color(0xFFFF8A99),
)

val LocalPalette = staticCompositionLocalOf { Light }

/** [choice] is `light`, `dark` or null for the system's. */
@Composable
fun MoneylogTheme(choice: String?, content: @Composable () -> Unit) {
    val dark = when (choice) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val p = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = p.ink,
        onPrimary = p.onInk,
        background = p.background,
        surface = p.card,
        onSurface = p.ink,
        onBackground = p.ink,
    )
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            LocalPalette provides p,
            LocalTextStyle provides TextStyle(color = p.ink, fontSize = 15.sp, lineHeight = 20.sp),
            content = content,
        )
    }
}
