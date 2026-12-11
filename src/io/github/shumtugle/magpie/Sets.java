package io.github.shumtugle.magpie;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Sets of lists to look through without taking them: every rubric of the
 * catalogue in a language, or one rubric. A set is read like one's own stream
 * and kept apart from it; switching back costs nothing. A set may be taken
 * whole into one's own lists.
 *
 * A set is named by a key: "lang:de" for the language, "rubric:" and the
 * rubric's key for one rubric.
 */
final class Sets {

    /** Lists read for a set at most: enough to fill a stream, few enough to read in a breath. */
    static final int MOST = 36;
    static final String LANG = "lang:";
    static final String RUBRIC = "rubric:";

    /** A set made ready to read. */
    static final class Set {
        String key = "";
        /** The language its lists are written in; empty when they are in several. */
        String lang = "";
        /** For one rubric, its name; for a language, empty: the screen names it. */
        String name = "";
        final ArrayList<String> feeds = new ArrayList<String>();
        /** Each list's rubric, by the list's address: the chips of the set's stream. */
        final Map<String, String> rubricOf = new LinkedHashMap<String, String>();
        /** How many lists the set holds in all, before it was cut to what is read. */
        int all;

        ArrayList<String[]> plan() {
            ArrayList<String[]> out = new ArrayList<String[]>();
            for (String f : feeds) {
                out.add(new String[] {Item.BLOG, f});
            }
            return out;
        }
    }

    private Sets() {
    }

    /** The languages the catalogue has rubrics in, other than English, with how many rubrics each: most first. */
    static List<Map.Entry<String, Integer>> languages(Context c) {
        Map<String, Integer> by = new TreeMap<String, Integer>();
        for (Catalog.Rubric r : Catalog.all(c)) {
            String l = r.language();
            if (!l.equals("en")) {
                Integer n = by.get(l);
                by.put(l, n == null ? 1 : n + 1);
            }
        }
        ArrayList<Map.Entry<String, Integer>> out = new ArrayList<Map.Entry<String, Integer>>(by.entrySet());
        java.util.Collections.sort(out, new java.util.Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return b.getValue() - a.getValue();
            }
        });
        return out;
    }

    /** A set by its key, made ready; null when the catalogue has nothing under it. */
    static Set of(Context c, String key, String into) {
        Set s = new Set();
        s.key = key;
        ArrayList<Catalog.Rubric> rubrics = new ArrayList<Catalog.Rubric>();
        if (key.startsWith(LANG)) {
            s.lang = key.substring(LANG.length());
            for (Catalog.Rubric r : Catalog.all(c)) {
                if (r.language().equals(s.lang)) {
                    rubrics.add(r);
                }
            }
        } else if (key.startsWith(RUBRIC)) {
            Catalog.Rubric r = Catalog.find(c, key.substring(RUBRIC.length()));
            if (r != null) {
                rubrics.add(r);
                s.lang = r.language();
                s.name = r.name(into);
            }
        }
        if (rubrics.isEmpty()) {
            return null;
        }
        /*
         * A country's own rubric before its regions and cities. The catalogue keeps each rubric's
         * lists in the order of their addresses, which says nothing of them: a day's draw takes
         * the place of that order, the same draw all day, another tomorrow. The rubrics take turns,
         * so a language's set is not one country's front pages alone.
         */
        ArrayList<Catalog.Rubric> wide = new ArrayList<Catalog.Rubric>();
        ArrayList<Catalog.Rubric> near = new ArrayList<Catalog.Rubric>();
        for (Catalog.Rubric r : rubrics) {
            (r.key.contains("|") ? near : wide).add(r);
        }
        wide.addAll(near);
        String day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).format(new java.util.Date());
        java.util.Random draw = new java.util.Random((key + day).hashCode());
        ArrayList<ArrayList<String>> drawn = new ArrayList<ArrayList<String>>();
        for (Catalog.Rubric r : wide) {
            ArrayList<String> f = new ArrayList<String>(r.feeds);
            java.util.Collections.shuffle(f, draw);
            drawn.add(f);
        }
        int round = 0;
        boolean any = true;
        while (s.feeds.size() < MOST && any) {
            any = false;
            for (int k = 0; k < wide.size(); k++) {
                Catalog.Rubric r = wide.get(k);
                ArrayList<String> mine = drawn.get(k);
                if (round < mine.size() && s.feeds.size() < MOST) {
                    String f = mine.get(round);
                    if (!s.rubricOf.containsKey(f)) {
                        s.feeds.add(f);
                        s.rubricOf.put(f, r.name(into));
                    }
                    any = true;
                }
            }
            round++;
        }
        for (Catalog.Rubric r : rubrics) {
            s.all += r.feeds.size();
        }
        return s;
    }

    /** The sets looked through last, the newest first; one's own stream is not among them. */
    static ArrayList<String> recent(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        for (String k : Keep.text(c, "sets.recent", "").split("\n")) {
            if (k.length() > 0) {
                out.add(k);
            }
        }
        return out;
    }

    static void touch(Context c, String key) {
        if (key.length() == 0) {
            return;
        }
        ArrayList<String> r = recent(c);
        r.remove(key);
        r.add(0, key);
        while (r.size() > 6) {
            r.remove(r.size() - 1);
        }
        StringBuilder b = new StringBuilder();
        for (String k : r) {
            b.append(k).append('\n');
        }
        Keep.saveText(c, "sets.recent", b.toString());
    }

    static void forget(Context c, String key) {
        ArrayList<String> r = recent(c);
        r.remove(key);
        StringBuilder b = new StringBuilder();
        for (String k : r) {
            b.append(k).append('\n');
        }
        Keep.saveText(c, "sets.recent", b.toString());
    }
}
