package io.github.shumtugle.machine;

/** For the stand: a translator that marks what went through it, and a detector told by a word. */
public final class Machine {
    public static volatile boolean runs = true;
    public static volatile int lines;
    /** How long a call to the translator takes; the detector waits for the same lock, as the real one does. */
    public static volatile int pause;
    private static final java.util.ArrayList<String> open = new java.util.ArrayList<String>();
    public static boolean here() { return runs; }
    public static String why() { return "not here"; }
    public static synchronized long open(String from, String into, String m, String v, String s, int w) { open.add(from + ">" + into); return open.size(); }
    public static long openPair(String from, String into, String m, String a, String b, String s, int w) { return open(from, into, m, a, s, w); }
    public static synchronized String detect(String t) { return t.contains(" der ") ? "de" : t.contains(" que ") ? "es" : "en?"; }
    public static synchronized String[] turn(long m, String[] in) {
        try { Thread.sleep(pause); } catch (InterruptedException stopped) { }
        String[] out = new String[in.length];
        for (int i = 0; i < in.length; i++) { out[i] = "[" + open.get((int) m - 1) + "] " + in[i]; lines++; }
        return out;
    }
    public static void close(long m) { }
    public static String error() { return ""; }
}
