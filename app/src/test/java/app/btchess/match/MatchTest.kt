package app.btchess.match

import app.btchess.R
import app.btchess.data.GameStore
import app.btchess.game.Cue
import app.btchess.game.EndKind
import app.btchess.game.GameUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.elapse(ms: Long) {
    advanceTimeBy(ms)
    runCurrent()
}

/** Two phones running the real game, session and storage code, joined by a pretend radio. */
@OptIn(ExperimentalCoroutinesApi::class)
class MatchTest {
    private class Phone(
        private val t: TestScope,
        private val air: Air,
        name: String,
        val disk: MemoryDisk = MemoryDisk(),
        minutes: Int = 0,
    ) {
        private val scope = CoroutineScope(
            t.backgroundScope.coroutineContext + SupervisorJob(t.backgroundScope.coroutineContext.job),
        )
        val radio = air.FakeRadio()
        val cues = ArrayList<Cue>()
        val ui = MutableStateFlow(UiState(name = name, colorPref = 0, minutes = minutes))
        val store = GameStore(disk, scope, now = { t.currentTime }, io = Dispatchers.Unconfined)
        val match = Match(
            scope, ui, radio, store, now = { t.currentTime }, playCue = { cues += it },
            prefersAutoFlip = { true }, closeReview = {},
        )

        val game: GameUi get() = match.game.value!!
        val saved get() = disk.saved()
        val history get() = disk.history()

        fun play(uci: String) {
            fun square(i: Int) = (uci[i + 1] - '1') * 8 + (uci[i] - 'a')
            match.games.onSquare(square(0))
            match.games.onSquare(square(2))
            t.elapse(100)
        }

        fun moves() = game.sans.joinToString(" ")

        /** The process dies: no goodbye, nothing gets a chance to run. */
        fun kill() {
            scope.cancel()
            air.vanish(radio)
            t.elapse(100)
        }
    }

    private fun twoPhones(body: TestScope.(Air) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        body(Air(backgroundScope))
    }

    private fun TestScope.join(guest: Phone, hostName: String) {
        guest.match.goJoin()
        elapse(1_000)
        guest.match.connectTo(guest.ui.value.devices.first { it.name == hostName })
        elapse(1_000)
    }

    /** Ann hosts and has white, Bob joins. */
    private fun TestScope.table(air: Air, minutes: Int = 0): Pair<Phone, Phone> {
        val ann = Phone(this, air, "Ann", minutes = minutes)
        val bob = Phone(this, air, "Bob")
        ann.match.startHosting()
        join(bob, "Ann")
        return ann to bob
    }

    @Test
    fun joiningStartsTheSameGameOnBothPhones() = twoPhones { air ->
        val (ann, bob) = table(air)
        assertEquals(Screen.GAME, ann.ui.value.screen)
        assertEquals(Screen.GAME, bob.ui.value.screen)
        assertTrue(ann.game.myWhite)
        assertTrue(!bob.game.myWhite)
        assertEquals(ann.game.id, bob.game.id)
        assertEquals("Bob", ann.game.opponent)
        assertEquals("Ann", bob.game.opponent)
    }

    @Test
    fun checkmateIsRecordedOnceOnEachPhoneAndNothingStaysSaved() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.play("f2f3")
        bob.play("e7e5")
        ann.play("g2g4")
        bob.play("d8h4")
        elapse(1_000)
        assertEquals(ann.moves(), bob.moves())
        assertEquals(EndKind.CHECKMATE, ann.game.over?.kind)
        assertEquals(listOf(-1), ann.history.map { it.mine() })
        assertEquals(listOf(1), bob.history.map { it.mine() })
        assertNull(ann.saved)
        assertNull(bob.saved)
    }

    @Test
    fun leavingIsALossOnBothPhones() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.play("e2e4")
        ann.match.forfeit()
        elapse(2_000)
        assertEquals(Screen.HOME, ann.ui.value.screen)
        assertEquals(EndKind.RESIGN, bob.game.over?.kind)
        assertEquals(listOf(-1), ann.history.map { it.mine() })
        assertEquals(listOf(1), bob.history.map { it.mine() })
        assertNull(ann.saved)
        assertNull(bob.saved)
        assertEquals(0, air.openLinks())
    }

    @Test
    fun aBrokenLinkPausesAndResumesByItself() = twoPhones { air ->
        val (ann, bob) = table(air, minutes = 5)
        ann.play("e2e4")
        bob.play("e7e5")
        air.blocked = true
        air.cut()
        elapse(100)
        assertTrue(ann.game.paused)
        assertTrue(bob.game.paused)
        val left = ann.game.whiteMs
        elapse(60_000)
        assertNull("waiting costs no time and is no loss", ann.game.over)
        air.blocked = false
        elapse(30_000)
        assertTrue(!ann.game.paused)
        assertTrue(!bob.game.paused)
        assertEquals("e4 e5", bob.moves())
        // the clock kept running only after the resume, never during the pause
        assertTrue(ann.game.whiteMs > left - 31_000)
        ann.play("g1f3")
        assertEquals("e4 e5 Nf3", bob.moves())
    }

    @Test
    fun bothAppsCanBeClosedAndTheGameContinues() = twoPhones { air ->
        val (ann, bob) = table(air, minutes = 5)
        ann.play("e2e4")
        bob.play("c7c5")
        val id = ann.game.id
        ann.kill()
        bob.kill()
        val ann2 = Phone(this, air, "Ann", ann.disk)
        val bob2 = Phone(this, air, "Bob", bob.disk)
        assertNotNull(ann2.ui.value.saved)
        ann2.match.resumeSaved()
        elapse(10_000)
        assertTrue(ann2.game.paused)
        bob2.match.resumeSaved()
        elapse(10_000)
        assertTrue(!ann2.game.paused)
        assertTrue(!bob2.game.paused)
        assertEquals(id, bob2.game.id)
        assertEquals("e4 c5", ann2.moves())
        ann2.play("g1f3")
        assertEquals("e4 c5 Nf3", bob2.moves())
        assertEquals(emptyList<Any>(), ann2.history)
    }

    @Test
    fun aStrangerCannotTakeAPausedSeat() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.play("e2e4")
        bob.kill()
        val eve = Phone(this, air, "Eve")
        join(eve, "Ann")
        elapse(20_000)
        assertTrue(ann.game.paused)
        assertNull(eve.match.game.value)
        val bob2 = Phone(this, air, "Bob", bob.disk)
        bob2.match.resumeSaved()
        elapse(30_000)
        assertTrue(!ann.game.paused)
        assertEquals("e4", bob2.moves())
    }

    @Test
    fun aReplacedUnfinishedGameGoesToTheHistory() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.play("e2e4")
        ann.match.leave(deliberate = false)
        ann.match.startLocal()
        assertNotNull("kept until the new game has a move", ann.saved)
        ann.play("d2d4")
        assertEquals(true, ann.saved?.local)
        assertEquals(listOf("*"), ann.history.map { it.result })
        assertNotNull(bob.saved)
    }

    @Test
    fun resigningWhileDisconnectedEndsOnlyMyGame() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.play("e2e4")
        air.blocked = true
        air.cut()
        elapse(100)
        bob.match.resign()
        elapse(1_000)
        assertEquals(EndKind.RESIGN, bob.game.over?.kind)
        assertTrue(!bob.game.paused)
        assertEquals(listOf(-1), bob.history.map { it.mine() })
        assertNull(bob.saved)
        assertTrue(ann.game.paused)
    }

    @Test
    fun theFlagFallsOnBothPhones() = twoPhones { air ->
        val (ann, bob) = table(air, minutes = 1)
        ann.play("e2e4")
        elapse(61_000)
        assertEquals(EndKind.TIMEOUT, ann.game.over?.kind)
        assertEquals(true, ann.game.over?.whiteWins)
        assertEquals(EndKind.TIMEOUT, bob.game.over?.kind)
        assertEquals(listOf(1), ann.history.map { it.mine() })
        assertEquals(listOf(-1), bob.history.map { it.mine() })
        assertEquals("one tick in each of the last ten seconds", 10, bob.cues.count { it == Cue.TICK })
        assertEquals(0, ann.cues.count { it == Cue.TICK })
    }

    @Test
    fun aSilentOpponentOutOfTimeCanBeClaimedButNeverDisconnects() = twoPhones { air ->
        val (ann, bob) = table(air, minutes = 1)
        ann.play("e2e4")
        bob.radio.muted = true
        elapse(66_000)
        assertTrue(ann.game.canClaimWin)
        assertTrue(!ann.game.paused)
        assertTrue(ann.game.slowLink)
        ann.match.games.claimWin()
        assertEquals(true, ann.game.over?.whiteWins)
    }

    @Test
    fun takebackDrawAndRematchWorkAcrossPhones() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.play("e2e4")
        ann.match.games.requestTakeback()
        elapse(100)
        bob.match.games.answerTakeback(true)
        elapse(100)
        assertEquals("", ann.moves())
        assertEquals("", bob.moves())
        assertNull(ann.saved)
        ann.play("d2d4")
        ann.match.games.offerDraw()
        elapse(100)
        bob.match.games.answerDraw(true)
        elapse(100)
        assertEquals(EndKind.AGREED, ann.game.over?.kind)
        assertEquals(EndKind.AGREED, bob.game.over?.kind)
        val first = ann.game.id
        bob.match.games.rematch()
        ann.match.games.rematch()
        elapse(100)
        assertNotEquals(first, ann.game.id)
        assertEquals(ann.game.id, bob.game.id)
        assertTrue(bob.game.myWhite)
        assertNull(ann.game.over)
        assertEquals(1, ann.history.size)
        assertEquals(1, bob.history.size)
    }

    @Test
    fun switchingBluetoothOffWhileWaitingReturnsHome() = twoPhones { air ->
        val ann = Phone(this, air, "Ann")
        ann.match.startHosting()
        ann.radio.switchOff()
        elapse(1_000)
        assertEquals(Screen.HOME, ann.ui.value.screen)
        assertEquals(R.string.bt_off, ann.ui.value.notice)
    }

    @Test
    fun bluetoothOffAndOnMidGameRecovers() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.play("e2e4")
        bob.radio.switchOff()
        elapse(5_000)
        assertTrue(ann.game.paused)
        assertTrue(bob.game.paused)
        bob.radio.switchOn()
        elapse(40_000)
        assertTrue(!ann.game.paused)
        assertTrue(!bob.game.paused)
        bob.play("e7e5")
        assertEquals("e4 e5", ann.moves())
    }

    @Test
    fun aMoveLostOnTheWayArrivesAfterTheResume() = twoPhones { air ->
        val (ann, bob) = table(air)
        ann.match.games.onSquare(12) // e2
        ann.match.games.onSquare(28) // e4
        air.cut() // before the move is across
        elapse(30_000)
        assertTrue(!bob.game.paused)
        assertEquals("e4", bob.moves())
        bob.play("e7e5")
        assertEquals("e4 e5", ann.moves())
    }

    @Test
    fun goingBackWhileConnectingLeavesNothingBehind() = twoPhones { air ->
        val ann = Phone(this, air, "Ann")
        val bob = Phone(this, air, "Bob")
        ann.match.startHosting()
        bob.match.goJoin()
        elapse(1_000)
        bob.match.connectTo(bob.ui.value.devices.first())
        bob.match.goHome()
        elapse(5_000)
        assertNull(bob.match.game.value)
        assertEquals(0, air.openLinks())
        assertEquals(Screen.HOST_WAIT, ann.ui.value.screen)
    }
}
