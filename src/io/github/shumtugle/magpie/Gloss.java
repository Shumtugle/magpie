package io.github.shumtugle.magpie;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Short lines in another language: the titles and the few words under them
 * that the cards show. A page is translated whole by a translating address,
 * but cards are drawn here, not by a page, so their words are sent out in
 * bundles, one line each, and what comes back is kept, one small file per
 * language, so a title is asked for once and not every time it is drawn.
 *
 * Nothing waits for it. A card shows its own words until the translation is
 * there, and a line that failed is not asked for again for a while, so a
 * service that stopped answering costs one journal line, not a loop.
 */
final class Gloss {

    /** How many lines a language keeps; the oldest go first. */
    private static final int MOST = 4000;
    /** How long a bundle may be, in characters, so its address stays short. */
    static final int BUNDLE = 1400;
    /** How long the words under a title may be before they are cut. */
    static final int GIST = 280;
    /** How long a failed line waits before it is asked for again. */
    private static final long REST = 10 * 60 * 1000L;

    private static LinkedHashMap<String, String> known;
    private static String knownInto = "";
    private static final Set<String> asking = new HashSet<String>();
    private static final Map<String, Long> failed = new HashMap<String, Long>();
    private static Handler main;

    private Gloss() {
    }

    /** A line as it is sent and kept: its spaces folded, so one title is one key. */
    static String key(String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }

    /** The words under a title, cut at a word near the length a card can show. */
    static String gist(String summary) {
        String s = key(summary);
        if (s.length() <= GIST) {
            return s;
        }
        int cut = s.lastIndexOf(' ', GIST);
        return s.substring(0, cut > GIST / 2 ? cut : GIST) + "…";
    }

    /** The translation of a line, if one is kept; otherwise nothing. */
    static synchronized String of(Context context, String text, String into) {
        String k = key(text);
        if (k.length() == 0) {
            return null;
        }
        return load(context, into).get(k);
    }

    /**
     * Whether a line is worth sending: it has letters, and they are not
     * already of the language asked for. Only the scripts can be told apart
     * this cheaply, so a line in a language of the same script is sent and
     * comes back nearly as it went.
     */
    static boolean needs(String text, String into) {
        int letters = 0;
        int cyrillic = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isLetter(ch)) {
                letters++;
                if (Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.CYRILLIC) {
                    cyrillic++;
                }
            }
        }
        if (letters < 2) {
            return false;
        }
        boolean intoCyrillic = "ru".equals(into) || "uk".equals(into) || "be".equals(into)
            || "bg".equals(into) || "sr".equals(into) || "mk".equals(into) || "kk".equals(into);
        boolean mostlyCyrillic = cyrillic * 2 > letters;
        return intoCyrillic ? !mostlyCyrillic : mostlyCyrillic || !"en".equals(into);
    }

    /** Lines parted into bundles, each under the length given, each line whole. */
    static List<List<String>> bundles(List<String> lines, int most) {
        List<List<String>> out = new ArrayList<List<String>>();
        List<String> now = new ArrayList<String>();
        int size = 0;
        for (String l : lines) {
            if (!now.isEmpty() && size + l.length() + 1 > most) {
                out.add(now);
                now = new ArrayList<String>();
                size = 0;
            }
            now.add(l);
            size += l.length() + 1;
        }
        if (!now.isEmpty()) {
            out.add(now);
        }
        return out;
    }

    /**
     * The translated text out of an answer: the answer is a list whose first
     * part holds the text in pieces, each piece its translation first, and
     * the pieces put together keep the line breaks they were sent with.
     */
    static String parse(String answer) throws Exception {
        JSONArray all = new JSONArray(answer);
        JSONArray pieces = all.optJSONArray(0);
        StringBuilder b = new StringBuilder();
        if (pieces != null) {
            for (int i = 0; i < pieces.length(); i++) {
                JSONArray p = pieces.optJSONArray(i);
                if (p != null && !p.isNull(0)) {
                    b.append(p.optString(0, ""));
                }
            }
        }
        return b.toString();
    }

    /** The lines of a bundle's answer, or nothing if they cannot be matched one to one with what was sent. */
    static List<String> lines(String translated, int expected) {
        String[] parts = translated.split("\n", -1);
        List<String> out = new ArrayList<String>();
        for (String p : parts) {
            String k = key(p);
            if (k.length() > 0) {
                out.add(k);
            }
        }
        return out.size() == expected ? out : null;
    }

    /** Every line of these items that a card would show and that is not yet translated. */
    static synchronized List<String> wanted(Context context, List<Item> items, String into) {
        Map<String, String> have = load(context, into);
        long now = System.currentTimeMillis();
        LinkedHashMap<String, Boolean> want = new LinkedHashMap<String, Boolean>();
        for (Item i : items) {
            String[] both = {key(i.title), gist(i.summary)};
            for (String l : both) {
                if (l.length() == 0 || have.containsKey(l) || asking.contains(l) || !needs(l, into)) {
                    continue;
                }
                Long when = failed.get(l);
                if (when != null && now - when < REST) {
                    continue;
                }
                want.put(l, Boolean.TRUE);
            }
        }
        return new ArrayList<String>(want.keySet());
    }

    /**
     * Translates in the background whatever these items still lack. The
     * runnable is called on the main thread each time new lines are kept,
     * and only then, so it can redraw without asking for more.
     */
    static void fill(final Context context, List<Item> items, final String into, final Runnable learned) {
        final List<String> want;
        synchronized (Gloss.class) {
            want = wanted(context, items, into);
            if (want.isEmpty()) {
                return;
            }
            asking.addAll(want);
            if (main == null) {
                main = new Handler(Looper.getMainLooper());
            }
        }
        final Context app = context.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                int got = 0;
                for (List<String> b : bundles(want, BUNDLE)) {
                    Map<String, String> back = ask(b, into);
                    synchronized (Gloss.class) {
                        long now = System.currentTimeMillis();
                        for (String l : b) {
                            asking.remove(l);
                            String t = back.get(l);
                            if (t == null) {
                                failed.put(l, now);
                            } else {
                                load(app, into).put(l, t);
                                got++;
                            }
                        }
                        if (!back.isEmpty()) {
                            save(app, into);
                        }
                    }
                    if (!back.isEmpty()) {
                        main.post(learned);
                    }
                    if (back.isEmpty()) {
                        /* A bundle came back with nothing: the translator is gone or tired, and the rest would fare the same. */
                        Trace.note("gloss: stopped, " + got + " of " + want.size() + " into " + into);
                        synchronized (Gloss.class) {
                            long now = System.currentTimeMillis();
                            for (String l : want) {
                                if (asking.remove(l)) {
                                    failed.put(l, now);
                                }
                            }
                        }
                        return;
                    }
                }
                Trace.note("gloss: " + got + " of " + want.size() + " into " + into);
            }
        }, "gloss").start();
    }

    /**
     * One bundle sent, its lines matched with their translations. If the
     * line breaks did not survive, the lines are sent again one by one.
     */
    private static Map<String, String> ask(List<String> bundle, String into) {
        Map<String, String> out = new HashMap<String, String>();
        StringBuilder joined = new StringBuilder();
        for (String l : bundle) {
            joined.append(joined.length() > 0 ? "\n" : "").append(l);
        }
        try {
            List<String> back = lines(parse(send(joined.toString(), into)), bundle.size());
            if (back != null) {
                for (int i = 0; i < bundle.size(); i++) {
                    out.put(bundle.get(i), back.get(i));
                }
                return out;
            }
            Trace.note("gloss: a bundle of " + bundle.size() + " lost its lines, one by one");
            for (String l : bundle) {
                String one = key(parse(send(l, into)));
                if (one.length() > 0) {
                    out.put(l, one);
                }
                Thread.sleep(120);
            }
        } catch (Exception e) {
            Trace.note("gloss: " + Net.why(e));
        }
        return out;
    }

    private static String send(String text, String into) throws Exception {
        String address = Ways.asking("gloss", text).replace("{to}", into);
        if (address.length() == 0) {
            throw new Exception("no address for translating");
        }
        return Net.get(address).text();
    }

    // ------------------------------------------------------------------ the kept lines

    private static File file(Context context, String into) {
        return new File(context.getFilesDir(), "gloss-" + into.replaceAll("[^a-z]", "") + ".json");
    }

    private static LinkedHashMap<String, String> load(Context context, String into) {
        if (known != null && into.equals(knownInto)) {
            return known;
        }
        LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
        try {
            String text = Store.read(file(context, into));
            if (text.length() > 0) {
                JSONObject o = new JSONObject(text);
                JSONArray order = o.optJSONArray("order");
                JSONObject lines = o.optJSONObject("lines");
                if (order != null && lines != null) {
                    for (int i = 0; i < order.length(); i++) {
                        String k = order.optString(i);
                        if (lines.has(k)) {
                            m.put(k, lines.optString(k));
                        }
                    }
                }
            }
        } catch (Exception broken) {
            Trace.note("gloss: the kept lines did not read, " + broken.getMessage());
        }
        known = m;
        knownInto = into;
        return m;
    }

    private static void save(Context context, String into) {
        LinkedHashMap<String, String> m = load(context, into);
        Iterator<String> old = m.keySet().iterator();
        while (m.size() > MOST && old.hasNext()) {
            old.next();
            old.remove();
        }
        try {
            JSONObject o = new JSONObject();
            JSONArray order = new JSONArray();
            JSONObject lines = new JSONObject();
            for (Map.Entry<String, String> e : m.entrySet()) {
                order.put(e.getKey());
                lines.put(e.getKey(), e.getValue());
            }
            o.put("order", order);
            o.put("lines", lines);
            Store.write(file(context, into), o.toString());
        } catch (Exception unwritten) {
            Trace.note("gloss: not kept, " + unwritten.getMessage());
        }
    }
}
