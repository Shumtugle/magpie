package io.github.shumtugle.magpie;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The picture a piece's own page names for itself, for a card whose list
 * names none: only the head of the page is read, and what was found, or that
 * nothing was, is kept, so a page is asked once. Two pages are asked at a time.
 */
final class Faces {

    /** The head of a page is rarely longer; a page that names no picture by then names none. */
    private static final int HEAD = 96 * 1024;
    /** The answers kept: the newest, at most so many. */
    private static final int KEPT = 4000;
    private static final ExecutorService WORK = Executors.newFixedThreadPool(2);
    private static Map<String, String> known;
    private static final java.util.Set<String> asking = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    private static Handler main;
    private static boolean dirty;

    /** Told on the main thread of the picture a page names; empty when it names none. */
    interface Found {
        void found(String picture);
    }

    private Faces() {
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "faces.txt");
    }

    private static synchronized Map<String, String> all(Context c) {
        if (known != null) {
            return known;
        }
        known = new LinkedHashMap<String, String>(256, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, String> e) {
                return size() > KEPT;
            }
        };
        try {
            FileInputStream in = new FileInputStream(file(c));
            byte[] b = new byte[(int) file(c).length()];
            int got = 0;
            for (int n; got < b.length && (n = in.read(b, got, b.length - got)) > 0; ) {
                got += n;
            }
            in.close();
            for (String line : new String(b, 0, got, "UTF-8").split("\n")) {
                int tab = line.indexOf('\t');
                if (tab > 0) {
                    known.put(line.substring(0, tab), line.substring(tab + 1));
                }
            }
        } catch (Exception none) {
            Trace.note("faces: none kept yet");
        }
        return known;
    }

    /** The picture a page was found to name: empty when it names none, null when it has not been asked. */
    static synchronized String known(Context c, String link) {
        return link == null || link.length() == 0 ? "" : all(c).get(link);
    }

    /** A page asked for its picture in the background, once. */
    static void look(Context context, final String link, final Found then) {
        final Context c = context.getApplicationContext();
        if (link == null || link.length() == 0 || known(c, link) != null || !asking.add(link)) {
            return;
        }
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        WORK.execute(new Runnable() {
            public void run() {
                String picture = "";
                try {
                    Net.Got got = Net.head(link, HEAD);
                    picture = Feed.pagePicture(got.text(), got.address);
                } catch (Throwable t) {
                    /* A page that does not answer now may answer later: nothing is kept. */
                    asking.remove(link);
                    Trace.note("faces: " + Feed.host(link) + " " + Net.why(t));
                    return;
                }
                synchronized (Faces.class) {
                    all(c).put(link, picture);
                    dirty = true;
                }
                asking.remove(link);
                final String p = picture;
                main.post(new Runnable() {
                    public void run() {
                        then.found(p);
                    }
                });
            }
        });
    }

    /** What was found written to the phone, when anything new was. */
    static synchronized void keep(Context c) {
        if (!dirty || known == null) {
            return;
        }
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : known.entrySet()) {
            b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        }
        try {
            File tmp = new File(file(c).getPath() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(b.toString().getBytes("UTF-8"));
            out.close();
            if (tmp.renameTo(file(c))) {
                dirty = false;
            }
        } catch (Exception e) {
            Trace.note("faces: not kept, " + e.getMessage());
        }
    }
}
