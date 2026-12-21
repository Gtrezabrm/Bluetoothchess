package app.btchess.bt

import java.io.ByteArrayOutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Line protocol over a BLE GATT characteristic pair. Lines are cut into MTU-sized chunks by a single
 * writer thread; the platform callbacks report each chunk through [opDone]. Received chunks are fed
 * to [feed], which reassembles newline-terminated UTF-8 lines.
 */
abstract class GattLink(override var remoteName: String = "") : Link {
    private val lock = Any()
    private val partial = ByteArrayOutputStream()
    private val early = ArrayList<String>()
    private var onLine: ((String) -> Unit)? = null
    private var onClosed: (() -> Unit)? = null
    private var lostBeforeStart = false

    private val closedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    protected val closed: Boolean get() = closedFlag.get()

    @Volatile
    var chunkSize = 20

    private val queue = LinkedBlockingQueue<ByteArray>()
    private val pending = java.util.concurrent.atomic.AtomicInteger() // lines queued or being written
    private val ack = Semaphore(0)

    @Volatile
    private var lastOk = true

    private val writer = Thread({
        try {
            while (!closed) {
                val msg = queue.take()
                var off = 0
                while (off < msg.size && !closed) {
                    val n = minOf(chunkSize, msg.size - off)
                    ack.drainPermits()
                    lastOk = true
                    if (!writeChunk(msg.copyOfRange(off, off + n))) {
                        remoteLost()
                        return@Thread
                    }
                    if (!ack.tryAcquire(8, TimeUnit.SECONDS) || !lastOk) {
                        remoteLost()
                        return@Thread
                    }
                    off += n
                }
                pending.decrementAndGet()
            }
        } catch (_: InterruptedException) {
        } catch (_: Exception) {
            remoteLost()
        }
    }, "gatt-writer").apply { isDaemon = true }

    /** Starts the platform write of one chunk; false when it could not even be started. */
    protected abstract fun writeChunk(chunk: ByteArray): Boolean

    protected abstract fun release()

    fun opDone(ok: Boolean) {
        lastOk = ok
        ack.release()
    }

    fun feed(bytes: ByteArray) {
        synchronized(lock) {
            for (b in bytes) {
                if (b == '\n'.code.toByte()) {
                    val line = String(partial.toByteArray(), Charsets.UTF_8)
                    partial.reset()
                    val h = onLine
                    if (h != null) h(line) else if (early.size < 200) early += line
                } else if (b != '\r'.code.toByte()) {
                    if (partial.size() < 4096) partial.write(b.toInt())
                }
            }
        }
    }

    /** The radio link is gone (not a local close). */
    fun remoteLost() {
        if (!closedFlag.compareAndSet(false, true)) return
        writer.interrupt()
        release()
        synchronized(lock) {
            val h = onClosed
            if (h == null) lostBeforeStart = true else h()
        }
    }

    override fun start(onLine: (String) -> Unit, onClosed: () -> Unit) {
        synchronized(lock) {
            this.onLine = onLine
            this.onClosed = onClosed
            early.forEach(onLine)
            early.clear()
            if (lostBeforeStart) onClosed()
        }
        if (!writer.isAlive && !closed) writer.start()
    }

    override fun send(line: String) {
        if (closed) return
        pending.incrementAndGet()
        queue.put((line + "\n").toByteArray(Charsets.UTF_8))
    }

    override fun sendNow(line: String) {
        send(line)
        val deadline = System.nanoTime() + 600_000_000L
        try {
            while (!closed && writer.isAlive && pending.get() > 0 && System.nanoTime() < deadline) Thread.sleep(15)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    override fun close() {
        if (!closedFlag.compareAndSet(false, true)) return
        writer.interrupt()
        release()
    }
}
