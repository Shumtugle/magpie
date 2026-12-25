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
        return needs(text, into, null);
    }

    /**
     * The same for a line of a piece whose language is told. Two languages of
     * one script cannot be told apart by their letters, so there the language
     * decides; where the scripts differ, a line already in the letters of the
     * language asked for, a name or a quotation, still stays as it is.
     */
    static boolean needs(String text, String into, String told) {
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
        boolean intoCyrillic = cyrillic(into);
        if (told != null && told.length() > 0 && cyrillic(told) == intoCyrillic) {
            return !told.equals(into);
        }
        boolean mostlyCyrillic = cyrillic * 2 > letters;
        return intoCyrillic ? !mostlyCyrillic : mostlyCyrillic || !"en".equals(into);
    }

    private static boolean cyrillic(String language) {
        return "ru".equals(language) || "uk".equals(language) || "be".equals(language) || "bg".equals(language)
            || "sr".equals(language) || "mk".equals(language) || "kk".equals(language);
    }

    /** A piece shorter than this goes to the translator whole; a longer one in parts. */
    static final int PIECE = 900;

    /**
     * A paragraph parted where its sentences end, each part under the length
     * given, so a long one still goes in a bundle. A sentence longer than that
     * is cut at a space. The parts put together with spaces are the paragraph.
     */
    static List<String> pieces(String text, int most) {
        List<String> out = new ArrayList<String>();
        String s = key(text);
        while (s.length() > most) {
            int cut = -1;
            for (int k = most; k > most / 3; k--) {
                char c = s.charAt(k - 1);
                if ((c == '.' || c == '!' || c == '?' || c == ';') && s.charAt(k) == ' ') {
                    cut = k;
                    break;
                }
            }
            if (cut < 0) {
                cut = s.lastIndexOf(' ', most);
            }
            if (cut <= 0) {
                cut = most;
            }
            out.add(s.substring(0, cut).trim());
            s = s.substring(cut).trim();
        }
        if (s.length() > 0) {
            out.add(s);
        }
        return out;
    }

    /** A paragraph in the language asked for, when every piece of it is kept; otherwise nothing. */
    static synchronized String whole(Context context, String text, String into) {
        return whole(context, text, into, null);
    }

    /** The same for a paragraph of a piece whose language is told: made from that language first, made by itself failing that. */
    static synchronized String whole(Context context, String text, String into, String from) {
        StringBuilder b = new StringBuilder();
        for (String p : pieces(text, PIECE)) {
            String t = load(context, into).get(under(from, p));
            if (t == null) {
                t = load(context, into).get(p);
            }
            if (t == null) {
                return null;
            }
            b.append(b.length() > 0 ? " " : "").append(t);
        }
        return b.length() > 0 ? b.toString() : null;
    }

    /**
     * What a line is kept under: itself, or, in a piece whose language is
     * told, that language and the line. A title once turned from the wrong
     * language as a card is turned again from the right one in its piece. A
     * tab parts them, and no line has one.
     */
    private static String under(String from, String line) {
        return from == null || from.length() == 0 ? line : from + "\t" + line;
    }

    /** True while a line is on its way to a translator and has not come back. */
    static synchronized boolean pending(String line) {
        return pending(line, null);
    }

    /** The same for a line of a piece whose language is told. */
    static synchronized boolean pending(String line, String told) {
        return asking.contains(under(told, key(line)));
    }

    /** Lines that failed are tried again at once when asked for, not after the rest. */
    static synchronized void forget(List<String> lines) {
        for (String l : lines) {
            failed.remove(key(l));
        }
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
        List<String> lines = new ArrayList<String>();
        for (Item i : items) {
            lines.add(key(i.title));
            lines.add(gist(i.summary));
        }
        return wantedOf(context, lines, into);
    }

    /** Of these lines, the ones worth sending that are not yet translated, each once. */
    static synchronized List<String> wantedOf(Context context, List<String> lines, String into) {
        return wantedOf(context, lines, into, null);
    }

    private static synchronized List<String> wantedOf(Context context, List<String> lines, String into, String told) {
        Map<String, String> have = load(context, into);
        long now = System.currentTimeMillis();
        LinkedHashMap<String, Boolean> want = new LinkedHashMap<String, Boolean>();
        for (String l : lines) {
            String k = under(told, l);
            if (l.length() == 0 || have.containsKey(k) || asking.contains(k) || !needs(l, into, told)) {
                continue;
            }
            Long when = failed.get(k);
            if (when != null && now - when < REST) {
                continue;
            }
            want.put(l, Boolean.TRUE);
        }
        return new ArrayList<String>(want.keySet());
    }

    /**
     * Translates in the background whatever these items still lack. The
     * runnable is called on the main thread each time new lines are kept,
     * and only then, so it can redraw without asking for more.
     */
    static void fill(final Context context, List<Item> items, final String into, final Runnable learned) {
        start(context, wanted(context, items, into), into, learned);
    }

    /** The same for lines of a piece being read: its paragraphs, already parted into pieces. */
    static void fillLines(final Context context, List<String> lines, final String into, final Runnable learned) {
        fillLines(context, lines, into, null, learned);
    }

    /** The same, the language the lines are written in said: null leaves it to be found line by line. */
    static void fillLines(final Context context, List<String> lines, final String into, final String from,
        final Runnable learned) {
        start(context, wantedOf(context, lines, into), into, from, null, learned);
    }

    /** Lines of a piece whose language is told, once for all of them; empty when it could not be: then line by line. */
    static void fillPiece(final Context context, List<String> lines, final String into, final String told,
        final Runnable learned) {
        String from = told.length() > 0 ? told : null;
        start(context, wantedOf(context, lines, into, from), into, from, from, learned);
    }

    private static void start(final Context context, final List<String> want, final String into, final Runnable learned) {
        start(context, want, into, null, null, learned);
    }

    private static void start(final Context context, final List<String> want, final String into, final String from,
        final String told, final Runnable learned) {
        synchronized (Gloss.class) {
            if (want.isEmpty()) {
                return;
            }
            for (String l : want) {
                asking.add(under(told, l));
            }
            if (main == null) {
                main = new Handler(Looper.getMainLooper());
            }
        }
        final Context app = context.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                int got = 0;
                boolean phone = "ru".equals(into) && "phone".equals(Keep.mt(app)) && Local.ready(app);
                for (List<String> b : bundles(want, BUNDLE)) {
                    Map<String, String> back = phone ? onPhone(app, b, from) : ask(b, into, from);
                    if (!phone && back.isEmpty() && "ru".equals(into) && Local.ready(app)) {
                        /* The translator on the network is silent; the one on the phone takes over for the rest. */
                        Trace.note("gloss: the network is silent, on the phone from here");
                        phone = true;
                        back = onPhone(app, b, from);
                    }
                    /* The phone found no model for these lines' language: not a silence, the next bundle may be another. */
                    boolean skipped = back == UNMET;
                    if (skipped) {
                        back = new HashMap<String, String>();
                    }
                    synchronized (Gloss.class) {
                        long now = System.currentTimeMillis();
                        for (String l : b) {
                            String k = under(told, l);
                            asking.remove(k);
                            String t = back.get(l);
                            if (t == null) {
                                failed.put(k, now);
                            } else {
                                load(app, into).put(k, t);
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
                    if (back.isEmpty() && !skipped) {
                        /* A bundle came back with nothing: the translator is gone or tired, and the rest would fare the same. */
                        Trace.note("gloss: stopped, " + got + " of " + want.size() + " into " + into);
                        synchronized (Gloss.class) {
                            long now = System.currentTimeMillis();
                            for (String l : want) {
                                if (asking.remove(under(told, l))) {
                                    failed.put(under(told, l), now);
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

    /** What the phone gives for a bundle in a language it has no model for. */
    private static final Map<String, String> UNMET = new HashMap<String, String>();

    /** One bundle translated on the phone; nothing when the model or the engine fails. */
    private static Map<String, String> onPhone(Context context, List<String> bundle, String from) {
        try {
            Map<String, String> back = Local.translate(context, bundle, from);
            return back.isEmpty() && !Local.unmet().isEmpty() ? UNMET : back;
        } catch (Throwable t) {
            Trace.note("gloss: on the phone, " + t.getMessage());
            return new HashMap<String, String>();
        }
    }

    /**
     * One bundle sent, its lines matched with their translations. If the
     * line breaks did not survive, the lines are sent again one by one.
     */
    private static Map<String, String> ask(List<String> bundle, String into, String from) {
        Map<String, String> out = new HashMap<String, String>();
        StringBuilder joined = new StringBuilder();
        for (String l : bundle) {
            joined.append(joined.length() > 0 ? "\n" : "").append(l);
        }
        try {
            List<String> back = lines(parse(send(joined.toString(), into, from)), bundle.size());
            if (back != null) {
                for (int i = 0; i < bundle.size(); i++) {
                    out.put(bundle.get(i), back.get(i));
                }
                return out;
            }
            Trace.note("gloss: a bundle of " + bundle.size() + " lost its lines, one by one");
            for (String l : bundle) {
                String one = key(parse(send(l, into, from)));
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

    private static String send(String text, String into, String from) throws Exception {
        String address = Ways.asking("gloss", text).replace("{to}", into).replace("{from}", from == null ? "auto" : from);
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
