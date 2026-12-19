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

val Navy = Color(0xFF0B1F1A)
val NavyDeep = Color(0xFF07140F)
val Panel = Color(0xFF133329)
val PanelHi = Color(0xFF1B4538)
val Gold = Color(0xFFD4AF37)
val Teal = Color(0xFF2FBF9A)
val Ink = Color(0xFFF3EBD8)
val Muted = Color(0xFFA9BDB4)
val Danger = Color(0xFFFF6B6B)

val BoardLight = Color(0xFFEFE6CF)
val BoardDark = Color(0xFF2A7A62)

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

/** Kept for source compatibility; no longer used for decoration. */
val LocalOrnaments = androidx.compose.runtime.compositionLocalOf { true }

/** Quiet card edge: a 1dp gold hairline plus a faint top highlight. Never overlaps content. */
@Composable
fun Modifier.ornate(radius: androidx.compose.ui.unit.Dp = 26.dp): Modifier = this.drawWithContent {
    drawContent()
    val r = radius.toPx()
    val w = 1.dp.toPx()
    drawRoundRect(
        Gold.copy(alpha = 0.26f), Offset(w / 2, w / 2), Size(size.width - w, size.height - w),
        CornerRadius(r), style = Stroke(w),
    )
    drawLine(
        Color.White.copy(alpha = 0.06f), Offset(r, w * 1.5f), Offset(size.width - r, w * 1.5f), w,
    )
}
