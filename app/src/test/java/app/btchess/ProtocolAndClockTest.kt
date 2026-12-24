package app.btchess

import app.btchess.game.GameClock
import app.btchess.net.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolAndClockTest {
    @Test
    fun everyMessageSurvivesTheWire() {
        val all = listOf(
            Msg.Hi("a|b"), Msg.Start(true, 10, 5, "a1f"), Msg.Move("e7e8q"), Msg.Resign, Msg.DrawOffer, Msg.DrawAccept,
            Msg.DrawDecline, Msg.TakebackAsk(2, 7), Msg.TakebackAccept(1, 3), Msg.TakebackDecline, Msg.Rematch,
            Msg.Timeout, Msg.Flag, Msg.Ping(4), Msg.Need, Msg.All(listOf("e2e4", "e7e5")), Msg.Resume("a1f", 1000, -5, listOf("e2e4")), Msg.Resume("a1f", 0, 0, emptyList()), Msg.Bye,
        )
        for (m in all) assertEquals(m, Msg.parse(m.line()))
    }

    @Test
    fun badInputIsIgnored() {
        assertNull(Msg.parse("XYZ|1"))
        assertNull(Msg.parse("TKB|x|1"))
        assertEquals(Msg.Start(false, 180, 0, ""), Msg.parse("START|0|999"))
    }

    @Test
    fun clockChargesTheSideOnMove() {
        var t = 0L
        val c = GameClock { t }
        c.reset(60_000)
        c.resume(true)
        t = 10_000
        c.press(2_000)
        assertEquals(52_000, c.left(true))
        t = 13_000
        assertEquals(57_000, c.left(false))
        c.stop()
        t = 99_000
        assertEquals(57_000, c.left(false))
    }
}
