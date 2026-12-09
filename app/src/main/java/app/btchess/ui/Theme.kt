package app.btchess.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Navy = Color(0xFF0D1321)
val NavyDeep = Color(0xFF0A0F1B)
val Panel = Color(0xFF172036)
val PanelHi = Color(0xFF222F4E)
val Gold = Color(0xFFF0B968)
val Teal = Color(0xFF55D6C2)
val Ink = Color(0xFFE8ECF4)
val Muted = Color(0xFF8D98B3)
val Danger = Color(0xFFFF6B6B)

val BoardLight = Color(0xFFCBD7EA)
val BoardDark = Color(0xFF5C7AA8)

private val Scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF2A1B00),
    secondary = Teal,
    onSecondary = Color(0xFF00201B),
    background = Navy,
    onBackground = Ink,
    surface = Panel,
    onSurface = Ink,
    surfaceVariant = PanelHi,
    onSurfaceVariant = Muted,
    error = Danger,
    outline = Color(0xFF5E6B94),
    secondaryContainer = PanelHi,
    onSecondaryContainer = Ink,
)

@Composable
fun BtChessTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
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
