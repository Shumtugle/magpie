package io.github.shumtugle.magpie;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The places things are found, each read its own way and each giving the
 * same few fields: a list read as a list, an open search read as data, and
 * a search page read for the links it holds to articles.
 *
 * A page read for its links is read by the shape of the link, never by the
 * class names around it. Names change whenever a site is redrawn; the way it
 * spells the address of an article changes almost never, and is kept beside
 * the code where it can be mended.
 *
 * Every reading here is plain Java over text, so all of it is tried on a
 * desktop against saved answers before every build.
 */
final class Sources {

    private Sources() {
    }

    // ------------------------------------------------------------------ lists

    /** A site's list read into things found, as one source names them. */
    static ArrayList<Item> fromList(Feed f, String source) {
        ArrayList<Item> out = new ArrayList<Item>();
        for (Feed.Entry e : f.entries) {
            Item i = new Item();
            i.source = source;
            i.title = e.title;
            i.link = clean(e.link);
            i.talk = e.talk;
            i.summary = e.summary;
            i.author = e.author;
            i.when = e.when;
            i.picture = e.picture;
            i.from = f.shown();
            i.id = numberIn(i.link);
            if (i.id.length() == 0) {
                i.id = e.id.length() > 0 ? e.id : i.link;
            }
            out.add(i);
        }
        return out;
    }

    /** The last run of digits in an address's path: an article's number, where it has one. */
    static String numberIn(String address) {
        Matcher m = Pattern.compile("/(\\d{3,})/?(?:[?#].*)?$").matcher(address == null ? "" : address);
        return m.find() ? m.group(1) : "";
    }

    /** An address without the marks counters and newsletters put on it. */
    static String clean(String address) {
        if (address == null) {
            return "";
        }
        String a = address.trim();
        int q = a.indexOf('?');
        if (q < 0) {
            return a;
        }
        String fragment = "";
        int hash = a.indexOf('#', q);
        if (hash >= 0) {
            fragment = a.substring(hash);
            a = a.substring(0, hash);
        }
        StringBuilder kept = new StringBuilder();
        for (String part : a.substring(q + 1).split("&")) {
            String key = part.split("=", 2)[0].toLowerCase(Locale.ROOT);
            if (part.length() == 0 || key.startsWith("utm_") || key.equals("fbclid") || key.equals("gclid")) {
                continue;
            }
            kept.append(kept.length() > 0 ? "&" : "").append(part);
        }
        String base = a.substring(0, q);
        if (fragment.startsWith("#") && fragment.toLowerCase(Locale.ROOT).contains("cut")) {
            fragment = "";
        }
        return base + (kept.length() > 0 ? "?" + kept : "") + fragment;
    }

    // ------------------------------------------------------------------ the open search

    /**
     * The link board's answer, from its open search: each hit's number, its
     * title, where it points, who sent it, its points and its talk. A hit
     * that points nowhere is a question asked on the board itself; its words
     * come with it.
     */
    static ArrayList<Item> fromBoard(String json) {
        ArrayList<Item> out = new ArrayList<Item>();
        try {
            JSONArray hits = new JSONObject(json).optJSONArray("hits");
            if (hits == null) {
                return out;
            }
            for (int k = 0; k < hits.length(); k++) {
                JSONObject h = hits.getJSONObject(k);
                String title = h.optString("title", "");
                if (h.isNull("title") || title.length() == 0) {
                    continue;
                }
                Item i = new Item();
                i.source = Item.BOARD;
                i.id = h.optString("objectID", "");
                i.title = Feed.text(title, true);
                i.talk = Ways.with("board.talk", i.id);
                i.link = h.isNull("url") ? "" : clean(h.optString("url", ""));
                i.author = h.optString("author", "");
                i.points = h.isNull("points") ? -1 : h.optInt("points", -1);
                i.comments = h.isNull("num_comments") ? -1 : h.optInt("num_comments", -1);
                long at = h.optLong("created_at_i", -1L);
                i.when = at > 0 ? at * 1000L : Feed.when(h.optString("created_at", ""));
                if (!h.isNull("story_text")) {
                    i.text = h.optString("story_text", "");
                    i.summary = Feed.clip(Feed.text(i.text, true), 300);
                }
                out.add(i);
            }
        } catch (Exception unread) {
            Trace.note("sources: the board's answer did not read, " + unread.getClass().getSimpleName());
        }
        return out;
    }

    /** The small board's list, as data: each story's short number, title, link, score, talk, tags. */
    static ArrayList<Item> fromSmallBoard(String json) {
        ArrayList<Item> out = new ArrayList<Item>();
        try {
            JSONArray stories = new JSONArray(json);
            for (int k = 0; k < stories.length(); k++) {
                JSONObject s = stories.getJSONObject(k);
                Item i = new Item();
                i.source = Item.SMALL;
                i.id = s.optString("short_id", "");
                i.title = s.optString("title", "");
                i.talk = s.optString("comments_url", s.optString("short_id_url", ""));
                String url = s.optString("url", "");
                i.link = url.length() > 0 ? clean(url) : "";
                i.points = s.optInt("score", -1);
                i.comments = s.optInt("comment_count", -1);
                i.when = Feed.when(s.optString("created_at", ""));
                Object by = s.opt("submitter_user");
                if (by instanceof JSONObject) {
                    i.author = ((JSONObject) by).optString("username", "");
                } else if (by != null && by != JSONObject.NULL) {
                    i.author = String.valueOf(by);
                }
                String about = s.optString("description", "");
                if (about.length() > 0) {
                    i.text = about;
                    i.summary = Feed.clip(Feed.text(about, true), 300);
                }
                JSONArray tags = s.optJSONArray("tags");
                if (tags != null && tags.length() > 0 && i.summary.length() == 0) {
                    StringBuilder t = new StringBuilder();
                    for (int j = 0; j < tags.length(); j++) {
                        t.append(j > 0 ? " \u00B7 " : "").append(tags.optString(j));
                    }
                    i.from = t.toString();
                }
                if (i.title.length() > 0) {
                    out.add(i);
                }
            }
        } catch (Exception unread) {
            Trace.note("sources: the small board's list did not read, " + unread.getClass().getSimpleName());
        }
        return out;
    }

    // ------------------------------------------------------------------ a search page

    private static final Pattern ANCHOR = Pattern.compile("(?is)<a\\b([^>]*)>(.*?)</a>");
    private static final Pattern HREF = Pattern.compile("(?is)\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");

    /**
     * The articles a search page links to: every link on the page whose
     * path has the shape of an article on that site, in the page's order,
     * each once. Of all the links to one article the longest words are its
     * title: the title is longer than "read on" and "comments".
     */
    static ArrayList<Item> fromSearchPage(String html, String pageAddress, String pathShape, String source) {
        Map<String, String> found = new LinkedHashMap<String, String>();
        if (html == null || pathShape == null || pathShape.length() == 0) {
            return new ArrayList<Item>();
        }
        Pattern shape = Pattern.compile(pathShape);
        String host = Feed.host(pageAddress);
        Matcher a = ANCHOR.matcher(html);
        while (a.find()) {
            Matcher h = HREF.matcher(a.group(1));
            if (!h.find()) {
                continue;
            }
            String href = Feed.decode(h.group(1) != null ? h.group(1) : h.group(2)).trim();
            String full = Feed.resolve(pageAddress, href);
            if (!Feed.host(full).equals(host)) {
                continue;
            }
            String path = pathOf(full);
            if (!shape.matcher(path).find()) {
                continue;
            }
            String words = Feed.text(a.group(2), true);
            String key = full.replaceAll("[?#].*$", "");
            String before = found.get(key);
            if (before == null || words.length() > before.length()) {
                found.put(key, words);
            }
        }
        ArrayList<Item> out = new ArrayList<Item>();
        for (Map.Entry<String, String> e : found.entrySet()) {
            if (e.getValue().length() < 4) {
                continue;
            }
            Item i = new Item();
            i.source = source;
            i.link = e.getKey();
            i.title = e.getValue();
            i.id = numberIn(i.link);
            if (i.id.length() == 0) {
                i.id = i.link;
            }
            out.add(i);
        }
        return out;
    }

    private static String pathOf(String address) {
        Matcher m = Pattern.compile("(?i)^[a-z]+://[^/?#]+([^?#]*)").matcher(address);
        return m.find() ? (m.group(1).length() == 0 ? "/" : m.group(1)) : "";
    }

    // ------------------------------------------------------------------ together

    /**
     * Many lists as one stream: the newest first, and one piece once. The
     * same piece from two sources keeps the first, which takes the talk, the
     * points and the summary the other had and it lacked.
     */
    static ArrayList<Item> merge(List<List<Item>> lists) {
        Map<String, Item> by = new LinkedHashMap<String, Item>();
        for (List<Item> list : lists) {
            for (Item i : list) {
                String k = i.key();
                Item there = by.get(k);
                if (there == null) {
                    by.put(k, i);
                    continue;
                }
                if (there.talk.length() == 0) {
                    there.talk = i.talk;
                }
                if (there.points < 0) {
                    there.points = i.points;
                    there.comments = i.comments;
                }
                if (there.summary.length() == 0) {
                    there.summary = i.summary;
                }
                if (there.when < 0) {
                    there.when = i.when;
                }
                if (there.picture.length() == 0) {
                    there.picture = i.picture;
                }
                if (there.list.length() == 0) {
                    there.list = i.list;
                }
            }
        }
        ArrayList<Item> out = new ArrayList<Item>(by.values());
        java.util.Collections.sort(out, new java.util.Comparator<Item>() {
            public int compare(Item a, Item b) {
                long x = a.when < 0 ? Long.MIN_VALUE : a.when;
                long y = b.when < 0 ? Long.MIN_VALUE : b.when;
                return x > y ? -1 : x < y ? 1 : 0;
            }
        });
        return out;
    }

    /**
     * What was already gathered, searched without the network: every word
     * asked must be found in the title or the summary, forgiving a typo by the
     * length of the word, a swapped pair of letters, the wrong keyboard.
     */
    static ArrayList<Item> local(List<Item> all, String asked) {
        ArrayList<Item> out = new ArrayList<Item>();
        ArrayList<String> want = Near.words(asked);
        if (want.isEmpty()) {
            return out;
        }
        for (Item i : all) {
            ArrayList<String> have = Near.words(i.title + " " + i.summary + " " + i.from);
            boolean every = true;
            for (String w : want) {
                boolean one = false;
                for (String h : have) {
                    if (Near.like(w, h) || (w.length() >= 4 && h.startsWith(w))) {
                        one = true;
                        break;
                    }
                }
                if (!one) {
                    every = false;
                    break;
                }
            }
            if (every) {
                out.add(i);
            }
        }
        return out;
    }
}
