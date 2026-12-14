package app.btchess.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/** Same UUID on both phones = they can find each other's RFCOMM service. */
val APP_UUID: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b10")

const val NAME_PREFIX = "BTChess:"

/** A connected line-based channel to the opponent (classic socket or BLE GATT). */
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

/**
 * A connected RFCOMM socket speaking a tiny line protocol ("CMD|arg\n").
 * Reading happens on its own thread; writes go through a single-thread executor so order is kept.
 */
class BtLink(private val socket: BluetoothSocket) : Link {
    private val writer = Executors.newSingleThreadExecutor()

    @Volatile
    private var closed = false

    @get:SuppressLint("MissingPermission")
    override val remoteName: String
        get() = try {
            socket.remoteDevice?.name ?: ""
        } catch (e: SecurityException) {
            ""
        }

    override fun start(onLine: (String) -> Unit, onClosed: () -> Unit) {
        Thread({
            try {
                val reader = socket.inputStream.bufferedReader()
                while (true) {
                    val line = reader.readLine() ?: break
                    onLine(line)
                }
            } catch (_: IOException) {
            }
            if (!closed) onClosed()
        }, "bt-reader").apply { isDaemon = true }.start()
    }

    override fun send(line: String) {
        if (closed) return
        writer.execute {
            try {
                socket.outputStream.write((line + "\n").toByteArray(Charsets.UTF_8))
                socket.outputStream.flush()
            } catch (_: IOException) {
            }
        }
    }

    override fun close() {
        closed = true
        writer.shutdown()
        try {
            socket.close()
        } catch (_: IOException) {
        }
    }
}
