package app.btchess.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.btchess.R
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp

val Navy = Color(0xFF0A1F1C)
val NavyDeep = Color(0xFF061411)
val Panel = Color(0xFF10302A)
val PanelHi = Color(0xFF184138)
val Gold = Color(0xFFD4AF37)
val Teal = Color(0xFF3CC8B0)
val Ink = Color(0xFFF3EEDC)
val Muted = Color(0xFF8FA8A0)
val Danger = Color(0xFFFF6B6B)

val BoardLight = Color(0xFFEFE6CF)
val BoardDark = Color(0xFF1F6B5C)

private val Scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF08201C),
    secondary = Teal,
    onSecondary = Color(0xFF00201B),
    background = Navy,
    onBackground = Ink,
    surface = Panel,
    onSurface = Ink,
    surfaceVariant = PanelHi,
    onSurfaceVariant = Muted,
    error = Danger,
    outline = Color(0xFF3C5A52),
    secondaryContainer = PanelHi,
    onSecondaryContainer = Ink,
)

val Vazir = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private fun Typography.withFont(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f), headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f), bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f),
)

@Composable
fun BtChessTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        typography = Typography().withFont(Vazir),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(14.dp),
            small = RoundedCornerShape(18.dp),
            medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(32.dp),
            extraLarge = RoundedCornerShape(40.dp),
        ),
        content = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                content = content,
            )
        },
    )
}

/** Decorative Persian-style frames. Can be switched off in the app (Home screen) to get the plain look back. */
val LocalOrnaments = androidx.compose.runtime.compositionLocalOf { true }

@Composable
fun Modifier.ornate(radius: androidx.compose.ui.unit.Dp = 26.dp): Modifier {
    if (!LocalOrnaments.current) return this
    return this.drawWithContent {
        drawContent()
        val r = radius.toPx()
        val inset = 5.dp.toPx()
        val line = Gold.copy(alpha = 0.30f)
        drawRoundRect(
            line, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset),
            CornerRadius(r - inset), style = Stroke(1.dp.toPx()),
        )
        val d = 3.5.dp.toPx()
        val gap = 6.dp.toPx()
        val mid = 14.dp.toPx()
        val far = 25.dp.toPx()
        val off = inset + 13.dp.toPx()
        fun corner(ox: Float, oy: Float, sx: Float, sy: Float) {
            val diamond = Path().apply {
                moveTo(ox, oy - d); lineTo(ox + d, oy); lineTo(ox, oy + d); lineTo(ox - d, oy); close()
            }
            drawPath(diamond, Gold.copy(alpha = 0.85f))
            val curlX = Path().apply {
                moveTo(ox + sx * gap, oy)
                quadraticBezierTo(ox + sx * mid, oy - sy * gap, ox + sx * far, oy)
            }
            val curlY = Path().apply {
                moveTo(ox, oy + sy * gap)
                quadraticBezierTo(ox - sx * gap, oy + sy * mid, ox, oy + sy * far)
            }
            val st = Stroke(1.dp.toPx())
            drawPath(curlX, Gold.copy(alpha = 0.6f), style = st)
            drawPath(curlY, Gold.copy(alpha = 0.6f), style = st)
            drawCircle(Gold.copy(alpha = 0.7f), 1.5.dp.toPx(), Offset(ox + sx * (far + 2.dp.toPx()), oy))
            drawCircle(Gold.copy(alpha = 0.7f), 1.5.dp.toPx(), Offset(ox, oy + sy * (far + 2.dp.toPx())))
        }
        corner(off, off, 1f, 1f)
        corner(size.width - off, off, -1f, 1f)
        corner(off, size.height - off, 1f, -1f)
        corner(size.width - off, size.height - off, -1f, -1f)
    }
}
