package app.btchess.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.R

@Composable
internal fun ToggleChip(icon: ChipIcon, label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (on) PanelHi else Panel)
            .border(1.5.dp, if (on) Teal else MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp))
            .toggleable(value = on, role = Role.Switch, onValueChange = { onClick() })
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, on, if (on) Teal else Muted)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, color = if (on) Ink else Muted, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun MoveStrip(sans: List<String>) {
    val pairs = sans.chunked(2)
    val state = rememberLazyListState()
    LaunchedEffect(pairs.size) { if (pairs.isNotEmpty()) state.animateScrollToItem(pairs.size - 1) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
        if (pairs.isEmpty()) {
            Text(
                stringResource(R.string.moves_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            LazyRow(
                state = state,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(pairs.size) { i ->
                    Text(
                        "${i + 1}. " + pairs[i].joinToString(" "),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (i == pairs.size - 1) FontWeight.Bold else FontWeight.Normal,
                        color = if (i == pairs.size - 1) Gold else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
