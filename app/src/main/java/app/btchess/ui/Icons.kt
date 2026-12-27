package app.btchess.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

internal enum class ChipIcon { SOUND, VIBRATION, ROTATE }

/** Line icons in the app's own stroke, instead of emoji that differ from phone to phone. */
@Composable
internal fun Icon(icon: ChipIcon, on: Boolean, tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.width / 18f
        val line = Stroke(1.6f * u, cap = StrokeCap.Round)
        fun at(x: Float, y: Float) = Offset(x * u, y * u)
        fun arc(cx: Float, cy: Float, r: Float, from: Float, sweep: Float) =
            drawArc(tint, from, sweep, false, at(cx - r, cy - r), Size(2 * r * u, 2 * r * u), style = line)
        when (icon) {
            ChipIcon.SOUND -> {
                val cone = Path().apply {
                    moveTo(2 * u, 7 * u); lineTo(5 * u, 7 * u); lineTo(9 * u, 3 * u); lineTo(9 * u, 15 * u)
                    lineTo(5 * u, 11 * u); lineTo(2 * u, 11 * u); close()
                }
                drawPath(cone, tint, style = line)
                if (on) {
                    arc(9f, 9f, 3.5f, -45f, 90f)
                    arc(9f, 9f, 6.5f, -45f, 90f)
                }
            }
            ChipIcon.VIBRATION -> {
                drawRoundRect(tint, at(6f, 2f), Size(6 * u, 14 * u), CornerRadius(1.5f * u), style = line)
                if (on) for (x in floatArrayOf(2.5f, 15.5f)) drawLine(tint, at(x, 6f), at(x, 12f), 1.6f * u, StrokeCap.Round)
            }
            ChipIcon.ROTATE -> {
                arc(9f, 9f, 6f, -60f, 300f)
                drawLine(tint, at(12f, 3.8f), at(12.6f, 1f), 1.6f * u, StrokeCap.Round)
                drawLine(tint, at(12f, 3.8f), at(14.8f, 4.6f), 1.6f * u, StrokeCap.Round)
            }
        }
        if (!on && icon != ChipIcon.ROTATE) drawLine(tint, at(2f, 16f), at(16f, 2f), 1.6f * u, StrokeCap.Round)
    }
}
