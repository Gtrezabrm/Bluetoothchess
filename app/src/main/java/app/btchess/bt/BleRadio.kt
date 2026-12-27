package app.btchess.bt

import android.content.Context
import android.util.Log

/** [Radio] on Bluetooth Low Energy. */
class BleRadio(private val context: Context) : Radio {
    private val server = BleHost(context.applicationContext)
    private val scanner = BleScanner(context.applicationContext)
    private val client = BleClient(context.applicationContext)

    override val isOn: Boolean get() = server.isEnabled
    override val hostStatus: Int get() = server.status
    override fun host(player: String) = server.start(player).also {
        if (it == null) Log.w(Ble.TAG, "hosting failed: ${context.resources.getResourceEntryName(server.status)}")
    }
    override fun stopHosting() = server.shutdown()
    override fun scan(log: (String) -> Unit, note: (Int) -> Unit) = scanner.scan(log, note)
    override suspend fun connect(peer: Peer, log: (String) -> Unit) = client.connect(peer, log)
}
