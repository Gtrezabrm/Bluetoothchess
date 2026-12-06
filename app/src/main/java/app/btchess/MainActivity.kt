package app.btchess

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.btchess.ui.BtChessTheme
import app.btchess.ui.GameScreen
import app.btchess.ui.HomeScreen
import app.btchess.ui.HostWaitScreen
import app.btchess.ui.JoinScreen

class MainActivity : ComponentActivity() {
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

    private val discoverableLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    private fun neededPermissions(): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun ensureReady(action: () -> Unit) {
        pending = action
        val missing = neededPermissions().filter {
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BtChessTheme {
                App(
                    vm = vm,
                    onCreate = {
                        ensureReady {
                            discoverableLauncher.launch(
                                Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300),
                            )
                            vm.startHosting()
                        }
                    },
                    onJoin = { ensureReady { vm.goJoin() } },
                )
            }
        }
    }
}

@Composable
private fun App(vm: ChessViewModel, onCreate: () -> Unit, onJoin: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val game by vm.game.collectAsStateWithLifecycle()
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
        if (ui.screen == Screen.GAME && game?.over == null) confirmLeave = true else vm.goHome()
    }

    Box {
        Crossfade(targetState = ui.screen, label = "screen") { screen ->
            when (screen) {
                Screen.HOME -> HomeScreen(
                    name = ui.name,
                    onName = vm::setName,
                    onCreate = onCreate,
                    onJoin = onJoin,
                    onLocal = vm::startLocal,
                )
                Screen.HOST_WAIT -> HostWaitScreen(onCancel = vm::goHome)
                Screen.JOIN -> JoinScreen(
                    devices = ui.devices,
                    hosts = ui.hosts,
                    showAll = ui.showAll,
                    probing = ui.probing,
                    onToggleAll = vm::toggleShowAll,
                    scanning = ui.scanning,
                    connecting = ui.connecting,
                    onRescan = vm::rescan,
                    onBack = vm::goHome,
                    onPick = vm::connectTo,
                )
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
                TextButton(onClick = { confirmLeave = false; vm.goHome() }) { Text(stringResource(R.string.leave)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.stay)) }
            },
        )
    }
}
