package io.github.shumtugle.machine;

/**
 * The translator built for the phone's processor, reached through a small
 * native library that travels inside the package (64-bit ARM, Android 9 and
 * later). Each call blocks; the caller keeps it off the window's thread.
 */
public final class Machine {

    private static String broken;

    private Machine() {
    }

    /** True once the library is loaded; false, with the reason kept, when this phone cannot load it. */
    public static synchronized boolean here() {
        if (broken == null) {
            try {
                if (android.os.Build.VERSION.SDK_INT < 28) {
                    throw new UnsatisfiedLinkError("needs Android 9 or later");
                }
                System.loadLibrary("machine");
                broken = "";
            } catch (Throwable t) {
                broken = t.getClass().getSimpleName() + ": " + t.getMessage();
            }
        }
        return broken.length() == 0;
    }

    public static synchronized String why() {
        return broken == null ? "" : broken;
    }

    /** A model opened from its files; 0 when the engine refuses them, the reason in error(). */
    public static native long open(String from, String into, String model, String vocab, String shortlist, int workers);

    /** The same for a model with two vocabularies, the source's and the target's; an empty target means one shared. */
    public static native long openPair(String from, String into, String model, String sourceVocab, String targetVocab,
        String shortlist, int workers);

    /** The language of a text as a two-letter code; with a question mark when the detector only guesses; empty when it cannot tell. */
    public static native String detect(String text);

    /** Lines turned into the other language, one for one; null when the engine fails, the reason in error(). */
    public static native String[] turn(long model, String[] lines);

    public static native void close(long model);

    public static native String error();
}
