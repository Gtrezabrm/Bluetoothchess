package app.btchess.bt

import android.content.Context
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Guest side: connects to a host and hands back a [Link]. */
@SuppressLint("MissingPermission")
class BleClient(context: Context) {
    private val ctx = context.applicationContext

    private companion object {
        const val WANT_MTU = 185
    }


    private inner class ClientLink(name: String) : GattLink(name) {
        var gatt: BluetoothGatt? = null
        var rx: BluetoothGattCharacteristic? = null

        @Suppress("DEPRECATION")
        override fun writeChunk(chunk: ByteArray): Boolean {
            val g = gatt ?: return false
            val c = rx ?: return false
            return try {
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeCharacteristic(c, chunk, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
                } else {
                    c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    c.value = chunk
                    g.writeCharacteristic(c)
                }
            } catch (_: Exception) {
                false
            }
        }

        override fun release() {
            try {
                gatt?.disconnect()
                gatt?.close()
            } catch (_: Exception) {
            }
            gatt = null
        }
    }

    /** Connects to a listed host. Null on failure; [log] receives the reasons. */
    suspend fun connect(p: Peer, log: (String) -> Unit): Link? {
        var made: Link? = null
        return try {
            open(p, log) { made = it }
        } catch (e: kotlinx.coroutines.CancellationException) {
            made?.close() // cancelled just as it succeeded: the result never reaches the caller
            throw e
        }
    }

    private suspend fun open(p: Peer, log: (String) -> Unit, keep: (Link) -> Unit): Link? = withContext(Dispatchers.IO) {
        for (attempt in 1..2) {
            val link = ClientLink(p.name)
            val ready = CompletableDeferred<Boolean>()
            val cb = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                        if (!g.requestMtu(WANT_MTU)) g.discoverServices()
                    } else {
                        log("gatt state=$newState status=$status")
                        if (!ready.isCompleted) ready.complete(false) else link.remoteLost()
                    }
                }

                override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                    if (status == BluetoothGatt.GATT_SUCCESS) link.chunkSize = (mtu - 3).coerceIn(20, 180)
                    g.discoverServices()
                }

                @Suppress("DEPRECATION")
                override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                    val svc = g.getService(Ble.SERVICE)
                    val rxc = svc?.getCharacteristic(Ble.RX)
                    val txc = svc?.getCharacteristic(Ble.TX)
                    val cccd = txc?.getDescriptor(Ble.CCCD)
                    if (status != BluetoothGatt.GATT_SUCCESS || rxc == null || txc == null || cccd == null) {
                        log("services missing status=$status")
                        ready.complete(false)
                        return
                    }
                    link.rx = rxc
                    g.setCharacteristicNotification(txc, true)
                    val ok = if (Build.VERSION.SDK_INT >= 33) {
                        g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE) == BluetoothStatusCodes.SUCCESS
                    } else {
                        cccd.value = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                        g.writeDescriptor(cccd)
                    }
                    if (!ok) ready.complete(false)
                }

                override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                    ready.complete(status == BluetoothGatt.GATT_SUCCESS)
                }

                override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                    link.opDone(status == BluetoothGatt.GATT_SUCCESS)
                }

                // API 33+
                override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                    link.feed(value)
                }

                // API < 33
                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                    if (Build.VERSION.SDK_INT < 33) c.value?.let { link.feed(it) }
                }
            }
            try {
                link.gatt = (p.device ?: return@withContext null).connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
            } catch (e: Exception) {
                log("connectGatt: ${e.message}")
                return@withContext null
            }
            val ok = try {
                withTimeoutOrNull(10_000) { ready.await() } == true
            } catch (e: kotlinx.coroutines.CancellationException) {
                link.close()
                throw e
            }
            if (ok) {
                keep(link)
                return@withContext link
            }
            log("attempt $attempt failed")
            link.close()
            delay(600)
        }
        null
    }
}
