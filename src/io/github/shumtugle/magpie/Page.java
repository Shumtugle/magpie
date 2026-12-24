package io.github.shumtugle.magpie;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A web page read for the piece in it, and nothing around it: no menus, no
 * buttons, no neighbours, no counters.
 *
 * Where the site is known, its body is found by the one mark the site puts
 * on it, kept beside the code. Elsewhere the page's own word for an article
 * is believed first; failing that, the body is the part of the page where
 * the paragraphs are: every paragraph's words are counted to the box that
 * holds it, and the box with the most words is the piece. Menus and lists of
 * links have few paragraphs; a piece has many.
 *
 * The body found is then walked once and laid out as blocks, with links kept
 * over their words and pictures kept by their addresses. Markup the eye
 * would not read as text is passed over with all it holds.
 */
final class Page {

    private Page() {
    }

    /** One step of the walk: a tag opened, a tag closed, or words between. */
    static final class Token {
        static final int OPEN = 0;
        static final int CLOSE = 1;
        static final int WORDS = 2;

        int kind;
        String name = "";
        String raw = "";
        boolean alone;
        Map<String, String> attrs;

        String attr(String key) {
            String v = attrs == null ? null : attrs.get(key);
            return v == null ? "" : Feed.decode(v);
        }
    }

    private static final Pattern ATTR = Pattern.compile(
        "(?is)([a-z_:][-a-z0-9_:.]*)\\s*(?:=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?");
    private static final String[] VOID = {"br", "img", "hr", "meta", "link", "input", "source", "wbr", "col", "area", "base", "embed", "track", "param"};
    /** Elements whose insides are never words to read. */
    private static final String[] SKIP = {"script", "style", "noscript", "svg", "template", "iframe", "button",
        "form", "select", "textarea", "nav", "aside", "footer", "canvas", "video", "audio", "object", "math"};
    /** Elements that hold others and can be the piece. */
    private static final String[] BOX = {"div", "section", "article", "main", "td", "body"};
    /** Class or id words of the parts of a page that sit beside a piece, never in it. */
    private static final Pattern BESIDE = Pattern.compile(
        "(?i)(^|[-_\\s])(comments?|share|sharing|social|related|subscribe|newsletter|advert|ads?|banner|promo|sidebar|footer|breadcrumbs?|cookie|popup|modal|menu)([-_\\s]|$)");

    /** The whole page as a walk of tokens; nothing in it is refused. */
    static ArrayList<Token> tokens(String html) {
        ArrayList<Token> out = new ArrayList<Token>();
        int at = 0;
        int n = html.length();
        while (at < n) {
            int open = html.indexOf('<', at);
            if (open < 0) {
                words(out, html.substring(at));
                break;
            }
            if (open > at) {
                words(out, html.substring(at, open));
            }
            if (html.startsWith("<!--", open)) {
                int c = html.indexOf("-->", open + 4);
                at = c < 0 ? n : c + 3;
                continue;
            }
            if (open + 1 >= n) {
                break;
            }
            char after = html.charAt(open + 1);
            if (after == '!' || after == '?') {
                int c = html.indexOf('>', open);
                at = c < 0 ? n : c + 1;
                continue;
            }
            if (!(Character.isLetter(after) || after == '/')) {
                words(out, "<");
                at = open + 1;
                continue;
            }
            int close = tagEnd(html, open);
            if (close < 0) {
                break;
            }
            String inside = html.substring(open + 1, close).trim();
            at = close + 1;
            Token t = new Token();
            if (inside.startsWith("/")) {
                t.kind = Token.CLOSE;
                t.name = inside.substring(1).trim().split("[\\s/]")[0].toLowerCase(Locale.ROOT);
                out.add(t);
                continue;
            }
            t.kind = Token.OPEN;
            t.alone = inside.endsWith("/");
            if (t.alone) {
                inside = inside.substring(0, inside.length() - 1);
            }
            int space = 0;
            while (space < inside.length() && !Character.isWhitespace(inside.charAt(space))) {
                space++;
            }
            t.name = inside.substring(0, space).toLowerCase(Locale.ROOT);
            t.attrs = new HashMap<String, String>();
            Matcher m = ATTR.matcher(inside.substring(space));
            while (m.find()) {
                String v = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
                t.attrs.put(m.group(1).toLowerCase(Locale.ROOT), v == null ? "" : v);
            }
            if (isVoid(t.name)) {
                t.alone = true;
            }
            out.add(t);
            /* What a script or a style holds is not markup; it is skipped whole, to its own end. */
            if (!t.alone && (t.name.equals("script") || t.name.equals("style"))) {
                int end = html.toLowerCase(Locale.ROOT).indexOf("</" + t.name, at);
                at = end < 0 ? n : end;
            }
        }
        return out;
    }

    private static void words(ArrayList<Token> out, String raw) {
        if (raw.length() == 0) {
            return;
        }
        Token t = new Token();
        t.kind = Token.WORDS;
        t.raw = raw;
        out.add(t);
    }

    private static int tagEnd(String t, int open) {
        char quote = 0;
        for (int i = open + 1; i < t.length(); i++) {
            char c = t.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static boolean isVoid(String name) {
        for (String v : VOID) {
            if (v.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean in(String name, String[] set) {
        for (String v : set) {
            if (v.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Where an element opened at a token ends: its matching close, counting its own kind inside it. */
    static int endOf(ArrayList<Token> t, int start) {
        String name = t.get(start).name;
        if (t.get(start).alone) {
            return start;
        }
        int depth = 0;
        for (int i = start; i < t.size(); i++) {
            Token k = t.get(i);
            if (k.name.equals(name)) {
                if (k.kind == Token.OPEN && !k.alone) {
                    depth++;
                } else if (k.kind == Token.CLOSE) {
                    depth--;
                    if (depth == 0) {
                        return i;
                    }
                }
            }
        }
        return t.size() - 1;
    }

    // ------------------------------------------------------------------ the piece

    /** The piece in a page; address is where the page came from, for its short links. */
    static Article read(String html, String address) {
        Article a = new Article();
        a.link = address;
        a.site = Feed.host(address);
        if (html == null) {
            return a;
        }
        ArrayList<Token> t = tokens(html);
        heads(t, a);
        int[] span = known(t, a.site);
        String how = "known";
        if (span == null) {
            span = largest(t, "article");
            how = "article";
        }
        if (span == null) {
            span = largest(t, "main");
            how = "main";
        }
        if (span == null) {
            span = densest(t);
            how = "densest";
        }
        if (span == null) {
            span = new int[] {0, t.size() - 1};
            how = "whole";
        }
        lay(t, span[0], span[1], address, a, !how.equals("known"));
        trimHead(a);
        Trace.note("page: " + a.site + ", body " + how + ", " + a.blocks.size() + " blocks");
        return a;
    }

    private static final java.util.regex.Pattern LONE_DATE = java.util.regex.Pattern.compile(
        "^[\\p{L}\\d ,./:-]{0,12}\\d{4}[-./]\\d{1,2}[-./]\\d{1,4}[\\p{L}\\d ,.:-]{0,12}$|^\\d{1,2}[ ./-]\\p{L}{3,10}\\.?[ ./-]\\d{2,4}$");

    /**
     * The top of a body often repeats what is already said above it: the name
     * again as a heading, and the date on a line of its own. Among the first
     * few blocks, before the first that says something, those are taken off.
     */
    static void trimHead(Article a) {
        String name = Near.norm(a.title);
        int looked = 0;
        int k = 0;
        while (k < a.blocks.size() && looked < 5) {
            Article.Block b = a.blocks.get(k);
            String t = b.text.trim();
            boolean repeat = (b.kind == Article.HEAD || b.kind == Article.PARA) && name.length() > 0
                && Near.norm(t).equals(name);
            boolean date = b.kind == Article.PARA && LONE_DATE.matcher(t).find();
            if (repeat || date) {
                a.blocks.remove(k);
                looked++;
                continue;
            }
            if (b.kind == Article.PARA && t.length() > 80) {
                break;
            }
            k++;
            looked++;
        }
    }

    /** The name, who wrote it, when, and the language, from the page's head and its marks. */
    private static void heads(ArrayList<Token> t, Article a) {
        String og = "";
        String plain = "";
        String h1 = "";
        for (int i = 0; i < t.size(); i++) {
            Token k = t.get(i);
            if (k.kind != Token.OPEN) {
                continue;
            }
            if (k.name.equals("html") && a.lang.length() == 0) {
                String l = k.attr("lang");
                a.lang = l.matches("(?i)[a-z]{2}(?:[-_].*)?") ? l.substring(0, 2).toLowerCase(Locale.ROOT) : "";
            } else if (k.name.equals("meta")) {
                String key = (k.attr("property") + k.attr("name")).toLowerCase(Locale.ROOT);
                String v = k.attr("content").trim();
                if (key.equals("og:title") && og.length() == 0) {
                    og = v;
                } else if ((key.equals("author") || key.equals("article:author")) && a.author.length() == 0
                    && !v.startsWith("http")) {
                    a.author = v;
                } else if ((key.equals("article:published_time") || key.equals("date")) && a.when < 0) {
                    a.when = Feed.when(v);
                }
            } else if (k.name.equals("title") && plain.length() == 0) {
                plain = Feed.text(wordsUntil(t, i), true);
            } else if (k.name.equals("h1") && h1.length() == 0) {
                h1 = Feed.text(wordsUntil(t, i), true);
            } else if (k.name.equals("time") && a.when < 0) {
                a.when = Feed.when(k.attr("datetime"));
            }
        }
        a.title = h1.length() > 0 ? h1 : og.length() > 0 ? og : plain;
    }

    private static String wordsUntil(ArrayList<Token> t, int open) {
        int end = endOf(t, open);
        StringBuilder b = new StringBuilder();
        for (int i = open + 1; i < end; i++) {
            if (t.get(i).kind == Token.WORDS) {
                b.append(t.get(i).raw);
            }
        }
        return b.toString();
    }

    /** The body of a known site: the element that carries the site's own mark. */
    private static int[] known(ArrayList<Token> t, String host) {
        String mark = Ways.get("body." + host);
        if (mark.length() == 0) {
            return null;
        }
        for (int i = 0; i < t.size(); i++) {
            Token k = t.get(i);
            if (k.kind == Token.OPEN && !k.alone && (" " + k.attr("class") + " ").contains(mark)) {
                return new int[] {i, endOf(t, i)};
            }
        }
        return null;
    }

    /** Of the elements of one kind, the one with the most words in paragraphs. */
    private static int[] largest(ArrayList<Token> t, String name) {
        int[] best = null;
        int most = 200;
        for (int i = 0; i < t.size(); i++) {
            Token k = t.get(i);
            if (k.kind == Token.OPEN && !k.alone && k.name.equals(name)) {
                int end = endOf(t, i);
                int words = paragraphWords(t, i, end);
                if (words > most) {
                    most = words;
                    best = new int[] {i, end};
                }
            }
        }
        return best;
    }

    private static int paragraphWords(ArrayList<Token> t, int from, int to) {
        int count = 0;
        int inP = 0;
        for (int i = from; i <= to && i < t.size(); i++) {
            Token k = t.get(i);
            if (k.name.equals("p") || k.name.equals("pre") || k.name.equals("li")) {
                if (k.kind == Token.OPEN && !k.alone) {
                    inP++;
                } else if (k.kind == Token.CLOSE && inP > 0) {
                    inP--;
                }
            } else if (k.kind == Token.WORDS && inP > 0) {
                count += k.raw.trim().length();
            }
        }
        return count;
    }

    /**
     * The box that holds the most paragraph words directly: each paragraph's
     * words go to the nearest box around it, and the richest box is the
     * piece. A box whose class says it sits beside a piece earns nothing.
     */
    private static int[] densest(ArrayList<Token> t) {
        ArrayList<Integer> boxes = new ArrayList<Integer>();
        Map<Integer, Integer> score = new HashMap<Integer, Integer>();
        Map<Integer, Integer> ends = new HashMap<Integer, Integer>();
        ArrayList<int[]> stack = new ArrayList<int[]>();
        int inP = 0;
        int pBox = -1;
        int skipping = -1;
        for (int i = 0; i < t.size(); i++) {
            Token k = t.get(i);
            if (skipping >= 0) {
                if (i >= skipping) {
                    skipping = -1;
                }
                continue;
            }
            if (k.kind == Token.OPEN && !k.alone && in(k.name, SKIP)) {
                skipping = endOf(t, i);
                continue;
            }
            if (k.kind == Token.OPEN && !k.alone && in(k.name, BOX)) {
                int end = endOf(t, i);
                ends.put(i, end);
                boolean aside = BESIDE.matcher(k.attr("class") + " " + k.attr("id")).find();
                stack.add(new int[] {i, end, aside ? 1 : 0});
                boxes.add(i);
            }
            while (!stack.isEmpty() && i > stack.get(stack.size() - 1)[1]) {
                stack.remove(stack.size() - 1);
            }
            if (k.name.equals("p") || k.name.equals("pre")) {
                if (k.kind == Token.OPEN && !k.alone) {
                    inP++;
                    pBox = -1;
                    for (int s = stack.size() - 1; s >= 0; s--) {
                        pBox = stack.get(s)[2] == 1 ? -1 : stack.get(s)[0];
                        break;
                    }
                } else if (k.kind == Token.CLOSE && inP > 0) {
                    inP--;
                }
            } else if (k.kind == Token.WORDS && inP > 0 && pBox >= 0) {
                Integer was = score.get(pBox);
                score.put(pBox, (was == null ? 0 : was) + k.raw.trim().length());
            }
        }
        int best = -1;
        int most = 120;
        for (Map.Entry<Integer, Integer> e : score.entrySet()) {
            if (e.getValue() > most) {
                most = e.getValue();
                best = e.getKey();
            }
        }
        if (best < 0) {
            return null;
        }
        /* A piece written as several boxes side by side: the box around them, when it holds little else. */
        int end = ends.get(best);
        int total = paragraphWords(t, 0, t.size() - 1);
        if (most * 2 < total) {
            for (int s = boxes.size() - 1; s >= 0; s--) {
                int b = boxes.get(s);
                int e = ends.get(b);
                if (b < best && e >= end) {
                    int words = paragraphWords(t, b, e);
                    if (words * 10 >= total * 8 && words <= most * 3) {
                        return new int[] {b, e};
                    }
                }
            }
        }
        return new int[] {best, end};
    }

    // ------------------------------------------------------------------ laying out

    /** The walk from one token to another, laid out as blocks. */
    private static void lay(ArrayList<Token> t, int from, int to, String base, Article a, boolean strict) {
        Layer l = new Layer(a, base);
        for (int i = from; i <= to && i < t.size(); i++) {
            Token k = t.get(i);
            if (k.kind == Token.WORDS) {
                l.words(k.raw);
                continue;
            }
            String n = k.name;
            if (k.kind == Token.OPEN) {
                if (!k.alone && (in(n, SKIP) || (strict && i > from && BESIDE.matcher(k.attr("class") + " " + k.attr("id")).find()))) {
                    i = endOf(t, i);
                    continue;
                }
                if (n.equals("pre")) {
                    int end = endOf(t, i);
                    StringBuilder code = new StringBuilder();
                    for (int j = i + 1; j < end; j++) {
                        Token c = t.get(j);
                        if (c.kind == Token.WORDS) {
                            code.append(Feed.decode(c.raw));
                        } else if (c.kind == Token.OPEN && c.name.equals("br")) {
                            code.append('\n');
                        }
                    }
                    l.code(code.toString());
                    i = end;
                    continue;
                }
                if (n.equals("img")) {
                    String src = k.attr("data-src");
                    if (src.length() == 0) {
                        src = k.attr("data-original");
                    }
                    if (src.length() == 0) {
                        src = k.attr("src");
                    }
                    String w = k.attr("width");
                    boolean tiny = w.matches("[0-2]");
                    if (src.length() > 0 && !src.startsWith("data:") && !tiny) {
                        l.picture(Feed.resolve(base, src), k.attr("alt"));
                    }
                    continue;
                }
                if (n.equals("br")) {
                    l.lineBreak();
                    continue;
                }
                if (n.equals("hr")) {
                    l.rule();
                    continue;
                }
                if (n.matches("h[1-6]")) {
                    l.start(Article.HEAD, n.charAt(1) - '0');
                } else if (n.equals("li")) {
                    l.item();
                } else if (n.equals("ul") || n.equals("ol")) {
                    l.list(n.equals("ol"));
                } else if (n.equals("blockquote")) {
                    l.quote(true);
                } else if (n.equals("p") || n.equals("div") || n.equals("section") || n.equals("figure")
                    || n.equals("figcaption") || n.equals("tr") || n.equals("dt") || n.equals("dd")
                    || n.equals("table") || n.equals("details") || n.equals("summary")) {
                    l.flush();
                } else if (n.equals("td") || n.equals("th")) {
                    l.cell();
                } else if (n.equals("a")) {
                    l.linkOpen(k.attr("href"));
                }
            } else {
                if (n.matches("h[1-6]") || n.equals("p") || n.equals("li") || n.equals("div")
                    || n.equals("section") || n.equals("figure") || n.equals("figcaption") || n.equals("tr")
                    || n.equals("dt") || n.equals("dd") || n.equals("table")) {
                    l.flush();
                } else if (n.equals("ul") || n.equals("ol")) {
                    l.flush();
                    l.unlist();
                } else if (n.equals("blockquote")) {
                    l.flush();
                    l.quote(false);
                } else if (n.equals("a")) {
                    l.linkClose();
                }
            }
        }
        l.flush();
    }

    /** The block being written, and the lists and quotations it stands in. */
    private static final class Layer {
        private final Article a;
        private final String base;
        private StringBuilder text = new StringBuilder();
        private ArrayList<Article.Link> links = new ArrayList<Article.Link>();
        private int kind = Article.PARA;
        private int level = 1;
        private int quoted;
        private final ArrayList<int[]> lists = new ArrayList<int[]>();
        private int itemNumber;
        private String href;
        private int linkFrom = -1;
        private boolean spaceOwed;

        Layer(Article a, String base) {
            this.a = a;
            this.base = base;
        }

        void words(String raw) {
            String s = Feed.decode(raw).replace('\u00A0', ' ');
            if (s.trim().length() == 0) {
                if (s.length() > 0 && text.length() > 0) {
                    spaceOwed = true;
                }
                return;
            }
            boolean leading = Character.isWhitespace(s.charAt(0));
            boolean trailing = Character.isWhitespace(s.charAt(s.length() - 1));
            String one = s.trim().replaceAll("\\s+", " ");
            if ((leading || spaceOwed) && text.length() > 0 && text.charAt(text.length() - 1) != '\n'
                && text.charAt(text.length() - 1) != ' ') {
                text.append(' ');
            }
            text.append(one);
            spaceOwed = trailing;
        }

        void lineBreak() {
            if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') {
                text.append('\n');
            }
            spaceOwed = false;
        }

        void cell() {
            if (text.length() > 0) {
                text.append(" \u00B7 ");
            }
            spaceOwed = false;
        }

        void start(int k, int lvl) {
            flush();
            kind = k;
            level = lvl;
        }

        void list(boolean ordered) {
            flush();
            lists.add(new int[] {ordered ? 1 : 0, 0});
        }

        void unlist() {
            if (!lists.isEmpty()) {
                lists.remove(lists.size() - 1);
            }
        }

        void item() {
            flush();
            kind = Article.ITEM;
            level = Math.max(1, lists.size());
            if (!lists.isEmpty()) {
                int[] l = lists.get(lists.size() - 1);
                l[1]++;
                itemNumber = l[0] == 1 ? l[1] : 0;
            } else {
                itemNumber = 0;
            }
        }

        void quote(boolean on) {
            quoted = Math.max(0, quoted + (on ? 1 : -1));
        }

        void linkOpen(String h) {
            href = h == null ? "" : h.trim();
            linkFrom = text.length() + (spaceOwed && text.length() > 0 ? 1 : 0);
        }

        void linkClose() {
            if (href != null && href.length() > 0 && !href.startsWith("#") && !href.startsWith("javascript:")
                && linkFrom >= 0 && linkFrom < text.length()) {
                links.add(new Article.Link(linkFrom, text.length(), Feed.resolve(base, href)));
            }
            href = null;
            linkFrom = -1;
        }

        void code(String c) {
            flush();
            String body = c.replaceAll("^\\n+|\\s+$", "");
            if (body.length() == 0) {
                return;
            }
            Article.Block b = new Article.Block();
            b.kind = Article.CODE;
            b.text = body;
            a.blocks.add(b);
        }

        void picture(String src, String alt) {
            flush();
            Article.Block b = new Article.Block();
            b.kind = Article.PICTURE;
            b.src = src;
            b.text = alt == null ? "" : alt.trim();
            a.blocks.add(b);
        }

        void rule() {
            flush();
            Article.Block b = new Article.Block();
            b.kind = Article.RULE;
            a.blocks.add(b);
        }

        /** The block written so far is laid down, if it holds any words, and the next begins plain. */
        void flush() {
            String raw = text.toString();
            int lead = 0;
            while (lead < raw.length() && Character.isWhitespace(raw.charAt(lead))) {
                lead++;
            }
            String s = raw.trim();
            /* A caption that only repeats the picture's own words is said once. */
            if (s.length() > 0 && !a.blocks.isEmpty()) {
                Article.Block last = a.blocks.get(a.blocks.size() - 1);
                if (last.kind == Article.PICTURE && last.text.equals(s)) {
                    s = "";
                }
            }
            if (s.length() > 0) {
                Article.Block b = new Article.Block();
                b.kind = quoted > 0 && kind == Article.PARA ? Article.QUOTE : kind;
                b.level = level;
                b.number = kind == Article.ITEM ? itemNumber : 0;
                b.text = s;
                for (Article.Link l : links) {
                    int f = Math.max(0, l.from - lead);
                    int e = Math.min(s.length(), l.to - lead);
                    if (e > f) {
                        b.links.add(new Article.Link(f, e, l.href));
                    }
                }
                a.blocks.add(b);
            }
            text = new StringBuilder();
            links = new ArrayList<Article.Link>();
            spaceOwed = false;
            if (kind != Article.ITEM || s.length() > 0) {
                kind = Article.PARA;
                level = 1;
            }
            if (linkFrom >= 0) {
                linkFrom = 0;
            }
        }
    }
}
