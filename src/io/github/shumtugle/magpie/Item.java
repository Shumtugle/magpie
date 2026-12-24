package io.github.shumtugle.magpie;

import org.json.JSONObject;

/**
 * One thing found: a piece someone wrote, as a source names it. Whatever the
 * source, it comes to the same few fields, so the stream and the search
 * treat all of them alike.
 */
final class Item {

    static final String SITE = "site";
    static final String BOARD = "board";
    static final String SMALL = "small";
    static final String BLOG = "blog";

    /** Which source it came from. */
    String source = "";
    /** The source's own number for it, or its link when it has none. */
    String id = "";
    String title = "";
    /** Where the piece itself is. */
    String link = "";
    /** Where it is talked over, if anywhere. */
    String talk = "";
    String summary = "";
    String author = "";
    /** For a blog, the list's own name. */
    String from = "";
    /** The list it was read from, for the topic that list is kept under. */
    String list = "";
    /** The other lists that brought it too, parted by spaces. */
    String also = "";
    /** A picture of it, as its list or its page names one; empty when none is known. */
    String picture = "";
    long when = -1L;
    int points = -1;
    int comments = -1;
    /** Text the source itself carries, for a piece that has no page of its own. */
    String text = "";

    /** A source's name as shown: the language module's word for it, or the name kept beside the code. */
    static String name(String source) {
        String w = Words.s("src_" + source);
        if (w.length() > 0 && !w.equals("src_" + source)) {
            return w;
        }
        return Ways.get(source + ".name");
    }

    /** One spelling of the link, by which the same piece from two sources is told as one. */
    String key() {
        String k = Feed.canonical(link.length() > 0 ? link : talk);
        return k.length() > 0 ? k : source + ":" + id;
    }

    /** The host the piece lives on, without its www. */
    String host() {
        return Feed.host(link.length() > 0 ? link : talk);
    }

    /** Every list that brought the other is a list that brought this one. */
    void broughtBy(Item other) {
        for (String l : (other.list + " " + other.also).trim().split(" ")) {
            if (l.length() > 0 && !(" " + list + " " + also + " ").contains(" " + l + " ")) {
                if (list.length() == 0) {
                    list = l;
                } else {
                    also = (also + " " + l).trim();
                }
            }
        }
    }

    JSONObject json() {
        JSONObject o = new JSONObject();
        try {
            o.put("source", source);
            o.put("id", id);
            o.put("title", title);
            o.put("link", link);
            o.put("talk", talk);
            o.put("summary", summary);
            o.put("author", author);
            o.put("from", from);
            if (list.length() > 0) {
                o.put("list", list);
            }
            if (also.length() > 0) {
                o.put("also", also);
            }
            if (picture.length() > 0) {
                o.put("picture", picture);
            }
            o.put("when", when);
            o.put("points", points);
            o.put("comments", comments);
            if (text.length() > 0) {
                o.put("text", text);
            }
        } catch (Exception never) {
            Trace.note("item: not written, " + never.getClass().getSimpleName());
        }
        return o;
    }

    static Item of(JSONObject o) {
        Item i = new Item();
        i.source = o.optString("source", "");
        i.id = o.optString("id", "");
        i.title = o.optString("title", "");
        i.link = o.optString("link", "");
        i.talk = o.optString("talk", "");
        i.summary = o.optString("summary", "");
        i.author = o.optString("author", "");
        i.from = o.optString("from", "");
        i.list = o.optString("list", "");
        i.also = o.optString("also", "");
        i.picture = o.optString("picture", "");
        i.when = o.optLong("when", -1L);
        i.points = o.optInt("points", -1);
        i.comments = o.optInt("comments", -1);
        i.text = o.optString("text", "");
        return i;
    }
}
