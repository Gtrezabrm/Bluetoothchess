package app.btchess.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PerftTest {
    static long perft(Board b, int depth) {
        if (depth == 0) return 1;
        long n = 0;
        for (int m : b.legal()) n += perft(b.make(m), depth - 1);
        return n;
    }

    @Test public void startPosition() {
        Board b = Board.start();
        assertEquals(20, perft(b, 1));
        assertEquals(400, perft(b, 2));
        assertEquals(8902, perft(b, 3));
        assertEquals(197281, perft(b, 4));
    }

    @Test public void kiwipete() {
        Board b = Board.fromFen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
        assertEquals(48, perft(b, 1));
        assertEquals(2039, perft(b, 2));
        assertEquals(97862, perft(b, 3));
    }

    @Test public void endgameEnPassant() {
        Board b = Board.fromFen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1");
        assertEquals(14, perft(b, 1));
        assertEquals(191, perft(b, 2));
        assertEquals(2812, perft(b, 3));
        assertEquals(43238, perft(b, 4));
    }

    @Test public void promotionsAndCastling() {
        Board b = Board.fromFen("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1");
        assertEquals(6, perft(b, 1));
        assertEquals(264, perft(b, 2));
        assertEquals(9467, perft(b, 3));
        Board c = Board.fromFen("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8");
        assertEquals(44, perft(c, 1));
        assertEquals(1486, perft(c, 2));
        assertEquals(62379, perft(c, 3));
    }

    @Test public void foolsMateAndSan() {
        Board b = Board.start();
        String[] uci = {"f2f3", "e7e5", "g2g4", "d8h4"};
        for (String u : uci) {
            int m = Board.parseUci(b, u);
            b = b.make(m);
        }
        assertEquals(Board.CHECKMATE, b.status());
        Board s = Board.start();
        assertEquals("Nf3", s.san(Board.parseUci(s, "g1f3")));
        assertEquals("e4", s.san(Board.parseUci(s, "e2e4")));
    }
}
