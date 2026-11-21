package com.marcmayol.tokimichi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.Font
import tokimichi.composeapp.generated.resources.Res
import tokimichi.composeapp.generated.resources.mplus_rounded_bold
import tokimichi.composeapp.generated.resources.mplus_rounded_regular
import tokimichi.composeapp.generated.resources.zen_maru_bold
import tokimichi.composeapp.generated.resources.zen_maru_regular

/** Los colores propios de Tokimichi: tema claro «Mochi» y tema oscuro «Luna». */
data class Palette(
    val isDark: Boolean,
    val background: Color,
    val ink: Color,
    val muted: Color,
    val card: Color,
    val primary: Color,
    val onPrimary: Color,
    val soft: Color,
    val onSoft: Color,
    val line: Color,
)

private val Mochi = Palette(
    isDark = false,
    background = Color(0xFFFDF6F6),
    ink = Color(0xFF3A2A38),
    muted = Color(0xFF5F4E5D),
    card = Color(0xFFFFFFFF),
    primary = Color(0xFFFBBAC2),
    onPrimary = Color(0xFF362634),
    soft = Color(0xFFCFEFE2),
    onSoft = Color(0xFF362634),
    line = Color(0xFFF0D9DC),
)

/** El dorado de Luna. También va en el visor, que siempre es oscuro. */
internal val Gold = Color(0xFFEFCF7E)

private val Luna = Palette(
    isDark = true,
    background = Color(0xFF1B2238),
    ink = Color(0xFFF0F2F8),
    muted = Color(0xFFB7BED0),
    card = Color(0xFF262E47),
    primary = Gold,
    onPrimary = Color(0xFF181F33),
    soft = Color(0xFF343D59),
    onSoft = Color(0xFFF0F2F8),
    line = Color(0xFF323A54),
)

val LocalPalette = staticCompositionLocalOf { Mochi }

val palette: Palette
    @Composable get() = LocalPalette.current

/** Idioma de la app: el del teléfono o uno fijo. [code] es la etiqueta BCP 47; el nombre se guarda tal cual. */
enum class AppLanguage(val code: String?) {
    SYSTEM(null), ES("es"), EN("en");

    companion object {
        fun fromCode(code: String): AppLanguage = if (code.lowercase() == "es") ES else EN
        fun fromStored(name: String?): AppLanguage = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

/** Qué tema se usa: el del sistema, siempre Mochi o siempre Luna. El nombre se guarda tal cual: no renombrar. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Si con este modo toca el tema oscuro. También lo usa Android para el color de los iconos de las barras. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun TokimichiTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = mode.isDark()
    val colors = if (dark) Luna else Mochi
    val family = if (dark) {
        FontFamily(
            Font(Res.font.mplus_rounded_regular, FontWeight.Normal),
            Font(Res.font.mplus_rounded_bold, FontWeight.Bold),
        )
    } else {
        FontFamily(
            Font(Res.font.zen_maru_regular, FontWeight.Normal),
            Font(Res.font.zen_maru_bold, FontWeight.Bold),
        )
    }
    val base = TextStyle(fontFamily = family, color = colors.ink)
    // Una escala de razón ~1,2 a partir del cuerpo de 17: 15, 17, 20, 24, 32. Cada título es mayor que
    // el texto que encabeza y va en tinta, nunca en gris: en gris y pequeño parecía texto mal puesto.
    val typography = Typography(
        headlineLarge = base.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
        headlineSmall = base.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
        titleMedium = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
        titleSmall = base.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
        bodyLarge = base.copy(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = base.copy(fontSize = 15.sp, lineHeight = 21.sp),
        labelLarge = base.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
        labelMedium = base.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold),
    )
    val scheme = if (dark) {
        darkColorScheme(
            background = colors.background, surface = colors.background, onBackground = colors.ink,
            onSurface = colors.ink, primary = colors.primary, onPrimary = colors.onPrimary,
        )
    } else {
        lightColorScheme(
            background = colors.background, surface = colors.background, onBackground = colors.ink,
            onSurface = colors.ink, primary = colors.ink, onPrimary = colors.background,
        )
    }
    CompositionLocalProvider(LocalPalette provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

private fun crane(vararg points: Pair<Float, Float>) = Path().apply {
    moveTo(points[0].first, points[0].second)
    points.drop(1).forEach { (x, y) -> lineTo(x, y) }
    close()
}

// La grulla de papel, sobre un lienzo de 512: el mismo dibujo que el icono de la app.
private val craneWingBack = crane(262f to 310f, 396f to 84f, 330f to 310f)
private val craneTail = crane(300f to 372f, 456f to 214f, 348f to 306f)
private val craneNeck = crane(212f to 372f, 78f to 206f, 168f to 304f)
private val craneHead = crane(78f to 206f, 40f to 244f, 104f to 236f)
private val craneBody = crane(168f to 304f, 344f to 304f, 256f to 402f)
private val craneWingFront = crane(176f to 304f, 286f to 304f, 128f to 84f)

/** El logo de Tokimichi: una grulla. Va sobre un círculo porque a veces se apoya en una foto. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    val colors = palette
    Canvas(modifier.size(size).clip(CircleShape).background(colors.background)) { drawCrane(colors) }
}

/** La grulla en un cuadrado de [side] centrado en [middle]; la usan el logo y la tarjeta de lo que se manda. */
fun DrawScope.drawCrane(colors: Palette, side: Float = size.minDimension, middle: Offset = center) {
    // Sobre el crema, los rosas del tema oscuro quedarían lavados.
    val back = if (colors.isDark) Color(0xFFFDF6F6) else Color(0xFFFBBAC2)
    val front = if (colors.isDark) Color(0xFFFBBAC2) else Color(0xFFF59DAB)
    val shade = if (colors.isDark) Color(0xFFF28FA0) else Color(0xFFE5788B)
    val scale = side * 0.44f / 223f
    withTransform({
        translate(middle.x, middle.y)
        scale(scale, scale, Offset.Zero)
        translate(-248f, -243f)
    }) {
        val rounded = Stroke(width = 12f, join = StrokeJoin.Round)
        listOf(
            craneWingBack to back, craneTail to shade, craneNeck to shade,
            craneHead to back, craneBody to front, craneWingFront to front,
        ).forEach { (path, color) ->
            drawPath(path, color)
            drawPath(path, color, style = rounded)
        }
    }
}
