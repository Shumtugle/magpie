package io.github.shumtugle.magpie;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lists by rubric, gathered by a community of readers: topics, countries,
 * cities, each with the language its lists are written in. A list taken from
 * here becomes a blog of one's own, kept under its rubric as a topic.
 *
 * The catalogue is a piece of the storehouse. The package carries the version
 * it was built with; a newer one named in the storehouse's index is fetched in
 * the background, checked by its size and sum, and read from then on.
 */
final class Catalog {

    /** One rubric: its names, its lists, their language. */
    static final class Rubric {
        String key = "";
        /** A word of the application naming it, for a rubric whose catalogue names it in English only. */
        String word = "";
        String lang = "en";
        final Map<String, String> names = new HashMap<String, String>();
        final ArrayList<String> feeds = new ArrayList<String>();

        /** Its name in the language asked for: the catalogue's own, else the application's word, else the English. */
        String name(String language) {
            String n = names.get(language);
            if (n != null && n.length() > 0) {
                return n;
            }
            if (word.length() > 0 && Words.active()) {
                String w = Words.s(word);
                if (w.length() > 0 && !w.equals(word)) {
                    return w;
                }
            }
            n = names.get("en");
            return n == null ? key : n;
        }

        /** The language as a plain two-letter code, its script or country left off. */
        String language() {
            String l = lang.replaceAll("[-_].*$", "").toLowerCase(java.util.Locale.ROOT);
            /* One rubric writes Greek by the country's code. */
            return "gr".equals(l) ? "el" : l;
        }
    }

    private static List<Rubric> all;
    /** The version of the catalogue the package carries. */
    private static final int CARRIED = 1;
    private static final String ID = "catalog-feeds";
    private static volatile boolean fetching;

    private Catalog() {
    }

    /** Every rubric, in the catalogue's order; read from the package once. */
    static synchronized List<Rubric> all(Context c) {
        if (all != null) {
            return all;
        }
        ArrayList<Rubric> out = new ArrayList<Rubric>();
        try {
            File fetched = fetched(c);
            InputStream in = fetched != null ? new FileInputStream(fetched) : c.getAssets().open("catalog.json");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) {
                bytes.write(buf, 0, n);
            }
            in.close();
            JSONArray rs = new JSONObject(new String(bytes.toByteArray(), "UTF-8")).getJSONArray("rubrics");
            for (int i = 0; i < rs.length(); i++) {
                JSONObject o = rs.getJSONObject(i);
                Rubric r = new Rubric();
                r.key = o.optString("key");
                r.word = o.optString("word");
                r.lang = o.optString("lang", "en");
                JSONObject names = o.optJSONObject("names");
                if (names != null) {
                    for (java.util.Iterator<String> k = names.keys(); k.hasNext(); ) {
                        String n = k.next();
                        r.names.put(n, names.optString(n));
                    }
                }
                JSONArray feeds = o.optJSONArray("feeds");
                for (int f = 0; feeds != null && f < feeds.length(); f++) {
                    r.feeds.add(feeds.optString(f));
                }
                out.add(r);
            }
            Trace.note("catalog: " + out.size() + " rubrics, version " + version(c));
        } catch (Exception e) {
            Trace.note("catalog: not read, " + e.getMessage());
        }
        all = out;
        return out;
    }

    /** The newest catalogue fetched and unpacked whole; null when none is newer than the carried one. */
    private static File fetched(Context c) {
        File best = null;
        int top = CARRIED;
        File[] dirs = c.getFilesDir().listFiles();
        for (int i = 0; dirs != null && i < dirs.length; i++) {
            String n = dirs[i].getName();
            File f = new File(dirs[i], "catalog.json");
            if (n.matches(ID + "-\\d+") && f.exists()) {
                int v = Integer.parseInt(n.substring(ID.length() + 1));
                if (v > top) {
                    top = v;
                    best = f;
                }
            }
        }
        return best;
    }

    /** The version read now. */
    static int version(Context c) {
        File f = fetched(c);
        return f == null ? CARRIED : Integer.parseInt(f.getParentFile().getName().substring(ID.length() + 1));
    }

    /**
     * A newer catalogue, when the storehouse's index names one, fetched in the
     * background from each source in turn; done is told on the main thread
     * once it is in place. Older ones are let go.
     */
    static void refresh(Context context, final Runnable done) {
        final Context c = context.getApplicationContext();
        final JSONObject m = Local.newest(c, ID);
        if (m == null || m.optInt("version") <= version(c) || fetching) {
            return;
        }
        fetching = true;
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(new Runnable() {
            public void run() {
                try {
                    take(c, m);
                    synchronized (Catalog.class) {
                        all = null;
                    }
                    if (done != null) {
                        main.post(done);
                    }
                } catch (Exception e) {
                    Trace.note("catalog: the newer one did not come, " + Net.why(e));
                } finally {
                    fetching = false;
                }
            }
        }, "catalog").start();
    }

    private static void take(Context c, JSONObject m) throws Exception {
        String tag = m.getString("tag");
        File zip = new File(c.getCacheDir(), tag + ".zip");
        JSONArray sources = m.getJSONArray("sources");
        Exception last = null;
        boolean got = false;
        for (int i = 0; i < sources.length() && !got; i++) {
            String url = sources.getJSONObject(i).optString("url");
            if (url.length() == 0) {
                continue;
            }
            try {
                MessageDigest sum = MessageDigest.getInstance("SHA-256");
                FileOutputStream out = new FileOutputStream(zip);
                try {
                    Net.save(url, out, sum, null);
                } finally {
                    out.close();
                }
                if (zip.length() != m.optLong("bytes") || !hex(sum.digest()).equals(m.optString("sha256"))) {
                    throw new java.io.IOException("not the piece the index names");
                }
                got = true;
            } catch (Exception e) {
                last = e;
                Trace.note("catalog: " + Feed.host(url) + " " + Net.why(e));
            }
        }
        if (!got) {
            zip.delete();
            throw last != null ? last : new java.io.IOException("no source");
        }
        File dir = new File(c.getFilesDir(), tag);
        File tmp = new File(c.getFilesDir(), tag + ".tmp");
        File into = new File(tmp, "catalog.json");
        tmp.mkdirs();
        ZipInputStream z = new ZipInputStream(new java.io.FileInputStream(zip));
        boolean found = false;
        for (ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
            if ("catalog.json".equals(e.getName())) {
                FileOutputStream out = new FileOutputStream(into);
                byte[] buf = new byte[65536];
                for (int n; (n = z.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                }
                out.close();
                found = true;
            }
        }
        z.close();
        zip.delete();
        if (!found || !tmp.renameTo(dir)) {
            throw new java.io.IOException("the catalogue could not be put in its place");
        }
        File[] dirs = c.getFilesDir().listFiles();
        for (int i = 0; dirs != null && i < dirs.length; i++) {
            if (dirs[i].getName().startsWith(ID + "-") && !dirs[i].getName().equals(tag)) {
                File[] in = dirs[i].listFiles();
                for (int k = 0; in != null && k < in.length; k++) {
                    in[k].delete();
                }
                dirs[i].delete();
            }
        }
        Trace.note("catalog: " + tag + " in place");
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) {
            s.append(String.format("%02x", x & 0xff));
        }
        return s.toString();
    }

    static Rubric find(Context c, String key) {
        for (Rubric r : all(c)) {
            if (r.key.equals(key)) {
                return r;
            }
        }
        return null;
    }
}
