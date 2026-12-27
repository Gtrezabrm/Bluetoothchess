package app.btchess

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.graphics.Color
import android.location.LocationManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.btchess.data.SavedGame
import app.btchess.match.Screen
import app.btchess.ui.BtChessTheme
import app.btchess.ui.GameScreen
import app.btchess.ui.HistoryScreen
import app.btchess.ui.HomeScreen
import app.btchess.ui.HostWaitScreen
import app.btchess.ui.JoinScreen
import app.btchess.ui.ReviewScreen

class MainActivity : AppCompatActivity() {
    private val vm: ChessViewModel by viewModels()
    private var pending: (() -> Unit)? = null

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            if (res.values.all { it }) {
                enableThenRun()
            } else {
                pending = null
                vm.notify(R.string.perm_needed)
            }
        }

    private val enableLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == RESULT_OK) {
                runPending()
            } else {
                pending = null
                vm.notify(R.string.bt_off)
            }
        }

    private fun neededPermissions(host: Boolean): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (host) {
                listOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                )
            } else {
                listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
            }
        } else if (host) {
            emptyList()
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun ensureReady(host: Boolean, action: () -> Unit) {
        pending = action
        val missing = neededPermissions(host).filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray()) else enableThenRun()
    }

    private fun enableThenRun() {
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            pending = null
            vm.notify(R.string.bt_unsupported)
        } else if (!adapter.isEnabled) {
            enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else {
            runPending()
        }
    }

    private fun runPending() {
        val p = pending
        pending = null
        p?.invoke()
    }

    override fun onStop() {
        vm.persist() // the system may end the app at any time after this
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC // volume keys control game sound
        setContent {
            BtChessTheme {
                App(
                    vm = vm,
                    onCreate = {
                        ensureReady(host = true) { vm.startHosting() }
                    },
                    onResume = { s ->
                        if (s.local) vm.resumeSaved() else ensureReady(host = s.isHost) { vm.resumeSaved() }
                    },
                    onJoin = {
                        ensureReady(host = false) {
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
                                !LocationManagerCompat.isLocationEnabled(getSystemService(LocationManager::class.java))
                            ) {
                                vm.notify(R.string.location_off)
                            }
                            vm.goJoin()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun App(
    vm: ChessViewModel,
    onCreate: () -> Unit,
    onResume: (SavedGame) -> Unit,
    onJoin: () -> Unit,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val game by vm.game.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var confirmLeave by remember { mutableStateOf(false) }

    val keepOn = ui.screen == Screen.GAME || ui.screen == Screen.HOST_WAIT
    val view = LocalView.current
    SideEffect { view.keepScreenOn = keepOn }

    ui.notice?.let { n ->
        val msg = stringResource(n)
        LaunchedEffect(n) {
            snack.showSnackbar(msg)
            vm.clearNotice()
        }
    }

    BackHandler(enabled = ui.screen != Screen.HOME) {
        if (ui.screen == Screen.REVIEW) vm.closeReview()
        else {
            val g = game
            val losesByLeaving = ui.screen == Screen.GAME && g != null && g.over == null && !g.local && g.moves.isNotEmpty()
            if (losesByLeaving) confirmLeave = true else vm.goHome()
        }
    }

    Box {
        AnimatedContent(
            targetState = ui.screen,
            transitionSpec = {
                // direction follows the order of the Screen enum: keep deeper screens later in it
                val forward = targetState.ordinal >= initialState.ordinal
                val dir = if (forward) 1 else -1
                (fadeIn(tween(260, delayMillis = 60)) + slideInHorizontally(tween(300)) { dir * it / 10 }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { -dir * it / 10 })
            },
            label = "screen",
        ) { screen ->
            when (screen) {
                Screen.HOME -> HomeScreen(
                    name = ui.name,
                    color = ui.colorPref,
                    minutes = ui.minutes,
                    inc = ui.inc,
                    onColor = vm::setColorPref,
                    onTime = vm::setTimeControl,
                    onHistory = vm::openHistory,
                    onName = vm::setName,
                    onCreate = onCreate,
                    onJoin = onJoin,
                    onLocal = vm::startLocal,
                    saved = ui.saved,
                    onResume = onResume,
                    onDiscard = vm::discardSaved,
                )
                Screen.HOST_WAIT -> HostWaitScreen(
                    hostStatus = ui.hostStatus,
                    onCancel = vm::goHome,
                )
                Screen.JOIN -> JoinScreen(
                    devices = ui.devices,
                    scanNote = ui.scanNote,
                    probingName = ui.probingName,
                    diag = ui.diag,
                    connecting = ui.connecting,
                    onRescan = vm::rescan,
                    onBack = vm::goHome,
                    onPick = vm::connectTo,
                )
                Screen.REVIEW -> review?.let { rv ->
                    ReviewScreen(
                        rv = rv,
                        whiteName = rv.whiteName.ifBlank { stringResource(R.string.white) },
                        blackName = rv.blackName.ifBlank { stringResource(R.string.black) },
                        onSelect = vm::reviewSelect,
                        onBack = vm::closeReview,
                    )
                }
                Screen.HISTORY -> HistoryScreen(ui.history, ui.name, vm::openRecord, vm::goHome)
                Screen.GAME -> game?.let { GameScreen(vm, it, ui.name, ui.sound, ui.vibrate, onHome = vm::goHome) }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.leave_title)) },
            text = { Text(stringResource(R.string.leave_body)) },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; vm.forfeit() }) { Text(stringResource(R.string.leave)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.stay)) }
            },
        )
    }
}
