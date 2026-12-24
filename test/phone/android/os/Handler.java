package android.os;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** For the stand: one thread stands for the main one, and what waits on it can be called off. */
public class Handler {
    private static final ScheduledExecutorService MAIN =
        Executors.newSingleThreadScheduledExecutor(new java.util.concurrent.ThreadFactory() {
            public Thread newThread(Runnable r) { Thread t = new Thread(r, "main-of-the-stand"); t.setDaemon(true); return t; }
        });
    private static final java.util.List<Object[]> WAITING = new java.util.ArrayList<Object[]>();
    public Handler(Looper l) { }
    public final boolean post(Runnable r) { return postDelayed(r, 0); }
    public final boolean postDelayed(final Runnable r, long ms) {
        final Object[] one = {r};
        synchronized (WAITING) { WAITING.add(one); }
        MAIN.schedule(new Runnable() { public void run() {
            synchronized (WAITING) { if (!WAITING.remove(one)) return; }
            try { r.run(); } catch (Throwable t) { t.printStackTrace(); }
        } }, ms, TimeUnit.MILLISECONDS);
        return true;
    }
    public final void removeCallbacks(Runnable r) {
        synchronized (WAITING) { for (java.util.Iterator<Object[]> i = WAITING.iterator(); i.hasNext(); ) if (i.next()[0] == r) i.remove(); }
    }
}
