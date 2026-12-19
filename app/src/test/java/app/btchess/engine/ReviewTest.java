package app.btchess.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ReviewTest {
    @Test
    public void findsMateInOne() {
        Board b = Board.fromFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1");
        int[] r = Review.best(b);
        assertEquals("a1a8", Board.uci(r[1]));
        assertTrue(r[0] > Review.MATE - 10);
    }

    @Test
    public void foolsMateBlunderIsFlagged() {
        String[] u = {"f2f3", "e7e5", "g2g4", "d8h4"};
        Board b = Board.start();
        List<Integer> moves = new ArrayList<>();
        for (String s : u) {
            int m = Board.parseUci(b, s);
            moves.add(m);
            b = b.make(m);
        }
        Review.Result r = Review.analyze(moves, null);
        assertEquals(Review.BLUNDER, r.cls[2]);
        assertEquals(Review.BEST, r.cls[3]);
    }
}
