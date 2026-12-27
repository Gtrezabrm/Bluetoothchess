package app.btchess.bt

import android.bluetooth.BluetoothDevice

/** A connected line-based channel to the opponent. */
interface Link {
    val remoteName: String
    fun start(onLine: (String) -> Unit, onClosed: () -> Unit)
    fun send(line: String)

    /** Sends a last line and waits briefly until it has left, for use right before [close]. */
    fun sendNow(line: String)
    fun close()
}

data class Peer(
    val name: String,
    val address: String,
    val device: BluetoothDevice?, // null only in tests
    val rssi: Int = Int.MIN_VALUE,
)
