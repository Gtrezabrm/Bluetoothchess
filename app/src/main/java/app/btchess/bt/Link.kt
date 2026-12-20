package app.btchess.bt

import android.bluetooth.BluetoothDevice

/** A connected line-based channel to the opponent. */
interface Link {
    val remoteName: String
    fun start(onLine: (String) -> Unit, onClosed: () -> Unit)
    fun send(line: String)
    fun close()
}

data class Peer(
    val name: String,
    val address: String,
    val paired: Boolean,
    val device: BluetoothDevice,
    val host: Boolean = false,
    val rssi: Int = Int.MIN_VALUE,
    val probe: String = "",
)
