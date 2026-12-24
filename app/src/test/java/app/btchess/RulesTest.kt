package app.btchess

import app.btchess.engine.Board
import app.btchess.game.ResumeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private fun whiteCanMate(placement: String) = Board.fromFen("$placement w - - 0 1").canMate(true)

    @Test
    fun flagFallFollowsTheMaterial() {
        assertFalse(whiteCanMate("4k3/8/8/8/8/8/8/4K3")) // bare king
        assertFalse(whiteCanMate("4k3/pppp4/8/8/8/8/8/4K3")) // still bare, however much the loser has
        assertFalse(whiteCanMate("4k3/8/8/8/8/8/8/1N2K3")) // knight against a bare king
        assertFalse(whiteCanMate("3qk3/8/8/8/8/8/8/1N2K3")) // a queen cannot help the knight
        assertTrue(whiteCanMate("4k3/4p3/8/8/8/8/8/1N2K3")) // a pawn can
        assertTrue(whiteCanMate("4k3/8/8/8/8/8/8/1NN1K3"))
        assertFalse(whiteCanMate("4k3/8/8/8/8/8/8/2B1K3"))
        assertFalse(whiteCanMate("r3k3/8/8/8/8/8/8/2B1K3"))
        assertTrue(whiteCanMate("2b1k3/8/8/8/8/8/8/2B1K3")) // bishops on different colours
        assertTrue(whiteCanMate("4k3/8/8/8/8/8/4P3/4K3"))
    }

    @Test
    fun resumeTakesTheLongerHistoryElseTheHosts() {
        val one = listOf("e2e4")
        val two = listOf("e2e4", "e7e5")
        assertTrue(ResumeRule.takeTheirs(one, two, iAmHost = true))
        assertFalse(ResumeRule.takeTheirs(two, one, iAmHost = false))
        assertTrue(ResumeRule.takeTheirs(two, two, iAmHost = false))
        assertFalse(ResumeRule.takeTheirs(two, two, iAmHost = true))
        assertEquals(true, ResumeRule.takeTheirs(listOf("d2d4"), two.take(1), iAmHost = false))
    }
}
