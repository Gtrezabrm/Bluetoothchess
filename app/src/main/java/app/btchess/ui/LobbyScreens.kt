package app.btchess.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import android.content.Intent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.R
import app.btchess.bt.Peer

@Composable
fun HostWaitScreen(@StringRes hostStatus: Int?, onCancel: () -> Unit) {
    val t by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    Box(Modifier.fillMaxSize()) {
        AppBackdrop(animated = true)
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 0..2) {
                        val ph = (t + i / 3f) % 1f
                        drawCircle(
                            color = Gold.copy(alpha = (1f - ph) * 0.55f),
                            radius = size.minDimension / 2f * (0.35f + 0.65f * ph),
                            style = Stroke(width = 3.dp.toPx()),
                        )
                    }
                }
                Logo(96)
            }
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.waiting_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.waiting_body),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                hostStatus?.let { stringResource(it) }.orEmpty(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(22.dp)) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

// ---------------------------------------------------------------- join

@Composable
private fun SignalBars(rssi: Int) {
    val level = when {
        rssi > -62 -> 4
        rssi > -72 -> 3
        rssi > -82 -> 2
        else -> 1
    }
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) {
            Box(
                Modifier
                    .width(5.dp)
                    .height((5 + i * 4).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= level) Teal else PanelHi),
            )
        }
    }
}

@Composable
fun JoinScreen(
    devices: List<Peer>,
    @StringRes scanNote: Int?,
    probingName: String,
    diag: List<String>,
    connecting: Boolean,
    onRescan: () -> Unit,
    onBack: () -> Unit,
    onPick: (Peer) -> Unit,
) {
    var showDiag by remember { mutableStateOf(false) }
    val t by rememberInfiniteTransition(label = "radar").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    Box(Modifier.fillMaxSize()) {
        AppBackdrop(animated = true)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onRescan, enabled = !connecting) { Text(stringResource(R.string.rescan)) }
            }
            Text(
                stringResource(R.string.join_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.join_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(if (devices.isEmpty()) 220.dp else 96.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 0..2) {
                        val ph = (t + i / 3f) % 1f
                        drawCircle(
                            color = Teal.copy(alpha = (1f - ph) * 0.5f),
                            radius = size.minDimension / 2f * (0.3f + 0.7f * ph),
                            style = Stroke(width = 2.5.dp.toPx()),
                        )
                    }
                }
                Logo(if (devices.isEmpty()) 64 else 44)
            }
            Text(
                if (devices.isEmpty()) stringResource(R.string.scanning) else stringResource(R.string.nearby_found, devices.size),
                color = Teal,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            if (scanNote != null) {
                Spacer(Modifier.height(6.dp))
                Text(stringResource(scanNote), color = Danger, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f)) {
                if (devices.isEmpty()) {
                    Text(
                        stringResource(R.string.no_devices),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(devices, key = { it.address }) { p ->
                            Surface(
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .hairline(26.dp)
                                    .clip(RoundedCornerShape(26.dp))
                                    .clickable(enabled = !connecting) { onPick(p) },
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.size(48.dp).clip(CircleShape).background(Gold.copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            p.name.firstOrNull()?.toString().orEmpty().uppercase(),
                                            color = Gold,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp,
                                        )
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            p.name,
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            stringResource(R.string.waiting_player),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    SignalBars(p.rssi)
                                    Spacer(Modifier.width(14.dp))
                                    FilledTonalButton(
                                        onClick = { onPick(p) },
                                        enabled = !connecting,
                                        shape = RoundedCornerShape(18.dp),
                                    ) { Text(stringResource(R.string.join_btn)) }
                                }
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { showDiag = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.report), style = MaterialTheme.typography.labelSmall)
            }
        }
        if (connecting) {
            Box(
                Modifier.fillMaxSize().background(Color(0xCC000000)).clickable(enabled = false) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.connecting), fontWeight = FontWeight.SemiBold, color = Ink)
                    if (probingName.isNotEmpty()) Text(probingName, color = Muted)
                }
            }
        }
    }
    if (showDiag) {
        val text = diag.joinToString("\n")
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = { showDiag = false },
            title = { Text(stringResource(R.string.report)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(text, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                            null,
                        ),
                    )
                }) { Text(stringResource(R.string.share)) }
            },
            dismissButton = { TextButton(onClick = { showDiag = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}
