package app.btchess.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import android.content.Intent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.LayoutDirection
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.ChessViewModel
import app.btchess.EndKind
import app.btchess.GameUi
import app.btchess.R
import app.btchess.bt.Peer
import app.btchess.engine.Board
import kotlin.math.abs

// ---------------------------------------------------------------- shared bits

@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Staggered entrance: fades in and rises a little, [index] x 70 ms after the screen appears. */
@Composable
fun Modifier.enter(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        a.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 36.dp.toPx()
    }
}

/** Very faint geometric (eight-point star) pattern, only in the top and bottom margins. */
@Composable
private fun Arabesque() {
    Canvas(Modifier.fillMaxSize()) {
        val tile = 72.dp.toPx()
        val h = tile * 0.30f
        val d = h * 1.4142f
        val col = Gold.copy(alpha = 0.06f)
        val st = Stroke(1.dp.toPx())
        val bands = listOf(0f to size.height * 0.15f, size.height * 0.85f to size.height)
        for ((y0, y1) in bands) {
            var y = y0
            while (y < y1) {
                var x = 0f
                while (x < size.width + tile) {
                    val cx = x + tile / 2
                    val cy = y + tile / 2
                    val sqr = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx - h, cy - h); lineTo(cx + h, cy - h); lineTo(cx + h, cy + h); lineTo(cx - h, cy + h); close()
                    }
                    val dia = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close()
                    }
                    drawPath(sqr, col, style = st)
                    drawPath(dia, col, style = st)
                    x += tile
                }
                y += tile
            }
        }
    }
}

@Composable
fun GoldDivider(modifier: Modifier = Modifier) {
    Canvas(modifier.width(150.dp).height(10.dp)) {
        val y = size.height / 2
        val c = size.width / 2
        val gap = 10.dp.toPx()
        drawLine(Gold.copy(alpha = 0.4f), Offset(0f, y), Offset(c - gap, y), 1.dp.toPx())
        drawLine(Gold.copy(alpha = 0.4f), Offset(c + gap, y), Offset(size.width, y), 1.dp.toPx())
        val d = 4.dp.toPx()
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(c, y - d); lineTo(c + d, y); lineTo(c, y + d); lineTo(c - d, y); close()
        }
        drawPath(p, Gold.copy(alpha = 0.9f))
    }
}

@Composable
fun CheckerBackdrop(animated: Boolean = false) {
    val drift = if (animated) {
        rememberInfiniteTransition(label = "aurora").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
            label = "drift",
        )
    } else {
        null
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Navy, NavyDeep)))
        val d = drift?.value ?: 0.5f // read while drawing: no recomposition per frame
        val w = size.width
        val h = size.height
        drawCircle(
            Brush.radialGradient(
                listOf(Gold.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(w * (0.15f + 0.3f * d), h * (0.12f + 0.08f * d)), radius = w * 0.8f,
            ),
            radius = w * 0.8f, center = Offset(w * (0.15f + 0.3f * d), h * (0.12f + 0.08f * d)),
        )
        drawCircle(
            Brush.radialGradient(
                listOf(Teal.copy(alpha = 0.13f), Color.Transparent),
                center = Offset(w * (0.9f - 0.3f * d), h * (0.88f - 0.1f * d)), radius = w * 0.85f,
            ),
            radius = w * 0.85f, center = Offset(w * (0.9f - 0.3f * d), h * (0.88f - 0.1f * d)),
        )
    }
    Arabesque()
}

@Composable
fun Logo(size: Int = 104) {
    val breathe by rememberInfiniteTransition(label = "logo").animateFloat(
        initialValue = 0.97f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    Box(
        Modifier
            .size(size.dp)
            .graphicsLayer {
                scaleX = breathe
                scaleY = breathe
            }
            .background(Brush.radialGradient(listOf(Gold.copy(alpha = 0.35f), Color.Transparent)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.logo),
            contentDescription = null,
            modifier = Modifier.size((size * 0.9f).dp),
        )
    }
}

// ---------------------------------------------------------------- home

@Composable
fun LanguageSwitch(modifier: Modifier = Modifier) {
    val current = LocalConfiguration.current.locales[0].language
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Panel)
            .border(1.dp, Gold.copy(alpha = 0.3f), RoundedCornerShape(50))
            .padding(3.dp),
    ) {
        listOf("fa" to "\u0641\u0627\u0631\u0633\u06CC", "en" to "English").forEach { (tag, label) ->
            val on = current == tag
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Gold else Color.Transparent)
                    .clickable(enabled = !on) {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    label,
                    color = if (on) Color(0xFF0B1F1A) else Muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun OptionRow(
    label: String,
    items: List<Pair<String, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    hint: String? = null,
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Muted, style = MaterialTheme.typography.labelMedium)
            if (hint != null) Text(hint, color = Gold, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { i, (glyph, text) ->
                val on = i == selected
                val bg by animateColorAsState(if (on) Gold.copy(alpha = 0.18f) else Navy.copy(alpha = 0.6f), tween(200), label = "bg")
                val br by animateColorAsState(if (on) Gold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.07f), tween(200), label = "br")
                val src = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .weight(1f)
                        .pressScale(src)
                        .clip(RoundedCornerShape(18.dp))
                        .background(bg)
                        .border(1.dp, br, RoundedCornerShape(18.dp))
                        .clickable(interactionSource = src, indication = null) { onSelect(i) }
                        .padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (glyph.isNotEmpty()) Text(glyph, fontSize = 18.sp, color = if (on) Gold else Muted, fontFamily = FontFamily.Default)
                    Text(
                        text,
                        fontSize = 12.sp,
                        color = if (on) Ink else Muted,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    name: String,
    color: Int,
    minutes: Int,
    inc: Int,
    onColor: (Int) -> Unit,
    onTime: (Int, Int) -> Unit,
    onName: (String) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onLocal: () -> Unit,
    onHistory: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        CheckerBackdrop(animated = true)
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { LanguageSwitch() }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.enter(0)) { Logo(76) }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.enter(1),
            )
            Spacer(Modifier.height(8.dp))
            GoldDivider(Modifier.enter(2))
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .enter(3)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .background(Panel.copy(alpha = 0.72f))
                    .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(32.dp))
                    .hairline(32.dp)
                    .padding(16.dp),
            ) {
            OutlinedTextField(
                value = name,
                onValueChange = onName,
                label = { Text(stringResource(R.string.your_name)) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Muted),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OptionRow(
                label = stringResource(R.string.color_label),
                items = listOf(
                    "\u2654" to stringResource(R.string.color_white),
                    "\u21C4" to stringResource(R.string.color_random),
                    "\u265A" to stringResource(R.string.color_black),
                ),
                selected = when (color) { 0 -> 0; 2 -> 1; else -> 2 },
                onSelect = { onColor(when (it) { 0 -> 0; 1 -> 2; else -> 1 }) },
            )
            Spacer(Modifier.height(10.dp))
            val times = listOf(0 to 0, 1 to 0, 3 to 0, 3 to 2, 5 to 0, 10 to 0, 10 to 5)
            OptionRow(
                label = stringResource(R.string.time_label),
                items = times.map { (m, i) -> "" to (if (m == 0) "\u221E" else if (i == 0) "$m" else "$m+$i") },
                selected = times.indexOf(minutes to inc).coerceAtLeast(0),
                onSelect = { onTime(times[it].first, times[it].second) },
            )
            Spacer(Modifier.height(14.dp))
            val createSrc = remember { MutableInteractionSource() }
            val joinSrc = remember { MutableInteractionSource() }
            Button(
                onClick = onCreate,
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                interactionSource = createSrc,
                modifier = Modifier.fillMaxWidth().height(58.dp).pressScale(createSrc),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.create_game), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(stringResource(R.string.create_sub), fontSize = 11.sp, modifier = Modifier.graphicsLayer { alpha = 0.75f })
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onJoin,
                border = androidx.compose.foundation.BorderStroke(1.dp, Teal.copy(alpha = 0.7f)),
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                interactionSource = joinSrc,
                modifier = Modifier.fillMaxWidth().height(54.dp).pressScale(joinSrc),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.join_game), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(stringResource(R.string.join_sub), fontSize = 11.sp, modifier = Modifier.graphicsLayer { alpha = 0.7f })
                }
            }
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onLocal, modifier = Modifier.enter(4)) { Text(stringResource(R.string.local_play)) }
                TextButton(onClick = onHistory, modifier = Modifier.enter(4)) { Text(stringResource(R.string.history_btn)) }
            }
        }
    }
}

// ---------------------------------------------------------------- host waiting

@Composable
fun HostWaitScreen(hostStatus: String, onCancel: () -> Unit) {
    val t by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    Box(Modifier.fillMaxSize()) {
        CheckerBackdrop(animated = true)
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
                hostStatus,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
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
    scanNote: String,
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
        CheckerBackdrop(animated = true)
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
            if (scanNote.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(scanNote, color = Danger, style = MaterialTheme.typography.bodySmall)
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

// ---------------------------------------------------------------- game

private fun missing(b: Board, white: Boolean): List<Int> {
    val start = intArrayOf(0, 8, 2, 2, 2, 1, 0)
    val have = IntArray(7)
    for (p in b.sq) if (p != 0 && (p > 0) == white) have[abs(p)]++
    val out = ArrayList<Int>()
    for (t in intArrayOf(Board.Q, Board.R, Board.B, Board.N, Board.P)) {
        repeat((start[t] - have[t]).coerceAtLeast(0)) { out.add(t) }
    }
    return out
}

private fun pieceValue(t: Int) = when (t) {
    Board.Q -> 9
    Board.R -> 5
    Board.B, Board.N -> 3
    else -> 1
}

@Composable
private fun ToggleChip(symbol: String, label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (on) PanelHi else Panel)
            .border(1.5.dp, if (on) Teal else MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(symbol, fontSize = 16.sp)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, color = if (on) Ink else Muted, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CapturedRow(types: List<Int>, capturedAreWhite: Boolean, lead: Int) {
    val counts = types.groupingBy { it }.eachCount()
    val chipBg = if (capturedAreWhite) PanelHi else Color(0xFFDCE4F0)
    val ink = if (capturedAreWhite) Color(0xFFFDFDFD) else Color(0xFF14161C)
    Row(
        Modifier.heightIn(min = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        counts.forEach { (t, n) ->
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).background(chipBg).padding(horizontal = 6.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(glyph(t), fontSize = 24.sp, color = ink)
                if (n > 1) Text("\u00D7$n", fontSize = 13.sp, color = ink, fontWeight = FontWeight.SemiBold)
            }
        }
        if (lead > 0) Text("+$lead", color = Teal, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun PlayerCard(
    name: String,
    white: Boolean,
    captured: List<Int>,
    lead: Int,
    active: Boolean,
    check: Boolean,
    clockMs: Long = -1,
) {
    val pulse by rememberInfiniteTransition(label = "turn").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.hairline(26.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(BoardDark)
                    .border(2.dp, if (active) Teal.copy(alpha = pulse) else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PieceGlyph(Board.K, white, 28f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                CapturedRow(captured, capturedAreWhite = !white, lead = lead)
            }
            if (check && active) {
                Text(stringResource(R.string.check), color = Danger, fontWeight = FontWeight.Bold)
            } else if (active && clockMs < 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Teal.copy(alpha = pulse)))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.turn), color = Teal, fontWeight = FontWeight.Bold)
                }
            }
            if (clockMs >= 0) {
                val secs = (clockMs + 999) / 1000
                val low = secs <= 10
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) (if (low) Danger.copy(alpha = 0.22f) else Gold.copy(alpha = 0.18f)) else PanelHi)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        "%d:%02d".format(secs / 60, secs % 60),
                        color = if (low && active) Danger else if (active) Gold else Muted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun MoveStrip(sans: List<String>) {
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

@Composable
private fun resultTitle(g: GameUi): String {
    val e = g.over ?: return ""
    return when {
        e.kind == EndKind.DISCONNECT -> stringResource(R.string.res_disconnected)
        e.whiteWins == null -> stringResource(R.string.res_draw)
        g.local -> stringResource(if (e.whiteWins == true) R.string.white_wins else R.string.black_wins)
        e.whiteWins == g.myWhite -> stringResource(R.string.res_win)
        else -> stringResource(R.string.res_loss)
    }
}

@Composable
private fun resultReason(kind: EndKind): String = stringResource(
    when (kind) {
        EndKind.CHECKMATE -> R.string.reason_checkmate
        EndKind.STALEMATE -> R.string.reason_stalemate
        EndKind.RESIGN -> R.string.reason_resign
        EndKind.AGREED -> R.string.reason_agreed
        EndKind.FIFTY -> R.string.reason_fifty
        EndKind.MATERIAL -> R.string.reason_material
        EndKind.REPETITION -> R.string.reason_repetition
        EndKind.DISCONNECT -> R.string.reason_disconnect
        EndKind.TIMEOUT -> R.string.reason_timeout
    },
)

@Composable
fun GameScreen(
    vm: ChessViewModel,
    g: GameUi,
    myName: String,
    sound: Boolean,
    vibrate: Boolean,
    onHome: () -> Unit,
) {
    var showOver by remember(g.over) { mutableStateOf(true) }
    var confirmResign by remember { mutableStateOf(false) }
    val b = g.board
    val flipped = if (g.local) g.autoFlip && !g.board.white else !g.myWhite
    val oppWhite = flipped
    val oppName = if (g.local) stringResource(if (oppWhite) R.string.white else R.string.black)
    else g.opponent.ifBlank { stringResource(R.string.opponent) }
    val meName = if (g.local) stringResource(if (oppWhite) R.string.black else R.string.white) else myName
    val check = b.inCheck()
    val over = g.over != null
    // material the opponent has captured minus what I captured (positive = opponent ahead)
    val oppLead = missing(b, !oppWhite).sumOf { pieceValue(it) } - missing(b, oppWhite).sumOf { pieceValue(it) }

    Box(Modifier.fillMaxSize()) {
        CheckerBackdrop()
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (g.local) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ToggleChip("\u21BB", stringResource(R.string.rotate), g.autoFlip, vm::toggleFlip)
                }
            }
            if (!g.local) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ToggleChip(if (sound) "\uD83D\uDD0A" else "\uD83D\uDD07", stringResource(R.string.sound), sound, vm::toggleSound)
                    Spacer(Modifier.width(8.dp))
                    ToggleChip(if (vibrate) "\uD83D\uDCF3" else "\uD83D\uDCF4", stringResource(R.string.vibration), vibrate, vm::toggleVibrate)
                }
            }
            androidx.compose.animation.AnimatedVisibility(visible = g.slowLink && !over) {
                Text(
                    stringResource(R.string.slow_link),
                    color = Gold,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Gold.copy(alpha = 0.14f))
                        .padding(vertical = 8.dp),
                )
            }
            PlayerCard(
                name = oppName, white = oppWhite, captured = missing(b, !oppWhite),
                lead = (oppLead).coerceAtLeast(0),
                active = !over && b.white == oppWhite, check = check,
                clockMs = if (g.clockMin > 0) (if (oppWhite) g.whiteMs else g.blackMs) else -1,
            )
            BoardView(g, flipped, vm::onSquare, Modifier.fillMaxWidth())
            PlayerCard(
                name = meName, white = !oppWhite, captured = missing(b, oppWhite),
                lead = (-oppLead).coerceAtLeast(0),
                active = !over && b.white != oppWhite, check = check,
                clockMs = if (g.clockMin > 0) (if (oppWhite) g.blackMs else g.whiteMs) else -1,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { MoveStrip(g.sans) }
            if (!over) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { confirmResign = true }, shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.resign)) }
                    FilledTonalButton(
                        onClick = vm::requestTakeback,
                        enabled = !g.takebackPending && g.moves.isNotEmpty(),
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.takeback), maxLines = 1, fontSize = 13.sp) }
                    if (!g.local) {
                        FilledTonalButton(
                            onClick = vm::offerDraw, enabled = !g.drawPending,
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) { Text(stringResource(R.string.offer_draw), maxLines = 1, fontSize = 13.sp) }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onHome, shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.back_home)) }
                    if (g.moves.size >= 2) {
                        FilledTonalButton(
                            onClick = vm::openReview, shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) { Text(stringResource(R.string.review_btn), maxLines = 1, fontSize = 13.sp) }
                    }
                    if (g.over?.kind != EndKind.DISCONNECT && !g.opponentGone) {
                        Button(
                            onClick = vm::rematch, enabled = !g.rematchMine,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) {
                            Text(
                                stringResource(
                                    when {
                                        g.rematchMine -> R.string.rematch_waiting
                                        g.rematchTheirs -> R.string.rematch_accept
                                        else -> R.string.rematch
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    if (g.paused) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.reconnect_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.reconnect_body))
                    Spacer(Modifier.height(14.dp))
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                }
            },
            confirmButton = { TextButton(onClick = vm::endReconnect) { Text(stringResource(R.string.end_game)) } },
        )
    }
    if (confirmResign) {
        AlertDialog(
            onDismissRequest = { confirmResign = false },
            title = { Text(stringResource(R.string.resign_title)) },
            text = { Text(stringResource(R.string.resign_body)) },
            confirmButton = {
                TextButton(onClick = { confirmResign = false; vm.resign() }) { Text(stringResource(R.string.resign)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResign = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // promotion chooser
    g.pendingPromo?.let {
        AlertDialog(
            onDismissRequest = vm::cancelPromotion,
            title = { Text(stringResource(R.string.promote_title)) },
            text = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val white = b.white
                    for (t in intArrayOf(Board.Q, Board.R, Board.B, Board.N)) {
                        Box(
                            Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(BoardDark)
                                .clickable { vm.choosePromotion(t) },
                            contentAlignment = Alignment.Center,
                        ) { PieceGlyph(t, white, 38f) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::cancelPromotion) { Text(stringResource(R.string.cancel)) } },
        )
    }

    // incoming draw offer
    if (g.drawOffered && !over) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.draw_offered_title)) },
            text = { Text(stringResource(R.string.draw_offered_body, oppName)) },
            confirmButton = { TextButton(onClick = { vm.answerDraw(true) }) { Text(stringResource(R.string.accept)) } },
            dismissButton = { TextButton(onClick = { vm.answerDraw(false) }) { Text(stringResource(R.string.decline)) } },
        )
    }

    if (g.takebackOffered > 0 && !over) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.takeback_title)) },
            text = { Text(stringResource(R.string.takeback_body, oppName)) },
            confirmButton = { TextButton(onClick = { vm.answerTakeback(true) }) { Text(stringResource(R.string.accept)) } },
            dismissButton = { TextButton(onClick = { vm.answerTakeback(false) }) { Text(stringResource(R.string.decline)) } },
        )
    }

    // game over
    val end = g.over
    if (end != null && showOver) {
        AlertDialog(
            onDismissRequest = { showOver = false },
            title = { Text(resultTitle(g), fontWeight = FontWeight.Bold) },
            text = { Text(resultReason(end.kind)) },
            confirmButton = {
                if (end.kind != EndKind.DISCONNECT && !g.opponentGone) {
                    TextButton(onClick = { showOver = false; vm.rematch() }, enabled = !g.rematchMine) {
                        Text(stringResource(R.string.rematch))
                    }
                } else {
                    TextButton(onClick = onHome) { Text(stringResource(R.string.back_home)) }
                }
            },
            dismissButton = { TextButton(onClick = { showOver = false }) { Text(stringResource(R.string.view_board)) } },
        )
    }
}
