package android.os;

/** For the stand: one thread stands for the main one. */
public class Handler {
    private static final java.util.concurrent.ExecutorService MAIN =
        java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
            public Thread newThread(Runnable r) { Thread t = new Thread(r, "main-of-the-stand"); t.setDaemon(true); return t; }
        });
    public Handler(Looper l) { }
    public final boolean post(Runnable r) { MAIN.execute(r); return true; }
}
