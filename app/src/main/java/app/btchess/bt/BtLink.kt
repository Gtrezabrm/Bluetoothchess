package app.btchess.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.io.InputStreamReader
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/** Same UUID on both phones = they can find each other's RFCOMM service. */
val APP_UUID: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b10")

const val NAME_PREFIX = "BTChess:"
private const val MAX_PROTOCOL_LINE_LENGTH = 512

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
 * Connected RFCOMM socket using a UTF-8 line protocol ("CMD|arg\\n").
 *
 * A single writer preserves message order. Unlike the previous implementation, write failures
 * are terminal and reported through onClosed instead of being silently swallowed. Local close()
 * remains silent so intentional navigation does not look like a remote disconnect.
 */
class BtLink(private val socket: BluetoothSocket) {
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "bt-writer").apply { isDaemon = true }
    }
    private val terminated = AtomicBoolean(false)

    @Volatile
    private var closedCallback: (() -> Unit)? = null

    @get:SuppressLint("MissingPermission")
    val remoteName: String
        get() = try {
            socket.remoteDevice?.name ?: ""
        } catch (_: SecurityException) {
            ""
        }

    fun start(onLine: (String) -> Unit, onClosed: () -> Unit) {
        if (terminated.get()) return
        closedCallback = onClosed
        Thread({
            try {
                val reader = InputStreamReader(socket.inputStream, Charsets.UTF_8)
                val frame = StringBuilder()
                while (!terminated.get()) {
                    val next = reader.read()
                    if (next == -1) break
                    val char = next.toChar()
                    if (char == '\\n') {
                        val line = frame.toString().removeSuffix("\\r")
                        frame.setLength(0)
                        try {
                            onLine(line)
                        } catch (_: RuntimeException) {
                            // A malformed/unexpected application message must not kill the reader.
                        }
                    } else {
                        if (frame.length >= MAX_PROTOCOL_LINE_LENGTH) {
                            throw IOException("Protocol line exceeds $MAX_PROTOCOL_LINE_LENGTH characters")
                        }
                        frame.append(char)
                    }
                }
                terminate(notify = true)
            } catch (_: IOException) {
                terminate(notify = true)
            } catch (_: SecurityException) {
                terminate(notify = true)
            }
        }, "bt-reader").apply { isDaemon = true }.start()
    }

    /** Returns false if the message could not be queued. */
    fun send(line: String): Boolean {
        if (terminated.get() || line.isEmpty() ||
            line.length > MAX_PROTOCOL_LINE_LENGTH ||
            line.contains('\\n') || line.contains('\\r')
        ) return false

        return try {
            writer.execute {
                if (terminated.get()) return@execute
                try {
                    socket.outputStream.write((line + "\\n").toByteArray(Charsets.UTF_8))
                    socket.outputStream.flush()
                } catch (_: IOException) {
                    terminate(notify = true)
                } catch (_: SecurityException) {
                    terminate(notify = true)
                }
            }
            true
        } catch (_: RejectedExecutionException) {
            false
        }
    }

    fun close() {
        terminate(notify = false)
    }

    private fun terminate(notify: Boolean) {
        if (!terminated.compareAndSet(false, true)) return
        writer.shutdownNow()
        try {
            socket.close()
        } catch (_: IOException) {
        } catch (_: SecurityException) {
        }
        if (notify) closedCallback?.invoke()
        closedCallback = null
    }
}
