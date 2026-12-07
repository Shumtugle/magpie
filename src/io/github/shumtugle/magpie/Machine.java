package io.github.shumtugle.magpie;

/**
 * The translator built for the phone's processor, reached through a small
 * native library that travels inside the package (64-bit ARM, Android 9 and
 * later). Each call blocks; the caller keeps it off the window's thread.
 */
final class Machine {

    private static String broken;

    private Machine() {
    }

    /** True once the library is loaded; false, with the reason kept, when this phone cannot load it. */
    static synchronized boolean here() {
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

    static synchronized String why() {
        return broken == null ? "" : broken;
    }

    /** A model opened from its files; 0 when the engine refuses them, the reason in error(). */
    static native long open(String from, String into, String model, String vocab, String shortlist, int workers);

    /** Lines turned into the other language, one for one; null when the engine fails, the reason in error(). */
    static native String[] turn(long model, String[] lines);

    static native void close(long model);

    static native String error();
}
