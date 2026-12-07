package io.github.shumtugle.magpie;

import android.content.Context;
import io.github.shumtugle.machine.Machine;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Translation made on the phone, without the network: a model fetched once
 * as a piece of the storehouse, kept in the application's own files, and run
 * by the translator built for the phone's processor (Machine, shared with
 * the other applications, its class and library copied in unchanged).
 *
 * The piece is named in assets/parts.json, copied from the storehouse's index
 * when the package is built; only that copy's sums are trusted. Its sources
 * are tried in order: the shelf, then the release. A piece of an older
 * version left on the phone is removed when the new one is fetched.
 */
final class Local {

    /** What the model's files are called inside the piece. */
    private static final String MODEL = "model.enru.intgemm.alphas.bin";
    private static final String SHORTLIST = "lex.50.50.enru.s2t.bin";
    private static final String VOCABULARY = "vocab.enru.spm";
    private static final String NOTICE = "NOTICE.txt";
    private static final String[] NEEDED = {MODEL, SHORTLIST, VOCABULARY, NOTICE};
    /** The model's own threads: two, so the phone stays light under a long piece. */
    private static final int WORKERS = 2;

    /** How a fetch goes, told on the main thread. */
    interface Heard {
        void step(long have, long all);

        void done(String why);
    }

    private static volatile boolean fetching;
    private static volatile long fetched;
    private static volatile long whole;
    private static Handler main;

    private static long model;
    private static String broken = "";

    private Local() {
    }

    // ------------------------------------------------------------------ the piece

    /** The piece as the package knows it: its tag, size, sum and sources; null if the package names none. */
    static JSONObject part(Context c) {
        try {
            InputStream in = c.getAssets().open("parts.json");
            String text = new String(drain(in), "UTF-8");
            JSONArray all = new JSONObject(text).getJSONArray("modules");
            for (int i = 0; i < all.length(); i++) {
                JSONObject m = all.getJSONObject(i);
                if ("translate".equals(m.optString("kind"))) {
                    return m;
                }
            }
        } catch (Exception none) {
            Trace.note("local: the package names no translation piece, " + none.getMessage());
        }
        return null;
    }

    /** How many megabytes the piece weighs, for the words on the screen. */
    static long megabytes(Context c) {
        JSONObject p = part(c);
        return p == null ? 0 : (p.optLong("bytes") + 524288) / 1048576;
    }

    private static File dir(Context c) {
        JSONObject p = part(c);
        return new File(c.getFilesDir(), p == null ? "translate" : p.optString("tag", "translate"));
    }

    /** True when the model is on the phone, unpacked whole. */
    static boolean ready(Context c) {
        File d = dir(c);
        if (!new File(d, "whole").exists()) {
            return false;
        }
        for (String n : NEEDED) {
            if (!new File(d, n).exists()) {
                return false;
            }
        }
        return true;
    }

    static boolean fetching() {
        return fetching;
    }

    /** How far the fetch has come, 0 to 100. */
    static int percent() {
        return whole <= 0 ? 0 : (int) (fetched * 100 / whole);
    }

    /** The words that came with the model: who made it, under which licence. */
    static String notice(Context c) {
        try {
            return new String(drain(new FileInputStream(new File(dir(c), NOTICE))), "UTF-8").trim();
        } catch (Exception none) {
            return "";
        }
    }

    /** The model taken off the phone, and the engine let go. */
    static synchronized void remove(Context c) {
        close();
        File d = dir(c);
        File[] in = d.listFiles();
        if (in != null) {
            for (File f : in) {
                f.delete();
            }
        }
        d.delete();
        Trace.note("local: the model is removed");
    }

    /** Pieces of other versions left in the application's files, removed: only the one the package names stays. */
    static void tidy(Context c) {
        JSONObject p = part(c);
        String keep = p == null ? "" : p.optString("tag");
        File[] all = c.getFilesDir().listFiles();
        if (all == null) {
            return;
        }
        for (File d : all) {
            String n = d.getName();
            if (d.isDirectory() && n.startsWith("translate") && !n.equals(keep) && !n.equals(keep + ".tmp")) {
                File[] in = d.listFiles();
                if (in != null) {
                    for (File f : in) {
                        f.delete();
                    }
                }
                d.delete();
                Trace.note("local: an older model removed, " + n);
            }
        }
    }

    /** Fetches the piece in the background: each source in turn, every part and the whole checked against the package's sums. */
    static void fetch(final Context context, final Heard heard) {
        if (fetching) {
            return;
        }
        fetching = true;
        fetched = 0;
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        final Context c = context.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                String why = null;
                try {
                    tidy(c);
                    JSONObject p = part(c);
                    if (p == null) {
                        throw new IOException("the package names no piece");
                    }
                    whole = p.getLong("bytes");
                    File zip = new File(c.getCacheDir(), p.getString("file"));
                    JSONArray sources = p.getJSONArray("sources");
                    String last = "no source answered";
                    boolean got = false;
                    for (int i = 0; i < sources.length() && !got; i++) {
                        try {
                            take(sources.getJSONObject(i), zip, heard);
                            if (zip.length() != whole || !sum(zip).equals(p.getString("sha256"))) {
                                throw new IOException("the piece is not the one the package names");
                            }
                            got = true;
                        } catch (Exception e) {
                            last = Net.why(e);
                            Trace.note("local: source " + (i + 1) + " failed, " + last);
                            zip.delete();
                        }
                    }
                    if (!got) {
                        throw new IOException(last);
                    }
                    unpack(zip, dir(c));
                    zip.delete();
                    Trace.note("local: the model is on the phone, " + whole + " bytes");
                } catch (Exception e) {
                    why = Net.why(e);
                    Trace.note("local: not fetched, " + why);
                }
                fetching = false;
                final String w = why;
                main.post(new Runnable() {
                    public void run() {
                        heard.done(w);
                    }
                });
            }
        }, "fetch").start();
    }

    /** One source written into the file: a single address, or parts joined in order, each checked as it comes. */
    private static void take(JSONObject source, File into, Heard heard) throws Exception {
        OutputStream out = new FileOutputStream(into);
        fetched = 0;
        try {
            if (source.has("parts")) {
                JSONArray parts = source.getJSONArray("parts");
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject part = parts.getJSONObject(i);
                    MessageDigest d = MessageDigest.getInstance("SHA-256");
                    Net.save(part.getString("url"), out, d, tell(heard));
                    if (!hex(d.digest()).equals(part.getString("sha256"))) {
                        throw new IOException("part " + (i + 1) + " is not the one the package names");
                    }
                }
            } else {
                Net.save(source.getString("url"), out, null, tell(heard));
            }
        } finally {
            out.close();
        }
    }

    private static Net.Flow tell(final Heard heard) {
        return new Net.Flow() {
            long told;

            public void more(int bytes) {
                fetched += bytes;
                if (fetched - told > 1048576 || fetched == whole) {
                    told = fetched;
                    final long have = fetched;
                    main.post(new Runnable() {
                        public void run() {
                            heard.step(have, whole);
                        }
                    });
                }
            }
        };
    }

    private static void unpack(File zip, File to) throws IOException {
        File tmp = new File(to.getPath() + ".tmp");
        File[] old = tmp.listFiles();
        if (old != null) {
            for (File f : old) {
                f.delete();
            }
        }
        tmp.mkdirs();
        ZipInputStream z = new ZipInputStream(new FileInputStream(zip));
        try {
            byte[] buf = new byte[1 << 16];
            for (ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                String name = new File(e.getName()).getName();
                if (e.isDirectory() || name.length() == 0) {
                    continue;
                }
                OutputStream out = new FileOutputStream(new File(tmp, name));
                for (int n; (n = z.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                }
                out.close();
            }
        } finally {
            z.close();
        }
        new FileOutputStream(new File(tmp, "whole")).close();
        File[] was = to.listFiles();
        if (was != null) {
            for (File f : was) {
                f.delete();
            }
        }
        to.delete();
        if (!tmp.renameTo(to)) {
            throw new IOException("the model could not be put in its place");
        }
    }

    // ------------------------------------------------------------------ the engine

    /** The translator and the model, opened once, the first time a line is asked for. */
    private static void open(Context c) throws Exception {
        if (model != 0) {
            return;
        }
        if (broken.length() > 0) {
            throw new Exception(broken);
        }
        if (!Machine.here()) {
            /* A library that cannot load on this phone will not load the next time either. */
            broken = "the translator does not run on this phone: " + Machine.why();
            Trace.note("local: " + broken);
            throw new Exception(broken);
        }
        long t = System.currentTimeMillis();
        File d = dir(c);
        model = Machine.open("en", "ru", new File(d, MODEL).getPath(), new File(d, VOCABULARY).getPath(),
            new File(d, SHORTLIST).getPath(), WORKERS);
        if (model == 0) {
            String why = Machine.error();
            Trace.note("local: the model did not open, " + why);
            throw new Exception(why);
        }
        Trace.note("local: opened in " + (System.currentTimeMillis() - t) + " ms");
    }

    private static void close() {
        if (model != 0) {
            Machine.close(model);
            model = 0;
        }
    }

    /** Lines in English, each in Russian, in one call; nothing for a line that comes back empty. */
    static synchronized Map<String, String> translate(Context c, List<String> lines) throws Exception {
        open(c);
        Map<String, String> out = new HashMap<String, String>();
        if (lines.isEmpty()) {
            return out;
        }
        long t = System.currentTimeMillis();
        String[] back = Machine.turn(model, lines.toArray(new String[0]));
        if (back == null) {
            throw new Exception(Machine.error());
        }
        int letters = 0;
        for (int i = 0; i < lines.size() && i < back.length; i++) {
            if (back[i] != null && back[i].trim().length() > 0) {
                out.put(lines.get(i), back[i].trim());
                letters += back[i].length();
            }
        }
        Trace.note("local: " + out.size() + " of " + lines.size() + " lines in "
            + (System.currentTimeMillis() - t) + " ms, " + letters + " letters");
        return out;
    }

    // ------------------------------------------------------------------ small things

    private static String sum(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        byte[] buf = new byte[1 << 16];
        for (int n; (n = in.read(buf)) > 0; ) {
            d.update(buf, 0, n);
        }
        in.close();
        return hex(d.digest());
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) {
            s.append(String.format("%02x", x & 0xff));
        }
        return s.toString();
    }

    private static byte[] drain(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }
}
