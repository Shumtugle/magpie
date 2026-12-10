package io.github.shumtugle.magpie;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lists by rubric, gathered by a community of readers and carried in the
 * package: topics, countries, cities, each with the language its lists are
 * written in. A list taken from here becomes a blog of one's own, kept under
 * its rubric as a topic; the catalogue itself is never read over the network.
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

    private Catalog() {
    }

    /** Every rubric, in the catalogue's order; read from the package once. */
    static synchronized List<Rubric> all(Context c) {
        if (all != null) {
            return all;
        }
        ArrayList<Rubric> out = new ArrayList<Rubric>();
        try {
            InputStream in = c.getAssets().open("catalog.json");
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
            Trace.note("catalog: " + out.size() + " rubrics");
        } catch (Exception e) {
            Trace.note("catalog: not read, " + e.getMessage());
        }
        all = out;
        return out;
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
