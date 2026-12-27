package app.btchess.bt

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow

/** The Bluetooth hardware as the session sees it; tests put a pretend one in its place. */
interface Radio {
    val isOn: Boolean

    /** A string resource describing how hosting is going. */
    val hostStatus: Int

    /** Starts advertising; completes when a guest is connected. Null when Bluetooth refused. */
    fun host(player: String): CompletableDeferred<Link>?
    fun stopHosting()

    /** The hosts nearby, updated for as long as it is collected. */
    fun scan(log: (String) -> Unit, note: (Int) -> Unit): Flow<List<Peer>>
    suspend fun connect(peer: Peer, log: (String) -> Unit): Link?
}
