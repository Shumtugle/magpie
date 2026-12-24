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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Translation made on the phone, without the network: models fetched once
 * as pieces of the storehouse, kept in the application's own files, and run
 * by the translator built for the phone's processor (Machine, shared with
 * the other applications, its class and library copied in unchanged).
 *
 * Each model turns one language into another; a pair is written "de-en".
 * English into Russian is the base: it is named in assets/parts.json, copied
 * from the storehouse's index when the package is built. Other languages come
 * into English, named in the storehouse's index as fetched now and then, and
 * reach Russian through English: two models, two calls. Each piece's sources
 * are tried in order; a piece of an older version left on the phone is
 * removed when the new one is fetched.
 */
final class Local {

    /** The pair every other one goes through. */
    static final String BASE = "en-ru";
    private static final String NOTICE = "NOTICE.txt";
    /** The model's own threads: two, so the phone stays light under a long piece. */
    private static final int WORKERS = 2;
    /** Models kept open at once: the base and two others; the one asked for longest ago is closed. */
    private static final int OPEN_MOST = 3;
    /** How often the storehouse's index is asked again. */
    private static final long INDEX_AGE = 12L * 3600 * 1000;

    /** How a fetch goes, told on the main thread. */
    interface Heard {
        void step(long have, long all);

        void done(String why);
    }

    private static volatile boolean fetching;
    private static volatile String fetchingPair = "";
    private static volatile long fetched;
    private static volatile long whole;
    private static Handler main;

    /** The open models by pair, the one used last at the end. */
    private static final LinkedHashMap<String, Long> models = new LinkedHashMap<String, Long>(4, 0.75f, true);
    private static String broken = "";
    /** Languages met in lines that have no model on the phone yet, for the screen to offer. */
    private static final Set<String> unmet = Collections.synchronizedSet(new LinkedHashSet<String>());
    private static Map<String, JSONObject> known;

    private Local() {
    }

    // ------------------------------------------------------------------ the pieces

    /** The pair a piece turns: "translate-de-en" gives "de-en". */
    private static String pairOf(JSONObject m) {
        String id = m.optString("id");
        return id.startsWith("translate-") ? id.substring("translate-".length()) : "";
    }

    private static void collect(Map<String, JSONObject> into, String text, boolean own) throws Exception {
        JSONArray all = new JSONObject(text).getJSONArray("modules");
        for (int i = 0; i < all.length(); i++) {
            JSONObject m = all.getJSONObject(i);
            String pair = pairOf(m);
            if (!"translate".equals(m.optString("kind")) || !pair.matches("[a-z]{2,3}-[a-z]{2,3}")) {
                continue;
            }
            if (!own && !fromStorehouse(m)) {
                continue;
            }
            JSONObject had = into.get(pair);
            if (had == null || m.optInt("version") > had.optInt("version")) {
                into.put(pair, m);
            }
        }
    }

    /** A piece of the fetched index is taken only from the storehouse itself. */
    private static boolean fromStorehouse(JSONObject m) {
        JSONArray sources = m.optJSONArray("sources");
        String home = Ways.get("parts.home");
        if (sources == null || sources.length() == 0 || home.length() == 0) {
            return false;
        }
        for (int i = 0; i < sources.length(); i++) {
            JSONObject src = sources.optJSONObject(i);
            ArrayList<String> urls = new ArrayList<String>();
            if (src != null && src.has("parts")) {
                JSONArray parts = src.optJSONArray("parts");
                for (int k = 0; parts != null && k < parts.length(); k++) {
                    urls.add(parts.optJSONObject(k).optString("url"));
                }
            } else if (src != null) {
                urls.add(src.optString("url"));
            }
            for (String u : urls) {
                boolean ok = false;
                for (String h : home.split("\\s+")) {
                    ok |= u.startsWith(h);
                }
                if (!ok) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Every translation piece known: the package's own list, then the storehouse's index as last fetched. */
    static synchronized Map<String, JSONObject> pieces(Context c) {
        if (known != null) {
            return known;
        }
        Map<String, JSONObject> out = new TreeMap<String, JSONObject>();
        try {
            collect(out, new String(drain(c.getAssets().open("parts.json")), "UTF-8"), true);
        } catch (Exception none) {
            Trace.note("local: the package names no translation piece, " + none.getMessage());
        }
        File index = indexFile(c);
        if (index.exists()) {
            try {
                Map<String, JSONObject> base = new HashMap<String, JSONObject>(out);
                collect(out, new String(drain(new FileInputStream(index)), "UTF-8"), false);
                /* The base pair's sums are the package's own: the index may add pairs, not change it. */
                if (base.containsKey(BASE)) {
                    out.put(BASE, base.get(BASE));
                }
            } catch (Exception broken) {
                Trace.note("local: the kept index did not read, " + broken.getMessage());
            }
        }
        known = out;
        return out;
    }

    /** The base piece, as the package knows it; null if the package names none. */
    static JSONObject part(Context c) {
        return pieces(c).get(BASE);
    }

    /** The newest piece of the storehouse with this id, as the kept index names it; null when it names none. */
    static JSONObject newest(Context c, String id) {
        File index = indexFile(c);
        if (!index.exists()) {
            return null;
        }
        try {
            JSONArray all = new JSONObject(new String(drain(new FileInputStream(index)), "UTF-8")).getJSONArray("modules");
            JSONObject best = null;
            for (int i = 0; i < all.length(); i++) {
                JSONObject m = all.getJSONObject(i);
                if (id.equals(m.optString("id")) && fromStorehouse(m)
                    && (best == null || m.optInt("version") > best.optInt("version"))) {
                    best = m;
                }
            }
            return best;
        } catch (Exception broken) {
            return null;
        }
    }

    /** The languages that can come into Russian here: English and each with a model into English, by code. */
    static ArrayList<String> languages(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        if (part(c) == null) {
            return out;
        }
        out.add("en");
        for (String pair : pieces(c).keySet()) {
            if (pair.endsWith("-en") && !pair.equals("ru-en")) {
                out.add(pair.substring(0, pair.length() - 3));
            }
        }
        return out;
    }

    private static File indexFile(Context c) {
        return new File(c.getFilesDir(), "parts-index.json");
    }

    /** The storehouse's index fetched again when the kept one is old; done is told on the main thread if it changed. */
    static void refresh(Context context, final Runnable done) {
        final Context c = context.getApplicationContext();
        final File index = indexFile(c);
        if (index.exists() && System.currentTimeMillis() - index.lastModified() < INDEX_AGE) {
            return;
        }
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        new Thread(new Runnable() {
            public void run() {
                try {
                    String text = Net.get(Ways.get("parts.index")).text();
                    collect(new HashMap<String, JSONObject>(), text, false);
                    File tmp = new File(index.getPath() + ".tmp");
                    OutputStream out = new FileOutputStream(tmp);
                    out.write(text.getBytes("UTF-8"));
                    out.close();
                    if (!tmp.renameTo(index)) {
                        throw new IOException("the index could not be put in its place");
                    }
                    synchronized (Local.class) {
                        known = null;
                    }
                    Trace.note("local: the index fetched, " + languages(c).size() + " languages");
                    if (done != null) {
                        main.post(done);
                    }
                } catch (Exception e) {
                    Trace.note("local: the index did not come, " + Net.why(e));
                }
            }
        }, "index").start();
    }

    /** How many megabytes a pair's piece weighs, for the words on the screen. */
    static long megabytes(Context c, String pair) {
        JSONObject p = pieces(c).get(pair);
        return p == null ? 0 : (p.optLong("bytes") + 524288) / 1048576;
    }

    static long megabytes(Context c) {
        return megabytes(c, BASE);
    }

    private static File dir(Context c, String pair) {
        JSONObject p = pieces(c).get(pair);
        return new File(c.getFilesDir(), p == null ? "translate-" + pair : p.optString("tag", "translate-" + pair));
    }

    /** The file of a piece whose name starts so; null when there is none. */
    private static File file(File d, String start) {
        File[] in = d.listFiles();
        if (in != null) {
            for (File f : in) {
                if (f.getName().startsWith(start)) {
                    return f;
                }
            }
        }
        return null;
    }

    /** True when a pair's model is on the phone, unpacked whole. */
    static boolean ready(Context c, String pair) {
        File d = dir(c, pair);
        return new File(d, "whole").exists() && file(d, "model.") != null
            && (file(d, "vocab.") != null || file(d, "srcvocab.") != null);
    }

    static boolean ready(Context c) {
        return ready(c, BASE);
    }

    /** True when a language can come into Russian on the phone now. */
    static boolean canTurn(Context c, String language) {
        if (!ready(c, BASE)) {
            return false;
        }
        return "en".equals(language) || ready(c, language + "-en");
    }

    static boolean fetching() {
        return fetching;
    }

    /** The pair being fetched; empty when none is. */
    static String fetchingPair() {
        return fetching ? fetchingPair : "";
    }

    /** How far the fetch has come, 0 to 100. */
    static int percent() {
        return whole <= 0 ? 0 : (int) (fetched * 100 / whole);
    }

    /** The words that came with a model: who made it, under which licence. */
    static String notice(Context c, String pair) {
        try {
            return new String(drain(new FileInputStream(new File(dir(c, pair), NOTICE))), "UTF-8").trim();
        } catch (Exception none) {
            return "";
        }
    }

    static String notice(Context c) {
        return notice(c, BASE);
    }

    /** A model taken off the phone, and the engine let go of it. */
    static synchronized void remove(Context c, String pair) {
        close(pair);
        wipe(dir(c, pair));
        Trace.note("local: the model is removed, " + pair);
    }

    /** The base model off the phone, and with it every other: they reach Russian through it. */
    static synchronized void remove(Context c) {
        for (String pair : new ArrayList<String>(pieces(c).keySet())) {
            remove(c, pair);
        }
    }

    private static void wipe(File d) {
        File[] in = d.listFiles();
        if (in != null) {
            for (File f : in) {
                f.delete();
            }
        }
        d.delete();
    }

    /** Pieces of other versions left in the application's files, removed: only the ones known now stay. */
    static void tidy(Context c) {
        Map<String, JSONObject> all = pieces(c);
        File[] dirs = c.getFilesDir().listFiles();
        if (dirs == null) {
            return;
        }
        for (File d : dirs) {
            String n = d.getName().replaceAll("\\.tmp$", "");
            if (!d.isDirectory() || !n.startsWith("translate-")) {
                continue;
            }
            String pair = n.replaceAll("^translate-|-\\d+$", "");
            JSONObject p = all.get(pair);
            if (p != null && !p.optString("tag").equals(n) && !(fetching && pair.equals(fetchingPair))) {
                wipe(d);
                Trace.note("local: an older model removed, " + d.getName());
            }
        }
    }

    /** The base piece fetched. */
    static void fetch(final Context context, final Heard heard) {
        fetch(context, BASE, heard);
    }

    /** A pair's piece fetched, and the base before it when the base is not on the phone yet. */
    static void fetch(final Context context, final String pair, final Heard heard) {
        final ArrayList<String> queue = new ArrayList<String>();
        if (!pair.equals(BASE) && !ready(context, BASE)) {
            queue.add(BASE);
        }
        queue.add(pair);
        fetchAll(context, queue, heard);
    }

    /** Fetches pieces in the background, one after another: each source in turn, every part and the whole checked against the sums. */
    private static void fetchAll(final Context context, final List<String> queue, final Heard heard) {
        if (fetching) {
            return;
        }
        fetching = true;
        fetchingPair = queue.get(queue.size() - 1);
        fetched = 0;
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        final Context c = context.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                String why = null;
                try {
                  for (String pair : queue) {
                    fetchingPair = pair;
                    tidy(c);
                    JSONObject p = pieces(c).get(pair);
                    if (p == null) {
                        throw new IOException("no piece is named for " + pair);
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
                    unpack(zip, dir(c, pair));
                    zip.delete();
                    unmet.remove(pair.substring(0, pair.indexOf('-')));
                    Trace.note("local: the model is on the phone, " + pair + ", " + whole + " bytes");
                  }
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

    /** A pair's model, opened once, the first time a line is asked of it. */
    private static long open(Context c, String pair) throws Exception {
        Long had = models.get(pair);
        if (had != null) {
            return had.longValue();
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
        if (!ready(c, pair)) {
            throw new Exception("no model on the phone for " + pair);
        }
        while (models.size() >= OPEN_MOST) {
            String oldest = models.keySet().iterator().next();
            close(oldest);
        }
        long t = System.currentTimeMillis();
        File d = dir(c, pair);
        String from = pair.substring(0, pair.indexOf('-'));
        String into = pair.substring(pair.indexOf('-') + 1);
        File model = file(d, "model.");
        File shortlist = file(d, "lex.");
        String path = shortlist == null ? "" : shortlist.getPath();
        File vocab = file(d, "vocab.");
        long m;
        if (vocab != null) {
            m = Machine.open(from, into, model.getPath(), vocab.getPath(), path, WORKERS);
        } else {
            File target = file(d, "trgvocab.");
            m = Machine.openPair(from, into, model.getPath(), file(d, "srcvocab.").getPath(),
                target == null ? "" : target.getPath(), path, WORKERS);
        }
        if (m == 0) {
            String why = Machine.error();
            Trace.note("local: " + pair + " did not open, " + why);
            throw new Exception(why);
        }
        models.put(pair, m);
        Trace.note("local: " + pair + " opened in " + (System.currentTimeMillis() - t) + " ms");
        return m;
    }

    private static void close(String pair) {
        Long m = models.remove(pair);
        if (m != null) {
            Machine.close(m.longValue());
        }
    }

    /**
     * The language of a line, as a two-letter code: what the detector says
     * when it is sure; English when it only guesses at a line in Latin
     * letters (short titles fool it, and most of them are English); empty
     * when it cannot tell.
     */
    static String language(String line) {
        String said = said(line);
        boolean sure = !said.endsWith("?");
        /* A script named after the language (Chinese in its traditional letters) is the same language here. */
        String code = said.replace("?", "").replaceAll("-.*$", "");
        if (code.length() == 0 || (!sure && latin(line))) {
            return latin(line) ? "en" : code;
        }
        return code;
    }

    /** What the detector says of a text; nothing when there is none on this phone. */
    private static String said(String text) {
        try {
            String said = Machine.here() ? Machine.detect(text) : "";
            return said == null ? "" : said;
        } catch (Throwable old) {
            /* A library from before the detector: every line is taken for English. */
            return "";
        }
    }

    /** Prose of a piece looked at to tell its language, in letters. */
    static final int PROSE = 3000;

    /**
     * The language of a whole piece, told once by a good part of its words, so
     * that a short heading or a list item is not sent by itself to the wrong
     * model. Empty when it cannot be told: then each line is on its own, as
     * a card's title is.
     */
    static String tongue(Article a) {
        String prose = a.prose(PROSE);
        return tongue(said(prose), a.lang, prose);
    }

    /**
     * The same from what the detector said and what the page claims. A sure
     * detector is believed. One that only guesses, or says nothing, settles
     * nothing for a whole piece; the page's claim, a hint and no more, tips a
     * guess when it agrees with the letters. Otherwise empty.
     */
    static String tongue(String said, String claimed, String prose) {
        String code = said.replace("?", "").replaceAll("-.*$", "");
        if (code.length() == 0 || !said.endsWith("?")) {
            return code;
        }
        return claimed.matches("[a-z]{2}") && cyrillic(claimed) == mostlyCyrillic(prose) ? claimed : "";
    }

    /**
     * The language to read words in when nobody could tell it: the page's
     * claim where the letters bear it out, else Russian or English by the
     * letters; words with hardly any letters go on in the language before.
     */
    static String readIn(String claimed, String words, String before) {
        int letters = 0;
        for (int i = 0; i < words.length(); i++) {
            letters += Character.isLetter(words.charAt(i)) ? 1 : 0;
        }
        if (letters < 2 && before.length() > 0) {
            return before;
        }
        boolean ours = mostlyCyrillic(words);
        if (claimed.matches("[a-z]{2}") && (letters < 2 || cyrillic(claimed) == ours)) {
            return claimed;
        }
        return ours ? "ru" : "en";
    }

    private static boolean cyrillic(String language) {
        return "|ru|uk|be|bg|sr|mk|kk|".contains("|" + language + "|");
    }

    private static boolean mostlyCyrillic(String s) {
        int letters = 0;
        int ours = 0;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isLetter(s.charAt(i))) {
                letters++;
                ours += Character.UnicodeBlock.of(s.charAt(i)) == Character.UnicodeBlock.CYRILLIC ? 1 : 0;
            }
        }
        return ours * 2 > letters;
    }

    private static boolean latin(String s) {
        int letters = 0;
        int plain = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.isLetter(ch)) {
                letters++;
                if (Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.BASIC_LATIN
                    || Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.LATIN_1_SUPPLEMENT
                    || Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.LATIN_EXTENDED_A) {
                    plain++;
                }
            }
        }
        return letters > 0 && plain * 2 > letters;
    }

    /** Languages met in lines with no model on the phone, the first met first. */
    static ArrayList<String> unmet() {
        synchronized (unmet) {
            return new ArrayList<String>(unmet);
        }
    }

    /** Lines in English, each in Russian, in one call. */
    static Map<String, String> translate(Context c, List<String> lines) throws Exception {
        return translate(c, lines, "en");
    }

    /**
     * Lines into Russian: in the language given, or, with null, each in the
     * language it is found to be written in. English goes straight; another
     * language through English; a language with no model on the phone is left
     * out and remembered for the screen to offer. Nothing for a line that comes
     * back empty.
     */
    static synchronized Map<String, String> translate(Context c, List<String> lines, String from) throws Exception {
        Map<String, String> out = new HashMap<String, String>();
        if (lines.isEmpty()) {
            return out;
        }
        LinkedHashMap<String, ArrayList<String>> by = new LinkedHashMap<String, ArrayList<String>>();
        for (String l : lines) {
            String lang = from != null ? from : language(l);
            ArrayList<String> group = by.get(lang);
            if (group == null) {
                group = new ArrayList<String>();
                by.put(lang, group);
            }
            group.add(l);
        }
        for (Map.Entry<String, ArrayList<String>> g : by.entrySet()) {
            String lang = g.getKey();
            List<String> group = g.getValue();
            if ("ru".equals(lang)) {
                continue;
            }
            if (!canTurn(c, lang)) {
                if (lang.length() > 0 && !"en".equals(lang)) {
                    unmet.add(lang);
                }
                Trace.note("local: " + group.size() + " lines in " + (lang.length() > 0 ? lang : "an unknown language")
                    + ", no model for it");
                continue;
            }
            if ("en".equals(lang)) {
                out.putAll(turn(c, BASE, group));
                continue;
            }
            /* Through English: what the first model gives is what the second is given. */
            Map<String, String> mid = turn(c, lang + "-en", group);
            ArrayList<String> english = new ArrayList<String>();
            for (String l : group) {
                if (mid.containsKey(l)) {
                    english.add(mid.get(l));
                }
            }
            Map<String, String> russian = turn(c, BASE, english);
            for (String l : group) {
                String e = mid.get(l);
                if (e != null && russian.containsKey(e)) {
                    out.put(l, russian.get(e));
                }
            }
        }
        return out;
    }

    /** One model over a batch of lines, in one call. */
    private static Map<String, String> turn(Context c, String pair, List<String> lines) throws Exception {
        Map<String, String> out = new HashMap<String, String>();
        if (lines.isEmpty()) {
            return out;
        }
        long m = open(c, pair);
        long t = System.currentTimeMillis();
        String[] back = Machine.turn(m, lines.toArray(new String[0]));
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
        Trace.note("local: " + pair + ", " + out.size() + " of " + lines.size() + " lines in "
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
