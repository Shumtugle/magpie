package io.github.shumtugle.magpie;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * A piece as read: its name, where it lives, and its body as a run of
 * blocks. A block is what the eye takes as one thing: a heading, a
 * paragraph, a list item, a quotation, a piece of code, a picture.
 *
 * Words keep their links as spans over the text, so the reader can make
 * them live and every way out (markdown, a document, an archive) can write
 * them in its own manner.
 */
final class Article {

    static final int PARA = 0;
    static final int HEAD = 1;
    static final int ITEM = 2;
    static final int QUOTE = 3;
    static final int CODE = 4;
    static final int PICTURE = 5;
    static final int RULE = 6;

    static final class Link {
        final int from;
        final int to;
        final String href;

        Link(int from, int to, String href) {
            this.from = from;
            this.to = to;
            this.href = href;
        }
    }

    static final class Block {
        int kind = PARA;
        /** For a heading, how high it stands, one the highest; for an item, how deep. */
        int level = 1;
        String text = "";
        /** A picture's address. */
        String src = "";
        final ArrayList<Link> links = new ArrayList<Link>();
        /** In an ordered list, the item's number; nought otherwise. */
        int number;
    }

    String title = "";
    String link = "";
    String site = "";
    String author = "";
    long when = -1L;
    /** The language the page says it is written in, as two letters, or empty: a hint, pages often say wrong. */
    String lang = "";
    /** The language it is found to be written in, told once for the whole piece; null until told, empty when it cannot be. Not kept. */
    volatile String tongue;
    final ArrayList<Block> blocks = new ArrayList<Block>();

    /** The heading a block stands under, or empty before the first. */
    String sectionOf(int i) {
        for (int k = Math.min(i, blocks.size() - 1); k >= 0; k--) {
            if (blocks.get(k).kind == HEAD) {
                return blocks.get(k).text;
            }
        }
        return "";
    }

    /** All the words, without pictures. */
    String plain() {
        StringBuilder b = new StringBuilder();
        for (Block k : blocks) {
            if (k.text.length() > 0) {
                b.append(k.text).append("\n\n");
            }
        }
        return b.toString().trim();
    }

    /**
     * Enough of the piece's own prose to tell its language by: paragraphs
     * first, for headings and list items are full of names; code never.
     */
    String prose(int most) {
        StringBuilder b = new StringBuilder();
        for (int round = 0; round < 2 && b.length() < most; round++) {
            for (Block k : blocks) {
                boolean plain = k.kind == PARA;
                boolean other = k.kind == HEAD || k.kind == ITEM || k.kind == QUOTE;
                if ((round == 0 ? plain : other) && b.length() < most) {
                    b.append(k.text).append(' ');
                }
            }
        }
        return b.length() > most ? b.substring(0, most) : b.toString();
    }

    /** The first paragraph that says something, for a short account of the piece. */
    String lead(int most) {
        for (Block k : blocks) {
            if (k.kind == PARA && k.text.length() > 60) {
                return Feed.clip(k.text, most);
            }
        }
        return blocks.isEmpty() ? "" : Feed.clip(blocks.get(0).text, most);
    }

    // ------------------------------------------------------------------ markdown

    /**
     * The piece as markdown: a heading with its name, where it came from and
     * when, then the body. Pictures are written as links to where they live,
     * or, given a map of local names, to the files kept beside it.
     */
    String markdown(java.util.Map<String, String> localPictures) {
        StringBuilder b = new StringBuilder();
        b.append("# ").append(title.replace('\n', ' ')).append("\n\n");
        b.append("<").append(link).append(">");
        String meta = meta();
        if (meta.length() > 0) {
            b.append("  \n").append(meta);
        }
        b.append("\n\n");
        int ordered = 0;
        for (Block k : blocks) {
            if (k.kind != ITEM && ordered > 0) {
                /* A list ends with a blank line, or what follows is read as part of its last item. */
                b.append("\n");
            }
            switch (k.kind) {
                case HEAD:
                    b.append("######".substring(0, Math.min(6, k.level + 1))).append(' ').append(inline(k)).append("\n\n");
                    break;
                case ITEM:
                    for (int d = 1; d < k.level; d++) {
                        b.append("  ");
                    }
                    if (k.number > 0) {
                        b.append(k.number).append(". ");
                    } else {
                        b.append("- ");
                    }
                    b.append(inline(k)).append("\n");
                    ordered++;
                    break;
                case QUOTE:
                    for (String line : inline(k).split("\n")) {
                        b.append("> ").append(line).append("\n");
                    }
                    b.append("\n");
                    break;
                case CODE: {
                    String fence = k.text.contains("```") ? "~~~" : "```";
                    b.append(fence).append("\n").append(k.text).append("\n").append(fence).append("\n\n");
                    break;
                }
                case PICTURE: {
                    String where = localPictures != null && localPictures.containsKey(k.src)
                        ? localPictures.get(k.src) : k.src;
                    b.append("![").append(k.text.replace("]", "")).append("](").append(where).append(")\n\n");
                    break;
                }
                case RULE:
                    b.append("---\n\n");
                    break;
                default:
                    b.append(inline(k)).append("\n\n");
            }
            if (k.kind != ITEM) {
                ordered = 0;
            }
        }
        return b.toString().replaceAll("\n{3,}", "\n\n").trim() + "\n";
    }

    /** Who wrote it and when, in one line, or empty. */
    String meta() {
        StringBuilder m = new StringBuilder();
        if (author.length() > 0) {
            m.append(author);
        }
        if (when > 0) {
            if (m.length() > 0) {
                m.append(" · ");
            }
            m.append(new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(when)));
        }
        return m.toString();
    }

    /** A block's words with its links written as markdown links. */
    private static String inline(Block k) {
        if (k.links.isEmpty()) {
            return escape(k.text);
        }
        StringBuilder b = new StringBuilder();
        int at = 0;
        for (Link l : k.links) {
            if (l.from < at || l.to > k.text.length() || l.from >= l.to) {
                continue;
            }
            b.append(escape(k.text.substring(at, l.from)));
            b.append('[').append(escape(k.text.substring(l.from, l.to))).append("](").append(l.href.replace(")", "%29")).append(')');
            at = l.to;
        }
        b.append(escape(k.text.substring(at)));
        return b.toString();
    }

    /** Only what would change the meaning is escaped; the rest of the words stay as written. */
    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("*", "\\*").replace("_", "\\_").replace("[", "\\[")
            .replace("`", "\\`");
    }

    /** A name for files made of it: its words in Latin letters, short, without signs a file system minds. */
    String fileName() {
        String base = Translit.latin(title).toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.length() > 60) {
            base = base.substring(0, 60).replaceAll("-[^-]*$", "");
        }
        return base.length() == 0 ? "article" : base;
    }

    // ------------------------------------------------------------------ kept

    JSONObject json() {
        JSONObject o = new JSONObject();
        try {
            o.put("title", title);
            o.put("link", link);
            o.put("site", site);
            o.put("author", author);
            o.put("when", when);
            o.put("lang", lang);
            JSONArray all = new JSONArray();
            for (Block k : blocks) {
                JSONObject j = new JSONObject();
                j.put("k", k.kind);
                if (k.level != 1) {
                    j.put("l", k.level);
                }
                if (k.text.length() > 0) {
                    j.put("t", k.text);
                }
                if (k.src.length() > 0) {
                    j.put("s", k.src);
                }
                if (k.number > 0) {
                    j.put("n", k.number);
                }
                if (!k.links.isEmpty()) {
                    JSONArray ls = new JSONArray();
                    for (Link l : k.links) {
                        ls.put(new JSONArray().put(l.from).put(l.to).put(l.href));
                    }
                    j.put("a", ls);
                }
                all.put(j);
            }
            o.put("blocks", all);
        } catch (Exception never) {
            Trace.note("article: not written, " + never.getClass().getSimpleName());
        }
        return o;
    }

    static Article of(JSONObject o) {
        Article a = new Article();
        a.title = o.optString("title", "");
        a.link = o.optString("link", "");
        a.site = o.optString("site", "");
        a.author = o.optString("author", "");
        a.when = o.optLong("when", -1L);
        a.lang = o.optString("lang", "");
        JSONArray all = o.optJSONArray("blocks");
        if (all != null) {
            for (int i = 0; i < all.length(); i++) {
                JSONObject j = all.optJSONObject(i);
                if (j == null) {
                    continue;
                }
                Block k = new Block();
                k.kind = j.optInt("k", PARA);
                k.level = j.optInt("l", 1);
                k.text = j.optString("t", "");
                k.src = j.optString("s", "");
                k.number = j.optInt("n", 0);
                JSONArray ls = j.optJSONArray("a");
                if (ls != null) {
                    for (int m = 0; m < ls.length(); m++) {
                        JSONArray l = ls.optJSONArray(m);
                        if (l != null && l.length() == 3) {
                            k.links.add(new Link(l.optInt(0), l.optInt(1), l.optString(2)));
                        }
                    }
                }
                a.blocks.add(k);
            }
        }
        return a;
    }
}
