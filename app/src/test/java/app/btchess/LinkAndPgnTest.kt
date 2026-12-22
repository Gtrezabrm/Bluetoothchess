package app.btchess

import app.btchess.bt.GattLink
import app.btchess.data.GameRecord
import app.btchess.data.History
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LinkAndPgnTest {
    private class FakeLink(private val done: CountDownLatch) : GattLink() {
        val sent = java.io.ByteArrayOutputStream()
        override fun writeChunk(chunk: ByteArray): Boolean {
            assertTrue(chunk.size <= chunkSize)
            sent.write(chunk)
            opDone(true)
            if (chunk.last() == '\n'.code.toByte()) done.countDown()
            return true
        }
        override fun release() {}
    }

    @Test
    fun linesSurviveChunking() {
        val done = CountDownLatch(1)
        val link = FakeLink(done)
        val got = ArrayList<String>()
        val bytes = "HI|\u0639\u0644\u06CC\nMV|e2e4\n".toByteArray(Charsets.UTF_8)
        link.feed(bytes.copyOfRange(0, 4)) // splits a Persian letter, before start()
        link.feed(bytes.copyOfRange(4, bytes.size))
        link.start({ got.add(it) }, {})
        assertEquals(listOf("HI|\u0639\u0644\u06CC", "MV|e2e4"), got)

        val long = "ALL|" + List(30) { "e2e4" }.joinToString(",")
        link.send(long)
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(long + "\n", link.sent.toString("UTF-8"))
        link.close()
    }

    @Test
    fun pgnHasTagsAndMoves() {
        val r = GameRecord(0, "A \"B\"", false, true, "0-1", "CHECKMATE", 3, 2, listOf("f2f3", "e7e5", "g2g4", "d8h4"))
        val pgn = History.pgn(r, "Me")
        assertTrue(pgn.contains("[Black \"A 'B'\"]"))
        assertTrue(pgn.contains("[TimeControl \"180+2\"]"))
        assertTrue(pgn.trimEnd().endsWith("1. f3 e5 2. g4 Qh4# 0-1"))
    }
}
