package app.btchess.bt

import android.content.Context

/** [Radio] on Bluetooth Low Energy. */
class BleRadio(context: Context) : Radio {
    private val server = BleHost(context.applicationContext)
    private val scanner = BleScanner(context.applicationContext)
    private val client = BleClient(context.applicationContext)

    override val isOn: Boolean get() = server.isEnabled
    override val hostStatus: Int get() = server.status
    override fun host(player: String) = server.start(player)
    override fun stopHosting() = server.shutdown()
    override fun scan(log: (String) -> Unit, note: (Int) -> Unit) = scanner.scan(log, note)
    override suspend fun connect(peer: Peer, log: (String) -> Unit) = client.connect(peer, log)
}
