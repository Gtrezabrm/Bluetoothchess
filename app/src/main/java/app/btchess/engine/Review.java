package app.btchess.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Small self-contained analyser used for the post-game review: iterative alpha-beta with
 * quiescence on top of {@link Board}. It is deliberately light (a few thousand nodes per
 * position) so a full game is reviewed in seconds on a phone; scores are approximate.
 */
public final class Review {
    private Review() {}

    public static final int BEST = 0, EXCELLENT = 1, GOOD = 2, INACCURACY = 3, MISTAKE = 4, BLUNDER = 5;
    public static final int MATE = 100000;
    private static final int[] VAL = {0, 100, 320, 330, 500, 900, 0};
    private static final int NODE_BUDGET = 30000;
    private static final int MAX_DEPTH = 3;

    public interface Progress {
        /** Return false to cancel. */
        boolean on(int done, int total);
    }

    public static final class Result {
        public int[] cls;          // per ply
        public double[] loss;      // win-percentage points lost per ply
        public int[] best;         // engine best move at each position (-1 if none)
        public int[] evalWhite;    // centipawns from white's view per position (n + 1), clamped
        public double accWhite, accBlack;
    }

    private static int nodes;
    private static boolean aborted;

    private static boolean isCapture(Board b, int m) {
        int from = Board.fromSq(m), to = Board.toSq(m);
        if (b.sq[to] != 0 || Board.promoOf(m) != 0) return true;
        return Math.abs(b.sq[from]) == Board.P && to == b.ep;
    }

    private static int eval(Board b) {
        int s = 0;
        for (int i = 0; i < 64; i++) {
            int p = b.sq[i];
            if (p == 0) continue;
            int a = Math.abs(p);
            int v = VAL[a];
            int rank = i >> 3, file = i & 7;
            if (a == Board.P) {
                int adv = p > 0 ? rank : 7 - rank;
                v += adv * 6;
            } else if (a == Board.N || a == Board.B) {
                v += (Math.min(file, 7 - file) + Math.min(rank, 7 - rank)) * 4;
            }
            s += p > 0 ? v : -v;
        }
        return b.white ? s : -s;
    }

    private static List<Integer> ordered(Board b, List<Integer> ms, boolean capturesOnly) {
        List<Integer> out = new ArrayList<>();
        final int[] key = new int[1];
        List<int[]> scored = new ArrayList<>();
        for (int m : ms) {
            boolean cap = isCapture(b, m);
            if (capturesOnly && !cap) continue;
            int sc = 0;
            if (cap) {
                int victim = Math.abs(b.sq[Board.toSq(m)]);
                int attacker = Math.abs(b.sq[Board.fromSq(m)]);
                sc = 10 * VAL[victim] - VAL[attacker] + 1000;
            }
            if (Board.promoOf(m) != 0) sc += 800;
            scored.add(new int[]{sc, m});
        }
        Collections.sort(scored, (x, y) -> y[0] - x[0]);
        for (int[] e : scored) out.add(e[1]);
        return out;
    }

    private static int quiesce(Board b, int alpha, int beta, int ply, int qd) {
        if (++nodes > NODE_BUDGET) { aborted = true; return 0; }
        List<Integer> ms = b.legal();
        if (ms.isEmpty()) return b.inCheck() ? -MATE + ply : 0;
        int stand = eval(b);
        if (qd <= 0) return stand;
        // a side in check cannot "stand pat": every way out has to be looked at
        boolean evading = b.inCheck();
        if (!evading) {
            if (stand >= beta) return stand;
            if (stand > alpha) alpha = stand;
        }
        for (int m : ordered(b, ms, !evading)) {
            int sc = -quiesce(b.make(m), -beta, -alpha, ply + 1, qd - 1);
            if (aborted) return 0;
            if (sc >= beta) return sc;
            if (sc > alpha) alpha = sc;
        }
        return alpha;
    }

    private static int search(Board b, int depth, int alpha, int beta, int ply) {
        if (depth == 0) return quiesce(b, alpha, beta, ply, 4);
        if (++nodes > NODE_BUDGET) { aborted = true; return 0; }
        List<Integer> ms = b.legal();
        if (ms.isEmpty()) return b.inCheck() ? -MATE + ply : 0;
        int bestScore = -MATE - 1;
        for (int m : ordered(b, ms, false)) {
            int sc = -search(b.make(m), depth - 1, -beta, -alpha, ply + 1);
            if (aborted) return 0;
            if (sc > bestScore) bestScore = sc;
            if (sc > alpha) alpha = sc;
            if (alpha >= beta) break;
        }
        return bestScore;
    }

    /** Returns {score for side to move, best move or -1}. */
    public static synchronized int[] best(Board b) {
        return best(b, new ArrayList<>());
    }

    /** As {@link #best(Board)}; also collects the score of every depth that was finished. */
    private static synchronized int[] best(Board b, List<Integer> byDepth) {
        List<Integer> ms = b.legal();
        if (ms.isEmpty()) {
            int sc = b.inCheck() ? -MATE : 0;
            for (int d = 0; d < MAX_DEPTH; d++) byDepth.add(sc);
            return new int[]{sc, -1};
        }
        int bestMove = ms.get(0), bestScore = 0;
        boolean have = false;
        nodes = 0;
        aborted = false;
        for (int d = 1; d <= MAX_DEPTH; d++) {
            int alpha = -MATE - 1, score = -MATE - 1, move = -1;
            List<Integer> root = ordered(b, ms, false);
            // try the previous depth's best move first: better cut-offs within the node budget
            if (root.remove(Integer.valueOf(bestMove))) root.add(0, bestMove);
            for (int m : root) {
                int sc = -search(b.make(m), d - 1, -MATE - 1, -alpha, 1);
                if (aborted) break;
                if (sc > score) { score = sc; move = m; }
                if (sc > alpha) alpha = sc;
            }
            if (aborted) break;
            bestMove = move;
            bestScore = score;
            have = true;
            byDepth.add(score);
        }
        if (!have) { bestScore = eval(b); }
        return new int[]{bestScore, bestMove};
    }

    private static double winPct(int cp) {
        double c = Math.max(-2000, Math.min(2000, cp));
        return 50 + 50 * (2 / (1 + Math.exp(-0.00368208 * c)) - 1);
    }

    private static int classify(double loss, boolean isBest) {
        if (isBest) return BEST;
        if (loss < 2) return EXCELLENT;
        if (loss < 5) return GOOD;
        if (loss < 10) return INACCURACY;
        if (loss < 20) return MISTAKE;
        return BLUNDER;
    }

    private static double accuracy(double avgLoss) {
        double a = 103.1668 * Math.exp(-0.04354 * avgLoss) - 3.1669;
        return Math.max(0, Math.min(100, a));
    }

    /** Analyses a whole game given as packed moves from the start position. Null if cancelled. */
    public static Result analyze(List<Integer> moves, Progress progress) {
        int n = moves.size();
        Board[] pos = new Board[n + 1];
        pos[0] = Board.start();
        for (int i = 0; i < n; i++) pos[i + 1] = pos[i].make(moves.get(i));
        int[] score = new int[n + 1];
        List<List<Integer>> depths = new ArrayList<>(n + 1);
        Result r = new Result();
        r.best = new int[n + 1];
        r.evalWhite = new int[n + 1];
        r.cls = new int[n];
        r.loss = new double[n];
        for (int i = 0; i <= n; i++) {
            List<Integer> byDepth = new ArrayList<>();
            int[] sb = best(pos[i], byDepth);
            depths.add(byDepth);
            score[i] = sb[0];
            r.best[i] = sb[1];
            int w = pos[i].white ? sb[0] : -sb[0];
            r.evalWhite[i] = Math.max(-1000, Math.min(1000, w));
            if (progress != null && !progress.on(i + 1, n + 1)) return null;
        }
        double sumW = 0, sumB = 0;
        int cw = 0, cb = 0;
        for (int i = 0; i < n; i++) {
            // compare over the same horizon: depth d before the move against depth d-1 after it
            int d = Math.min(depths.get(i).size(), depths.get(i + 1).size() + 1);
            int bestCp = d >= 2 ? depths.get(i).get(d - 1) : score[i];
            int playedCp = d >= 2 ? -depths.get(i + 1).get(d - 2) : -score[i + 1];
            double loss = Math.max(0, winPct(bestCp) - winPct(playedCp));
            r.loss[i] = loss;
            r.cls[i] = classify(loss, moves.get(i) == r.best[i]);
            if (pos[i].white) { sumW += loss; cw++; } else { sumB += loss; cb++; }
        }
        r.accWhite = accuracy(cw == 0 ? 0 : sumW / cw);
        r.accBlack = accuracy(cb == 0 ? 0 : sumB / cb);
        return r;
    }
}
