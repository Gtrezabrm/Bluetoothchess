package app.btchess.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable-by-convention chess position with full rules:
 * castling, en passant, promotion, check / checkmate / stalemate, 50-move rule, insufficient material.
 *
 * Squares are 0..63 with index = rank * 8 + file (a1 = 0, h8 = 63).
 * Pieces: +1..+6 white P N B R Q K, -1..-6 black. 0 = empty.
 * Moves are packed ints: from | to << 6 | promoPiece << 12.
 */
public final class Board {
    public static final int EMPTY = 0, P = 1, N = 2, B = 3, R = 4, Q = 5, K = 6;
    public static final int ONGOING = 0, CHECKMATE = 1, STALEMATE = 2, FIFTY = 3, MATERIAL = 4;

    private static final int[][] KNIGHT = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
    private static final int[][] KING = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    private static final int[][] DIAG = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
    private static final int[][] ORTH = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
    private static final String LETTERS = "?PNBRQK";

    public final int[] sq = new int[64];
    public boolean white = true;
    /** bit 1 = white O-O, 2 = white O-O-O, 4 = black O-O, 8 = black O-O-O */
    public int castling = 15;
    public int ep = -1;
    public int halfmove = 0;
    public int fullmove = 1;

    // ---------- construction ----------

    public static Board start() {
        return fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1");
    }

    public static Board fromFen(String fen) {
        Board b = new Board();
        String[] p = fen.trim().split("\\s+");
        String[] rows = p[0].split("/");
        for (int i = 0; i < 8; i++) {
            int r = 7 - i;
            int f = 0;
            for (char c : rows[i].toCharArray()) {
                if (Character.isDigit(c)) {
                    f += c - '0';
                } else {
                    int t = "pnbrqk".indexOf(Character.toLowerCase(c)) + 1;
                    b.sq[r * 8 + f] = Character.isUpperCase(c) ? t : -t;
                    f++;
                }
            }
        }
        b.white = p.length < 2 || p[1].equals("w");
        b.castling = 0;
        if (p.length > 2) {
            for (char c : p[2].toCharArray()) {
                switch (c) {
                    case 'K': b.castling |= 1; break;
                    case 'Q': b.castling |= 2; break;
                    case 'k': b.castling |= 4; break;
                    case 'q': b.castling |= 8; break;
                    default: break;
                }
            }
        }
        if (p.length > 3 && !p[3].equals("-")) {
            b.ep = (p[3].charAt(1) - '1') * 8 + (p[3].charAt(0) - 'a');
        }
        if (p.length > 4) b.halfmove = Integer.parseInt(p[4]);
        if (p.length > 5) b.fullmove = Integer.parseInt(p[5]);
        return b;
    }

    public Board copy() {
        Board b = new Board();
        System.arraycopy(sq, 0, b.sq, 0, 64);
        b.white = white;
        b.castling = castling;
        b.ep = ep;
        b.halfmove = halfmove;
        b.fullmove = fullmove;
        return b;
    }

    // ---------- move helpers ----------

    public static int move(int from, int to, int promo) { return from | (to << 6) | (promo << 12); }
    public static int fromSq(int m) { return m & 63; }
    public static int toSq(int m) { return (m >> 6) & 63; }
    public static int promoOf(int m) { return (m >> 12) & 7; }

    public static String name(int s) {
        return "" + (char) ('a' + (s & 7)) + (char) ('1' + (s >> 3));
    }

    public static String uci(int m) {
        String u = name(fromSq(m)) + name(toSq(m));
        int p = promoOf(m);
        if (p != 0) u += "nbrq".charAt(p - 2);
        return u;
    }

    /** Returns the legal move matching the text (e.g. "e2e4", "e7e8q") or -1. */
    public static int parseUci(Board b, String u) {
        if (u == null || u.length() < 4) return -1;
        int from = (u.charAt(1) - '1') * 8 + (u.charAt(0) - 'a');
        int to = (u.charAt(3) - '1') * 8 + (u.charAt(2) - 'a');
        int promo = 0;
        if (u.length() > 4) {
            int idx = "nbrq".indexOf(u.charAt(4));
            if (idx < 0) return -1;
            promo = idx + 2;
        }
        for (int m : b.legal()) {
            if (fromSq(m) == from && toSq(m) == to && promoOf(m) == promo) return m;
        }
        return -1;
    }

    // ---------- attacks ----------

    private static boolean in(int f, int r) { return f >= 0 && f < 8 && r >= 0 && r < 8; }

    public boolean attacked(int s, boolean byWhite) {
        int f = s & 7, r = s >> 3;
        int sign = byWhite ? 1 : -1;
        int pr = byWhite ? r - 1 : r + 1;
        if (pr >= 0 && pr < 8) {
            for (int df = -1; df <= 1; df += 2) {
                int pf = f + df;
                if (pf >= 0 && pf < 8 && sq[pr * 8 + pf] == sign * P) return true;
            }
        }
        for (int[] d : KNIGHT) {
            int nf = f + d[0], nr = r + d[1];
            if (in(nf, nr) && sq[nr * 8 + nf] == sign * N) return true;
        }
        for (int[] d : KING) {
            int nf = f + d[0], nr = r + d[1];
            if (in(nf, nr) && sq[nr * 8 + nf] == sign * K) return true;
        }
        for (int[] d : DIAG) {
            int nf = f + d[0], nr = r + d[1];
            while (in(nf, nr)) {
                int p = sq[nr * 8 + nf];
                if (p != 0) {
                    if (p == sign * B || p == sign * Q) return true;
                    break;
                }
                nf += d[0];
                nr += d[1];
            }
        }
        for (int[] d : ORTH) {
            int nf = f + d[0], nr = r + d[1];
            while (in(nf, nr)) {
                int p = sq[nr * 8 + nf];
                if (p != 0) {
                    if (p == sign * R || p == sign * Q) return true;
                    break;
                }
                nf += d[0];
                nr += d[1];
            }
        }
        return false;
    }

    public int kingSq(boolean forWhite) {
        int k = forWhite ? K : -K;
        for (int i = 0; i < 64; i++) if (sq[i] == k) return i;
        return -1;
    }

    public boolean inCheck() {
        int k = kingSq(white);
        return k >= 0 && attacked(k, !white);
    }

    // ---------- move generation ----------

    private void addPawn(List<Integer> m, int from, int to, boolean promo) {
        if (promo) {
            for (int p = Q; p >= N; p--) m.add(move(from, to, p));
        } else {
            m.add(move(from, to, 0));
        }
    }

    private void steps(List<Integer> m, int s, int[][] dirs, int sign) {
        int f = s & 7, r = s >> 3;
        for (int[] d : dirs) {
            int nf = f + d[0], nr = r + d[1];
            if (!in(nf, nr)) continue;
            int to = nr * 8 + nf;
            if (sq[to] * sign <= 0) m.add(move(s, to, 0));
        }
    }

    private void slide(List<Integer> m, int s, int[][] dirs, int sign) {
        int f = s & 7, r = s >> 3;
        for (int[] d : dirs) {
            int nf = f + d[0], nr = r + d[1];
            while (in(nf, nr)) {
                int to = nr * 8 + nf;
                int t = sq[to];
                if (t * sign > 0) break;
                m.add(move(s, to, 0));
                if (t != 0) break;
                nf += d[0];
                nr += d[1];
            }
        }
    }

    private List<Integer> pseudo() {
        List<Integer> m = new ArrayList<>(48);
        int sign = white ? 1 : -1;
        for (int s = 0; s < 64; s++) {
            int p = sq[s];
            if (p * sign <= 0) continue;
            int t = Math.abs(p);
            int f = s & 7, r = s >> 3;
            switch (t) {
                case P: {
                    int dir = white ? 1 : -1;
                    int startRank = white ? 1 : 6;
                    int lastRank = white ? 7 : 0;
                    int nr = r + dir;
                    if (nr >= 0 && nr < 8) {
                        if (sq[nr * 8 + f] == 0) {
                            addPawn(m, s, nr * 8 + f, nr == lastRank);
                            if (r == startRank && sq[(r + 2 * dir) * 8 + f] == 0) {
                                m.add(move(s, (r + 2 * dir) * 8 + f, 0));
                            }
                        }
                        for (int df = -1; df <= 1; df += 2) {
                            int nf = f + df;
                            if (nf < 0 || nf > 7) continue;
                            int to = nr * 8 + nf;
                            if (sq[to] * sign < 0) addPawn(m, s, to, nr == lastRank);
                            else if (to == ep && sq[to] == 0) m.add(move(s, to, 0));
                        }
                    }
                    break;
                }
                case N: steps(m, s, KNIGHT, sign); break;
                case B: slide(m, s, DIAG, sign); break;
                case R: slide(m, s, ORTH, sign); break;
                case Q: slide(m, s, DIAG, sign); slide(m, s, ORTH, sign); break;
                case K: {
                    steps(m, s, KING, sign);
                    if (white && s == 4 && !attacked(4, false)) {
                        if ((castling & 1) != 0 && sq[5] == 0 && sq[6] == 0 && sq[7] == R && !attacked(5, false)) {
                            m.add(move(4, 6, 0));
                        }
                        if ((castling & 2) != 0 && sq[3] == 0 && sq[2] == 0 && sq[1] == 0 && sq[0] == R && !attacked(3, false)) {
                            m.add(move(4, 2, 0));
                        }
                    } else if (!white && s == 60 && !attacked(60, true)) {
                        if ((castling & 4) != 0 && sq[61] == 0 && sq[62] == 0 && sq[63] == -R && !attacked(61, true)) {
                            m.add(move(60, 62, 0));
                        }
                        if ((castling & 8) != 0 && sq[59] == 0 && sq[58] == 0 && sq[57] == 0 && sq[56] == -R && !attacked(59, true)) {
                            m.add(move(60, 58, 0));
                        }
                    }
                    break;
                }
                default: break;
            }
        }
        return m;
    }

    public Board make(int m) {
        Board b = copy();
        int from = fromSq(m), to = toSq(m), promo = promoOf(m);
        int p = b.sq[from];
        int t = Math.abs(p);
        int sign = p > 0 ? 1 : -1;
        boolean capture = b.sq[to] != 0;
        b.sq[from] = 0;
        if (t == P && to == ep && !capture && (from & 7) != (to & 7)) {
            b.sq[to + (white ? -8 : 8)] = 0;
            capture = true;
        }
        b.sq[to] = promo != 0 ? sign * promo : p;
        if (t == K && Math.abs((to & 7) - (from & 7)) == 2) {
            if (to > from) {
                b.sq[to - 1] = b.sq[to + 1];
                b.sq[to + 1] = 0;
            } else {
                b.sq[to + 1] = b.sq[to - 2];
                b.sq[to - 2] = 0;
            }
        }
        if (t == K) b.castling &= white ? ~3 : ~12;
        if (from == 0 || to == 0) b.castling &= ~2;
        if (from == 7 || to == 7) b.castling &= ~1;
        if (from == 56 || to == 56) b.castling &= ~8;
        if (from == 63 || to == 63) b.castling &= ~4;
        b.ep = (t == P && Math.abs(to - from) == 16) ? (from + to) / 2 : -1;
        b.halfmove = (t == P || capture) ? 0 : halfmove + 1;
        if (!white) b.fullmove++;
        b.white = !white;
        return b;
    }

    public List<Integer> legal() {
        List<Integer> out = new ArrayList<>(40);
        for (int m : pseudo()) {
            Board b = make(m);
            if (!b.attacked(b.kingSq(white), !white)) out.add(m);
        }
        return out;
    }

    // ---------- status ----------

    public int status() {
        if (legal().isEmpty()) return inCheck() ? CHECKMATE : STALEMATE;
        if (halfmove >= 100) return FIFTY;
        if (insufficient()) return MATERIAL;
        return ONGOING;
    }

    /**
     * Could this side still checkmate by any series of legal moves (FIDE 6.9)? Decided by material:
     * a fallen flag against a side that cannot is a draw.
     */
    public boolean canMate(boolean forWhite) {
        int knights = 0, ownColours = 0, theirColours = 0;
        int theirKnights = 0, theirPawns = 0, theirRooks = 0, theirBishops = 0;
        for (int i = 0; i < 64; i++) {
            int t = Math.abs(sq[i]);
            if (t == EMPTY || t == K) continue;
            int colour = 1 << (((i >> 3) + i) & 1);
            if ((sq[i] > 0) == forWhite) {
                if (t == P || t == R || t == Q) return true;
                if (t == N) knights++;
                if (t == B) ownColours |= colour;
            } else {
                if (t == N) theirKnights++;
                if (t == P) theirPawns++;
                if (t == R) theirRooks++;
                if (t == B) { theirBishops++; theirColours |= colour; }
            }
        }
        if (knights == 0 && ownColours == 0) return false;
        if (knights >= 2 || (knights == 1 && ownColours != 0) || ownColours == 3) return true;
        // a single knight needs one of the opponent's own pieces to block their king (a queen never helps)
        if (knights == 1) return theirKnights + theirPawns + theirRooks + theirBishops > 0;
        // bishops of one colour need a knight, a pawn or a bishop of the other colour
        return theirKnights > 0 || theirPawns > 0 || (theirColours & ~ownColours) != 0;
    }

    private boolean insufficient() {
        int minors = 0, bishopColours = 0;
        boolean knight = false;
        for (int i = 0; i < 64; i++) {
            int t = Math.abs(sq[i]);
            if (t == P || t == R || t == Q) return false;
            if (t == N) { minors++; knight = true; }
            if (t == B) { minors++; bishopColours |= 1 << (((i >> 3) + i) & 1); }
        }
        // a lone minor piece, or nothing but bishops that all stand on one square colour
        return minors <= 1 || (!knight && bishopColours != 3);
    }

    /** Position identity for repetition detection. */
    public String key() {
        StringBuilder sb = new StringBuilder(80);
        for (int i = 0; i < 64; i++) sb.append((char) ('a' + sq[i] + 6));
        sb.append(white ? 'w' : 'b').append(castling);
        if (ep >= 0 && epCapturable()) sb.append(ep);
        return sb.toString();
    }

    private boolean epCapturable() {
        int pawnRank = white ? (ep >> 3) - 1 : (ep >> 3) + 1;
        int mine = white ? P : -P;
        for (int df = -1; df <= 1; df += 2) {
            int f = (ep & 7) + df;
            if (f >= 0 && f < 8 && sq[pawnRank * 8 + f] == mine) return true;
        }
        return false;
    }

    // ---------- notation ----------

    /** Standard algebraic notation of a legal move in this position. */
    public String san(int m) {
        int from = fromSq(m), to = toSq(m), promo = promoOf(m);
        int p = sq[from];
        int t = Math.abs(p);
        String s;
        if (t == K && Math.abs((to & 7) - (from & 7)) == 2) {
            s = to > from ? "O-O" : "O-O-O";
        } else {
            boolean cap = sq[to] != 0 || (t == P && (from & 7) != (to & 7));
            StringBuilder sb = new StringBuilder();
            if (t == P) {
                if (cap) sb.append((char) ('a' + (from & 7)));
            } else {
                sb.append(LETTERS.charAt(t));
                boolean any = false, sameFile = false, sameRank = false;
                for (int o : legal()) {
                    if (o == m || toSq(o) != to || Math.abs(sq[fromSq(o)]) != t) continue;
                    any = true;
                    if ((fromSq(o) & 7) == (from & 7)) sameFile = true;
                    if ((fromSq(o) >> 3) == (from >> 3)) sameRank = true;
                }
                if (any) {
                    if (!sameFile) sb.append((char) ('a' + (from & 7)));
                    else if (!sameRank) sb.append((char) ('1' + (from >> 3)));
                    else sb.append(name(from));
                }
            }
            if (cap) sb.append('x');
            sb.append(name(to));
            if (promo != 0) sb.append('=').append(LETTERS.charAt(promo));
            s = sb.toString();
        }
        Board nb = make(m);
        if (nb.inCheck()) s += nb.legal().isEmpty() ? "#" : "+";
        return s;
    }
}
