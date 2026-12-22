package app.btchess.bt

import java.util.UUID

/** The service both phones agree on, and how a host describes itself in its advertisement. */
internal object Ble {
    const val TAG = "BtChess"
    val SERVICE: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b11")
    val RX: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b12") // guest -> host (write)
    val TX: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b13") // host -> guest (indicate)
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    const val MFR_ID = 0xFFFF // carries the player's name in the scan response
}
