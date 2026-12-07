package io.github.shumtugle.magpie;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Words cut into the pieces a translation model knows, the way its own
 * cutter does it: the text made plain (compatibility forms folded, runs of
 * space made one, a space put in front, every space written as a low bar),
 * then the cut whose pieces' scores add up highest. A letter that no piece
 * holds stands alone as an unknown, and unknowns side by side are one.
 */
final class Pieces {

    /** How spaces are written inside pieces. */
    static final char BAR = '\u2581';

    private static final Charset UTF8 = Charset.forName("UTF-8");
    /** What an unknown letter costs, below the cheapest piece, so a known cut always wins. */
    private static final float UNKNOWN_BELOW = 10f;

    private final Map<String, Float> scores = new HashMap<String, Float>();
    private int longest = 1;
    private float unknown;

    private Pieces() {
    }

    /** The cutter out of its model file: a list of pieces, each with its score and kind. */
    static Pieces read(InputStream in) throws IOException {
        byte[] b = all(in);
        Pieces p = new Pieces();
        float least = 0f;
        int[] at = {0};
        while (at[0] < b.length) {
            long key = varint(b, at);
            int field = (int) (key >>> 3);
            int wire = (int) (key & 7);
            if (field == 1 && wire == 2) {
                int len = (int) varint(b, at);
                int end = at[0] + len;
                String piece = null;
                float score = 0f;
                int kind = 1;
                while (at[0] < end) {
                    long k = varint(b, at);
                    int f = (int) (k >>> 3);
                    int w = (int) (k & 7);
                    if (f == 1 && w == 2) {
                        int l = (int) varint(b, at);
                        piece = new String(b, at[0], l, UTF8);
                        at[0] += l;
                    } else if (f == 2 && w == 5) {
                        int bits = (b[at[0]] & 0xff) | (b[at[0] + 1] & 0xff) << 8
                            | (b[at[0] + 2] & 0xff) << 16 | (b[at[0] + 3] & 0xff) << 24;
                        score = Float.intBitsToFloat(bits);
                        at[0] += 4;
                    } else if (f == 3 && w == 0) {
                        kind = (int) varint(b, at);
                    } else {
                        skip(b, at, w);
                    }
                }
                at[0] = end;
                /* Only ordinary pieces take part in a cut; the unknown, the marks of a start and an end do not. */
                if (piece != null && (kind == 1 || kind == 4)) {
                    p.scores.put(piece, score);
                    p.longest = Math.max(p.longest, piece.length());
                    least = Math.min(least, score);
                }
            } else {
                skip(b, at, wire);
            }
        }
        p.unknown = least - UNKNOWN_BELOW;
        return p;
    }

    /** The text as the cutter sees it, spaces already low bars, one in front. */
    static String plain(String text) {
        String s = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC);
        StringBuilder b = new StringBuilder(s.length() + 1);
        boolean space = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            /* A zero-width space and the mark of a broken letter count as spaces, as the model's own cutter counts them. */
            if (Character.isWhitespace(c) || c == '\u00a0' || c == '\u200b' || c == '\ufffd') {
                space = true;
                continue;
            }
            if (Character.getType(c) == Character.CONTROL || c == '\ufeff') {
                continue;
            }
            if (space) {
                b.append(BAR);
                space = false;
            }
            b.append(c);
        }
        return b.toString();
    }

    /** The best cut of a text into pieces. */
    List<String> cut(String text) {
        String s = plain(text);
        int n = s.length();
        List<String> out = new ArrayList<String>();
        if (n == 0) {
            return out;
        }
        float[] best = new float[n + 1];
        int[] from = new int[n + 1];
        boolean[] known = new boolean[n + 1];
        for (int i = 1; i <= n; i++) {
            best[i] = Float.NEGATIVE_INFINITY;
        }
        for (int i = 0; i < n; i++) {
            if (best[i] == Float.NEGATIVE_INFINITY || Character.isLowSurrogate(s.charAt(i))) {
                continue;
            }
            boolean any = false;
            int most = Math.min(n, i + longest);
            for (int j = i + 1; j <= most; j++) {
                if (j < n && Character.isLowSurrogate(s.charAt(j))) {
                    continue;
                }
                Float sc = scores.get(s.substring(i, j));
                if (sc == null) {
                    continue;
                }
                float v = best[i] + sc;
                if (j == i + width(s, i)) {
                    any = true;
                }
                if (v > best[j]) {
                    best[j] = v;
                    from[j] = i;
                    known[j] = true;
                }
            }
            if (!any) {
                /* No piece is this one letter: it may stand alone as an unknown. */
                int j = i + width(s, i);
                float v = best[i] + unknown;
                if (v > best[j]) {
                    best[j] = v;
                    from[j] = i;
                    known[j] = false;
                }
            }
        }
        ArrayList<String> back = new ArrayList<String>();
        ArrayList<Boolean> kinds = new ArrayList<Boolean>();
        for (int j = n; j > 0; j = from[j]) {
            back.add(s.substring(from[j], j));
            kinds.add(known[j]);
        }
        boolean lastUnknown = false;
        for (int k = back.size() - 1; k >= 0; k--) {
            String piece = back.get(k);
            boolean unknownHere = !kinds.get(k);
            if (unknownHere && lastUnknown) {
                out.set(out.size() - 1, out.get(out.size() - 1) + piece);
            } else {
                out.add(piece);
            }
            lastUnknown = unknownHere;
        }
        return out;
    }

    /** Pieces put back into words. */
    static String join(List<String> pieces) {
        StringBuilder b = new StringBuilder();
        for (String p : pieces) {
            b.append(p);
        }
        return b.toString().replace(BAR, ' ').trim();
    }

    private static int width(String s, int i) {
        return Character.isHighSurrogate(s.charAt(i)) && i + 1 < s.length() ? 2 : 1;
    }

    private static long varint(byte[] b, int[] at) {
        long v = 0;
        int shift = 0;
        while (true) {
            int x = b[at[0]++] & 0xff;
            v |= (long) (x & 0x7f) << shift;
            if (x < 0x80) {
                return v;
            }
            shift += 7;
        }
    }

    private static void skip(byte[] b, int[] at, int wire) {
        if (wire == 0) {
            varint(b, at);
        } else if (wire == 1) {
            at[0] += 8;
        } else if (wire == 2) {
            int l = (int) varint(b, at);
            at[0] += l;
        } else if (wire == 5) {
            at[0] += 4;
        } else {
            throw new IllegalStateException("a field of an unknown kind: " + wire);
        }
    }

    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }
}
