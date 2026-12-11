package io.github.shumtugle.magpie;

import java.net.URI;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A site's own list of what it has written.
 *
 * Three shapes of that list are in use, and one reading takes them all: the
 * old one with items under a channel, the one with entries under a feed, and
 * the oldest, with items beside the channel rather than under it. They differ
 * in names and agree in substance: each thing written has a title, a link, a
 * moment, a few words about it, and sometimes a link to where it is talked
 * over.
 *
 * The reading is forgiving on purpose. Lists in the wild are written by hand
 * as often as by machines; they carry entities no list declares, ampersands
 * nobody escaped, and tags left open. A strict reader stops at the first of
 * these and shows nothing; this one takes what can be taken and goes on.
 *
 * Nothing here touches the network or the screen, so all of it is tried on a
 * desktop before every build.
 */
final class Feed {

    /** One thing a site has written. */
    static final class Entry {
        String id = "";
        String title = "";
        String link = "";
        /** Where it is talked over, if the list says. */
        String talk = "";
        String summary = "";
        String author = "";
        /** The moment it was written, or -1 when the list does not say. */
        long when = -1L;
        /** A picture of it, as the list names one. */
        String picture = "";
    }

    /** The shape the list was written in, as the log names it. */
    static final String RSS = "rss";
    static final String ATOM = "atom";
    static final String RDF = "rdf";

    String kind = "";
    String title = "";
    /** The site the list belongs to. */
    String site = "";
    String about = "";
    /** Where the list itself lives, once read from there. */
    String address = "";
    final ArrayList<Entry> entries = new ArrayList<Entry>();

    /** The few words kept of a summary: enough for a card, not a copy of the piece. */
    private static final int SUMMARY_MOST = 480;

    private Feed() {
    }

    // ------------------------------------------------------------------ is it one

    /**
     * Whether a text is a list rather than a page: the first element, past
     * any declaration and remark, is one of the three roots.
     */
    static boolean looksLike(String text) {
        if (text == null) {
            return false;
        }
        int at = 0;
        int end = Math.min(text.length(), 4096);
        while (at < end) {
            int open = text.indexOf('<', at);
            if (open < 0 || open >= end) {
                return false;
            }
            if (text.startsWith("<?", open) || text.startsWith("<!", open)) {
                int close = text.startsWith("<!--", open) ? text.indexOf("-->", open) : text.indexOf('>', open);
                if (close < 0) {
                    return false;
                }
                at = close + 1;
                continue;
            }
            String head = text.substring(open + 1, Math.min(end, open + 12)).toLowerCase(Locale.ROOT);
            return head.startsWith("rss") || head.startsWith("feed") || head.startsWith("rdf:rdf")
                || head.startsWith("atom:feed");
        }
        return false;
    }

    // ------------------------------------------------------------------ reading

    /** The list read from its text; address is where it came from, for links written short. */
    static Feed parse(String text, String address) {
        Feed f = new Feed();
        f.address = address == null ? "" : address;
        if (text == null) {
            return f;
        }
        Scan s = new Scan(text);
        ArrayList<String> open = new ArrayList<String>();
        Entry entry = null;
        int entryDepth = -1;
        /* Where a short link is read from: the list's own address, unless the list names another base. */
        String base = f.address;
        String entryWhenSoft = null;

        while (s.next()) {
            if (s.kind == Scan.END) {
                int at = lastIndex(open, s.name);
                if (at >= 0) {
                    while (open.size() > at) {
                        open.remove(open.size() - 1);
                    }
                }
                if (entry != null && open.size() <= entryDepth) {
                    if (entry.when < 0 && entryWhenSoft != null) {
                        entry.when = when(entryWhenSoft);
                    }
                    finish(entry, base);
                    f.entries.add(entry);
                    entry = null;
                    entryDepth = -1;
                    entryWhenSoft = null;
                }
                continue;
            }
            if (s.kind != Scan.START) {
                continue;
            }
            String name = local(s.name);
            String parent = open.isEmpty() ? "" : local(open.get(open.size() - 1));

            if (open.isEmpty()) {
                f.kind = name.equals("feed") ? ATOM : name.equals("rdf:rdf") ? RDF : RSS;
                String b = s.attr("xml:base");
                if (b.length() > 0) {
                    base = resolve(base, b);
                }
            }

            /* An entry left open runs into the next one: the first ends where the second begins. */
            if (entry != null && open.size() == entryDepth + 1 && (name.equals("item") || name.equals("entry"))) {
                if (entry.when < 0 && entryWhenSoft != null) {
                    entry.when = when(entryWhenSoft);
                }
                finish(entry, base);
                f.entries.add(entry);
                entry = null;
                entryWhenSoft = null;
                while (open.size() > entryDepth) {
                    open.remove(open.size() - 1);
                }
                entryDepth = -1;
            }

            if (entry == null && (name.equals("item") || name.equals("entry"))) {
                entry = new Entry();
                entryDepth = open.size();
                if (!s.closed) {
                    open.add(s.name);
                }
                String about = s.attr("rdf:about");
                if (about.length() > 0) {
                    entry.id = about;
                }
                continue;
            }

            /* A link with an address in it is the newer shape's link, whichever list carries it. */
            if (name.equals("link") && s.attr("href").length() > 0) {
                String rel = s.attr("rel").toLowerCase(Locale.ROOT);
                String href = resolve(base, s.attr("href"));
                if (entry != null && open.size() == entryDepth + 1) {
                    if ((rel.length() == 0 || rel.equals("alternate")) && entry.link.length() == 0) {
                        entry.link = href;
                    } else if (rel.equals("replies") && s.attr("type").toLowerCase(Locale.ROOT).contains("html")) {
                        entry.talk = href;
                    }
                } else if (entry == null && (rel.length() == 0 || rel.equals("alternate")) && f.site.length() == 0) {
                    f.site = href;
                }
                if (!s.closed) {
                    s.skipTo(s.name);
                }
                continue;
            }

            /* A picture named by its own element, at any depth in the entry: the first one stays. */
            if (entry != null && entry.picture.length() == 0) {
                String pic = pictureOf(name, s);
                if (pic.length() > 0) {
                    entry.picture = resolve(base, pic);
                }
            }

            if (s.closed) {
                continue;
            }

            /* A group of the same piece's media is walked into, for the picture among them. */
            if (entry != null && name.equals("media:group")) {
                open.add(s.name);
                continue;
            }

            if (entry != null && open.size() == entryDepth + 1) {
                String raw = s.inner(s.name);
                if (name.equals("title")) {
                    entry.title = text(raw, true);
                } else if (name.equals("link")) {
                    if (entry.link.length() == 0) {
                        entry.link = resolve(base, text(raw, false));
                    }
                } else if (name.equals("guid")) {
                    String g = text(raw, false);
                    entry.id = g;
                    boolean permanent = !"false".equalsIgnoreCase(s.attr("isPermaLink"));
                    if (permanent && entry.link.length() == 0 && g.matches("(?i)https?://\\S+")) {
                        entry.link = g;
                    }
                } else if (name.equals("id")) {
                    entry.id = text(raw, false);
                } else if (name.equals("comments")) {
                    entry.talk = resolve(base, text(raw, false));
                } else if (name.equals("pubdate") || name.equals("published") || name.equals("dc:date")
                    || name.equals("issued")) {
                    long w = when(text(raw, false));
                    if (w >= 0) {
                        entry.when = w;
                    }
                } else if (name.equals("updated") || name.equals("modified")) {
                    entryWhenSoft = text(raw, false);
                } else if (name.equals("description") || name.equals("summary")) {
                    entry.summary = prose(raw);
                    if (entry.picture.length() == 0) {
                        entry.picture = resolve(base, firstPicture(raw));
                    }
                } else if (name.equals("content:encoded") || name.equals("content")) {
                    if (entry.summary.length() == 0) {
                        entry.summary = prose(raw);
                    }
                    if (entry.picture.length() == 0) {
                        entry.picture = resolve(base, firstPicture(raw));
                    }
                } else if (name.equals("author") || name.equals("dc:creator")) {
                    if (entry.author.length() == 0) {
                        entry.author = text(raw, true);
                    }
                }
                continue;
            }

            if (entry == null && (parent.equals("channel") || parent.equals("feed"))) {
                if (name.equals("title") && f.title.length() == 0) {
                    f.title = text(s.inner(s.name), true);
                    continue;
                }
                if (name.equals("link") && f.site.length() == 0) {
                    f.site = resolve(base, text(s.inner(s.name), false));
                    continue;
                }
                if ((name.equals("description") || name.equals("subtitle")) && f.about.length() == 0) {
                    f.about = clip(text(s.inner(s.name), true), SUMMARY_MOST);
                    continue;
                }
            }
            open.add(s.name);
        }
        /* A list cut off before its last entry closed still gives that entry. */
        if (entry != null) {
            if (entry.when < 0 && entryWhenSoft != null) {
                entry.when = when(entryWhenSoft);
            }
            finish(entry, base);
            f.entries.add(entry);
        }
        ArrayList<Entry> kept = new ArrayList<Entry>();
        for (Entry e : f.entries) {
            if (e.title.length() > 0 || e.link.length() > 0) {
                kept.add(e);
            }
        }
        f.entries.clear();
        f.entries.addAll(kept);
        return f;
    }

    // ------------------------------------------------------------------ pictures

    private static final Pattern IMG = Pattern.compile("(?is)<img\\b([^>]*)>");
    /** Pictures that are not pictures of the piece: counters, buttons, smileys, the list's own marks. */
    private static final Pattern NOT_A_PICTURE = Pattern.compile(
        "(?i)(pixel|counter|tracker|spacer|blank\\.|emoji|smil|badge|button|share|icon|logo|avatar|gravatar|feeds\\.|stats\\.|/ad[sv]?/)");

    /** The picture an element of an entry names by its attributes: the list's own way of saying it. */
    private static String pictureOf(String name, Scan s) {
        if (name.equals("media:thumbnail")) {
            return s.attr("url");
        }
        if (name.equals("media:content")) {
            String type = s.attr("type").toLowerCase(Locale.ROOT);
            String medium = s.attr("medium").toLowerCase(Locale.ROOT);
            String url = s.attr("url");
            if (medium.equals("image") || type.startsWith("image/")
                || (medium.length() == 0 && type.length() == 0 && url.matches("(?i).*\\.(jpe?g|png|webp)([?#].*)?$"))) {
                return url;
            }
        }
        if (name.equals("enclosure") && s.attr("type").toLowerCase(Locale.ROOT).startsWith("image/")) {
            return s.attr("url");
        }
        if (name.equals("itunes:image")) {
            return s.attr("href");
        }
        return "";
    }

    /** The first picture in a piece of markup that is a picture of the piece, not a counter or a mark. */
    static String firstPicture(String raw) {
        if (raw == null || raw.length() == 0) {
            return "";
        }
        String html = raw;
        if (html.contains("&lt;img") || html.contains("&lt;IMG")) {
            html = decode(html);
        }
        html = html.replace("<![CDATA[", "").replace("]]>", "");
        Matcher m = IMG.matcher(html);
        while (m.find()) {
            Map<String, String> a = attrs(m.group(1));
            String src = a.get("src");
            if (src == null || src.length() == 0 || src.startsWith("data:")) {
                src = a.get("data-src");
            }
            if (src == null || src.length() == 0 || src.startsWith("data:")) {
                continue;
            }
            src = decode(src.trim());
            if (tiny(a.get("width")) || tiny(a.get("height")) || NOT_A_PICTURE.matcher(src).find()) {
                continue;
            }
            return src;
        }
        return "";
    }

    private static boolean tiny(String size) {
        if (size == null) {
            return false;
        }
        String n = size.replaceAll("[^0-9].*$", "");
        return n.length() > 0 && n.length() < 5 && Integer.parseInt(n) < 64;
    }

    private static final Pattern META_TAG = Pattern.compile("(?is)<meta\\b([^>]*)>");

    /** The picture a page names for itself when it is shared, read from its head. */
    static String pagePicture(String html, String address) {
        if (html == null) {
            return "";
        }
        int end = html.toLowerCase(Locale.ROOT).indexOf("</head");
        String head = end > 0 ? html.substring(0, end) : html;
        Matcher m = META_TAG.matcher(head);
        String second = "";
        while (m.find()) {
            Map<String, String> a = attrs(m.group(1));
            String key = (a.containsKey("property") ? a.get("property") : a.containsKey("name") ? a.get("name") : "")
                .toLowerCase(Locale.ROOT);
            String value = a.get("content");
            if (value == null || value.trim().length() == 0) {
                continue;
            }
            value = resolve(address, decode(value.trim()));
            if (key.equals("og:image") || key.equals("og:image:url") || key.equals("og:image:secure_url")) {
                return value;
            }
            if ((key.equals("twitter:image") || key.equals("twitter:image:src")) && second.length() == 0) {
                second = value;
            }
        }
        return second;
    }

    private static void finish(Entry e, String base) {
        if (e.title.length() == 0 && e.summary.length() > 0) {
            e.title = clip(e.summary, 90);
        }
        e.summary = clip(e.summary, SUMMARY_MOST);
        if (e.id.length() == 0) {
            e.id = e.link;
        }
        if (e.link.length() == 0 && e.id.matches("(?i)https?://\\S+")) {
            e.link = e.id;
        }
    }

    /** The newest first; those that do not say when keep the place the list gave them, after the rest. */
    List<Entry> newest() {
        ArrayList<Entry> sorted = new ArrayList<Entry>(entries);
        Collections.sort(sorted, new Comparator<Entry>() {
            public int compare(Entry a, Entry b) {
                if (a.when < 0 && b.when < 0) {
                    return 0;
                }
                if (a.when < 0) {
                    return 1;
                }
                if (b.when < 0) {
                    return -1;
                }
                return a.when > b.when ? -1 : a.when < b.when ? 1 : 0;
            }
        });
        return sorted;
    }

    /** The list's name as shown: its title, or the site's host when it gives none. */
    String shown() {
        if (title.length() > 0) {
            return title;
        }
        String h = host(site.length() > 0 ? site : address);
        return h.length() > 0 ? h : address;
    }

    // ------------------------------------------------------------------ a page as a list

    /** The shape of a site that keeps no list: its front page, read for the links to its pieces. */
    static final String PAGE = "page";

    private static final Pattern ANCHOR = Pattern.compile("(?is)<a\\b([^>]*)>(.*?)</a\\s*>");
    private static final Pattern PAGE_TITLE = Pattern.compile("(?is)<title\\b[^>]*>(.*?)</title\\s*>");
    /** A path that names one piece: a number of its own, or a title written out in words joined by dashes. */
    private static final Pattern PIECE_PATH = Pattern.compile("(?i)/(?:[^/]*\\d{3,}[^/]*|[^/]*-[^/]*-[^/]*-[^/]*)/?$");
    /** Fewer links than this to pieces of the site's own, and the page is not a front page of pieces. */
    private static final int PAGE_LEAST = 4;
    private static final int PAGE_MOST = 60;

    /**
     * A list made from a page: the links on it that lead to pieces of the same
     * site, each with the words it is shown with, in the page's own order. A
     * page that leads to too few pieces gives an empty list.
     */
    static Feed fromPage(String html, String address) {
        Feed f = new Feed();
        f.kind = PAGE;
        f.address = address == null ? "" : address;
        f.site = f.address;
        if (html == null) {
            return f;
        }
        Matcher t = PAGE_TITLE.matcher(html);
        if (t.find()) {
            f.title = clip(text(t.group(1), true), 80);
        }
        String home = bare(host(f.address));
        String own = path(f.address);
        Map<String, Entry> byLink = new java.util.LinkedHashMap<String, Entry>();
        Matcher m = ANCHOR.matcher(html);
        while (m.find() && byLink.size() < PAGE_MOST * 2) {
            String href = attrs(m.group(1)).get("href");
            if (href == null || href.startsWith("#")) {
                continue;
            }
            String link = resolve(f.address, decode(href.trim()));
            int cut = link.indexOf('#');
            if (cut >= 0) {
                link = link.substring(0, cut);
            }
            if (!link.matches("(?i)https?://.*") || !bare(host(link)).equals(home)) {
                continue;
            }
            String p = path(link);
            if (p.equals(own) || !PIECE_PATH.matcher(p).find()) {
                continue;
            }
            String words = text(m.group(2), true).replaceAll("\\s+", " ").trim();
            String pic = firstPicture(m.group(2));
            if (words.length() < 20 && pic.length() == 0) {
                continue;
            }
            if (words.length() < 20) {
                words = "";
            }
            Entry e = byLink.get(link);
            if (e == null) {
                e = new Entry();
                e.link = link;
                e.id = link;
                byLink.put(link, e);
            }
            // the same piece is often linked twice, by its picture and by its title: the longer words are the title
            words = withoutDate(words);
            if (words.length() > e.title.length()) {
                e.title = clip(words, 200);
            }
            if (e.picture.length() == 0) {
                e.picture = resolve(f.address, firstPicture(m.group(2)));
            }
        }
        // a link that is only a picture names no piece by itself: its picture waits for the link with words
        ArrayList<Entry> titled = new ArrayList<Entry>();
        for (Entry e : byLink.values()) {
            if (e.title.length() > 0) {
                titled.add(e);
            }
        }
        // where most pieces carry a number, the links without one are the site's own pages, not pieces
        ArrayList<Entry> numbered = new ArrayList<Entry>();
        for (Entry e : titled) {
            if (path(e.link).matches(".*/[^/]*\\d{3,}[^/]*/?$")) {
                numbered.add(e);
            }
        }
        java.util.Collection<Entry> pieces = numbered.size() >= PAGE_LEAST ? numbered : titled;
        if (pieces.size() >= PAGE_LEAST) {
            for (Entry e : pieces) {
                if (f.entries.size() >= PAGE_MOST) {
                    break;
                }
                f.entries.add(e);
            }
        }
        return f;
    }

    /** An address that names a list by its own words: a page found there is not the list, whatever it holds. */
    static boolean namesList(String address) {
        return address != null && address.replaceFirst("(?i)^https?://[^/]+", "")
            .matches("(?i).*(rss|feed|atom|\\.xml|\\.rdf|syndication|backend).*");
    }

    /** A date or an age a front page writes after a title, taken off it. */
    private static final Pattern TRAILING_DATE = Pattern.compile(
        "(?i)\\s*[-|\u00B7\u2013\u2014,]?\\s*(?:"
        + "\\d{1,2}\\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?,?\\s+\\d{4}"
        + "|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+\\d{1,2},?\\s+\\d{4}"
        + "|\\d{1,2}[./]\\d{1,2}[./]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}"
        + "|\\d{1,2}\\s+[\u0430-\u044f]+\\s+\\d{4}(?:\\s+\u0433(?:\\.|\u043e\u0434\u0430)?)?"
        + "|\\d+\\s*(?:min|mins|minutes?|hours?|hrs?|days?|h|d)\\s+ago"
        + "|(?:today|yesterday)"
        + ")(?:,?\\s+\\d{1,2}:\\d{2})?\\s*$");

    static String withoutDate(String title) {
        String t = TRAILING_DATE.matcher(title).replaceFirst("").trim();
        return t.length() >= 12 ? t : title;
    }

    private static String bare(String h) {
        return h.startsWith("www.") ? h.substring(4) : h;
    }

    private static String path(String address) {
        String a = address.replaceFirst("(?i)^https?://[^/?#]*", "");
        int q = a.indexOf('?');
        return q >= 0 ? a.substring(0, q) : a;
    }

    // ------------------------------------------------------------------ finding it

    /** A list a page names for itself: where, and what it calls it. */
    static final class Found {
        final String address;
        final String title;

        Found(String address, String title) {
            this.address = address;
            this.title = title;
        }
    }

    private static final Pattern LINK_TAG = Pattern.compile("(?is)<link\\b([^>]*)>");
    private static final Pattern ATTR = Pattern.compile(
        "(?is)([a-z_:][-a-z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");

    /**
     * The lists a page names in its head, in the page's own order, the ones
     * about comments put last: a site's list of what it writes comes before
     * its list of what readers answer.
     */
    static ArrayList<Found> discover(String html, String pageAddress) {
        ArrayList<Found> first = new ArrayList<Found>();
        ArrayList<Found> later = new ArrayList<Found>();
        if (html == null) {
            return first;
        }
        int stop = html.length();
        int body = indexOfIgnoreCase(html, "<body");
        if (body > 0) {
            stop = body;
        }
        Matcher m = LINK_TAG.matcher(html.substring(0, stop));
        ArrayList<String> seen = new ArrayList<String>();
        while (m.find()) {
            Map<String, String> a = attrs(m.group(1));
            String rel = lower(a.get("rel"));
            String type = lower(a.get("type"));
            String href = a.get("href");
            if (href == null || href.trim().length() == 0 || !(" " + rel + " ").contains(" alternate ")) {
                continue;
            }
            if (!(type.contains("rss") || type.contains("atom") || type.contains("rdf"))) {
                continue;
            }
            String where = resolve(pageAddress, decode(href.trim()));
            if (seen.contains(where)) {
                continue;
            }
            seen.add(where);
            String title = a.get("title") == null ? "" : decode(a.get("title")).trim();
            Found f = new Found(where, title);
            String low = (title + " " + where).toLowerCase(Locale.ROOT);
            if (low.contains("comment")) {
                later.add(f);
            } else {
                first.add(f);
            }
        }
        first.addAll(later);
        return first;
    }

    /**
     * Where a list usually lives when a page does not say: the places common
     * site makers put one, tried in this order at the root of the site.
     */
    static ArrayList<String> guesses(String pageAddress) {
        ArrayList<String> out = new ArrayList<String>();
        String root = root(pageAddress);
        if (root.length() == 0) {
            return out;
        }
        String[] tails = {"/feed", "/rss", "/feed.xml", "/atom.xml", "/rss.xml", "/index.xml"};
        for (String t : tails) {
            out.add(root + t);
        }
        return out;
    }

    // ------------------------------------------------------------------ addresses

    private static final Pattern ADDRESS = Pattern.compile("(?i)\\bhttps?://[^\\s<>\"'\u00AB\u00BB]+");

    /** The first web address in a text, without the stops a sentence leaves after it, or nothing. */
    static String address(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = ADDRESS.matcher(text);
        if (!m.find()) {
            return null;
        }
        String a = m.group();
        while (a.length() > 0 && ".,;:!?)]}".indexOf(a.charAt(a.length() - 1)) >= 0) {
            if (a.endsWith(")") && a.indexOf('(') >= 0) {
                break;
            }
            a = a.substring(0, a.length() - 1);
        }
        return a;
    }

    /**
     * A site shared from a browser: an address, and at most a title beside
     * it. A long text that only mentions an address is an announcement, and
     * goes where announcements go.
     */
    static String shared(String text) {
        String address = address(text);
        if (address == null) {
            return null;
        }
        String rest = text.replace(address, " ").trim();
        int words = rest.length() == 0 ? 0 : rest.split("\\s+").length;
        return words <= 16 ? address : null;
    }

    /** A short link read against the address it was found at; the link itself if that cannot be done. */
    static String resolve(String base, String link) {
        if (link == null) {
            return "";
        }
        String l = link.trim();
        if (l.length() == 0) {
            return "";
        }
        try {
            if (base == null || base.length() == 0) {
                return l;
            }
            if (l.startsWith("//")) {
                String scheme = base.substring(0, Math.max(0, base.indexOf(':')));
                return (scheme.length() > 0 ? scheme : "https") + ":" + l;
            }
            return new URI(base.replace(" ", "%20")).resolve(l.replace(" ", "%20")).toString();
        } catch (Exception unread) {
            return l;
        }
    }

    /** The host of an address, without its www. */
    static String host(String address) {
        if (address == null) {
            return "";
        }
        Matcher m = Pattern.compile("(?i)^[a-z][a-z0-9+.-]*://([^/?#:]+)").matcher(address.trim());
        if (!m.find()) {
            return "";
        }
        String h = m.group(1).toLowerCase(Locale.ROOT);
        return h.startsWith("www.") ? h.substring(4) : h;
    }

    private static String root(String address) {
        if (address == null) {
            return "";
        }
        Matcher m = Pattern.compile("(?i)^(https?://[^/?#]+)").matcher(address.trim());
        return m.find() ? m.group(1) : "";
    }

    /**
     * One spelling for one piece, however it was linked: the scheme and the
     * host in small letters, no www, no fragment, no marks a link picks up on
     * its way through newsletters and counters, no closing slash. Two cards
     * whose links come to the same spelling are the same piece.
     */
    static String canonical(String address) {
        if (address == null) {
            return "";
        }
        String a = address.trim();
        int hash = a.indexOf('#');
        if (hash >= 0) {
            a = a.substring(0, hash);
        }
        Matcher m = Pattern.compile("(?i)^(https?)://([^/?#]+)(.*)$").matcher(a);
        if (!m.find()) {
            return a;
        }
        String hostPart = m.group(2).toLowerCase(Locale.ROOT);
        if (hostPart.startsWith("www.")) {
            hostPart = hostPart.substring(4);
        }
        if (hostPart.endsWith(":443") || hostPart.endsWith(":80")) {
            hostPart = hostPart.substring(0, hostPart.lastIndexOf(':'));
        }
        String rest = m.group(3);
        String path = rest;
        String query = "";
        int q = rest.indexOf('?');
        if (q >= 0) {
            path = rest.substring(0, q);
            query = rest.substring(q + 1);
        }
        StringBuilder keptQuery = new StringBuilder();
        for (String part : query.split("&")) {
            if (part.length() == 0) {
                continue;
            }
            String key = part.split("=", 2)[0].toLowerCase(Locale.ROOT);
            if (key.startsWith("utm_") || key.equals("ref") || key.equals("fbclid")
                || key.equals("gclid") || key.equals("mc_cid") || key.equals("mc_eid")) {
                continue;
            }
            keptQuery.append(keptQuery.length() > 0 ? "&" : "").append(part);
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.equals("/")) {
            path = "";
        }
        return "https://" + hostPart + path + (keptQuery.length() > 0 ? "?" + keptQuery : "");
    }

    // ------------------------------------------------------------------ bytes to text

    private static final Pattern DECLARED = Pattern.compile("(?i)^<\\?xml[^>]*encoding\\s*=\\s*[\"']([-a-z0-9_]+)[\"']");
    private static final Pattern META = Pattern.compile("(?i)<meta[^>]+charset\\s*=\\s*[\"']?([-a-z0-9_]+)");

    /**
     * Bytes to text in the encoding they were written in: the mark at the
     * very start, then what the text declares of itself, then what the
     * answer's header said, then the encoding nearly everything uses.
     */
    static String text(byte[] bytes, String headerType) {
        if (bytes == null) {
            return "";
        }
        try {
            if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
                return new String(bytes, 3, bytes.length - 3, "UTF-8");
            }
            if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
                return new String(bytes, "UTF-16BE");
            }
            if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
                return new String(bytes, "UTF-16LE");
            }
            String head = new String(bytes, 0, Math.min(bytes.length, 1024), "ISO-8859-1");
            Matcher d = DECLARED.matcher(head.trim());
            String name = d.find() ? d.group(1) : null;
            if (name == null) {
                Matcher meta = META.matcher(head);
                if (meta.find()) {
                    name = meta.group(1);
                }
            }
            if (name == null && headerType != null) {
                Matcher h = Pattern.compile("(?i)charset\\s*=\\s*\"?([-a-z0-9_]+)").matcher(headerType);
                if (h.find()) {
                    name = h.group(1);
                }
            }
            if (name == null || !java.nio.charset.Charset.isSupported(name)) {
                name = "UTF-8";
            }
            return new String(bytes, name);
        } catch (Exception unread) {
            return new String(bytes, java.nio.charset.Charset.forName("UTF-8"));
        }
    }

    // ------------------------------------------------------------------ moments

    private static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun",
        "jul", "aug", "sep", "oct", "nov", "dec"};
    private static final Pattern MAIL_DATE = Pattern.compile(
        "(?i)(?:[a-z]{3,9},?\\s*)?(\\d{1,2})\\s+([a-z]{3,9})\\.?\\s+(\\d{2,4})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?\\s*([+-]\\d{2}:?\\d{2}|[a-z]{1,5})?");
    private static final Pattern ISO_DATE = Pattern.compile(
        "(\\d{4})-(\\d{2})-(\\d{2})(?:[Tt ](\\d{2}):(\\d{2})(?::(\\d{2})(?:[.,]\\d+)?)?)?\\s*([Zz]|[+-]\\d{2}(?::?\\d{2})?)?");

    /**
     * A moment in either of the two ways lists write one: the old one of
     * letters, day, month, year, hour and zone, and the newer one of numbers
     * from the year down. Milliseconds since the epoch, or -1.
     */
    static long when(String said) {
        if (said == null) {
            return -1L;
        }
        String t = said.trim();
        if (t.length() == 0) {
            return -1L;
        }
        Matcher iso = ISO_DATE.matcher(t);
        if (iso.lookingAt()) {
            int h = iso.group(4) == null ? 0 : Integer.parseInt(iso.group(4));
            int mi = iso.group(5) == null ? 0 : Integer.parseInt(iso.group(5));
            int se = iso.group(6) == null ? 0 : Integer.parseInt(iso.group(6));
            return moment(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)),
                Integer.parseInt(iso.group(3)), h, mi, se, offset(iso.group(7)));
        }
        Matcher mail = MAIL_DATE.matcher(t);
        if (mail.find()) {
            String mon = mail.group(2).toLowerCase(Locale.ROOT);
            int month = -1;
            for (int i = 0; i < MONTHS.length; i++) {
                if (mon.startsWith(MONTHS[i])) {
                    month = i + 1;
                }
            }
            if (month < 0) {
                return -1L;
            }
            int year = Integer.parseInt(mail.group(3));
            if (year < 100) {
                year += year < 70 ? 2000 : 1900;
            }
            int h = mail.group(4) == null ? 0 : Integer.parseInt(mail.group(4));
            int mi = mail.group(5) == null ? 0 : Integer.parseInt(mail.group(5));
            int se = mail.group(6) == null ? 0 : Integer.parseInt(mail.group(6));
            return moment(year, month, Integer.parseInt(mail.group(1)), h, mi, se, offset(mail.group(7)));
        }
        return -1L;
    }

    /** Minutes east of the meridian a zone stands for; letters that name no zone count as none. */
    private static int offset(String zone) {
        if (zone == null) {
            return 0;
        }
        String z = zone.trim().toUpperCase(Locale.ROOT);
        if (z.length() == 0 || z.equals("Z") || z.equals("GMT") || z.equals("UT") || z.equals("UTC")) {
            return 0;
        }
        if (z.charAt(0) == '+' || z.charAt(0) == '-') {
            String digits = z.substring(1).replace(":", "");
            int hours = Integer.parseInt(digits.substring(0, 2));
            int minutes = digits.length() >= 4 ? Integer.parseInt(digits.substring(2, 4)) : 0;
            int total = hours * 60 + minutes;
            return z.charAt(0) == '-' ? -total : total;
        }
        if (z.equals("EST")) {
            return -300;
        }
        if (z.equals("EDT") || z.equals("CST")) {
            return z.equals("EDT") ? -240 : -360;
        }
        if (z.equals("CDT") || z.equals("MST")) {
            return z.equals("CDT") ? -300 : -420;
        }
        if (z.equals("MDT") || z.equals("PST")) {
            return z.equals("MDT") ? -360 : -480;
        }
        if (z.equals("PDT")) {
            return -420;
        }
        return 0;
    }

    private static long moment(int year, int month, int day, int hour, int minute, int second, int east) {
        if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 24 || minute > 59 || second > 60) {
            return -1L;
        }
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(year, month - 1, day, hour, minute, Math.min(second, 59));
        return c.getTimeInMillis() - east * 60000L;
    }

    // ------------------------------------------------------------------ words out of markup

    private static final Map<String, String> NAMED = new HashMap<String, String>();

    static {
        String[] pairs = {"amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'",
            "nbsp", "\u00A0", "mdash", "\u2014", "ndash", "\u2013", "hellip", "\u2026",
            "laquo", "\u00AB", "raquo", "\u00BB", "lsquo", "\u2018", "rsquo", "\u2019",
            "ldquo", "\u201C", "rdquo", "\u201D", "bdquo", "\u201E", "copy", "\u00A9",
            "reg", "\u00AE", "trade", "\u2122", "middot", "\u00B7", "bull", "\u2022",
            "times", "\u00D7", "minus", "\u2212", "deg", "\u00B0", "euro", "\u20AC",
            "pound", "\u00A3", "shy", "", "zwj", "\u200D", "zwnj", "\u200C", "thinsp", "\u2009",
            "ensp", "\u2002", "emsp", "\u2003", "rarr", "\u2192", "larr", "\u2190",
            "eacute", "\u00E9", "egrave", "\u00E8", "aacute", "\u00E1", "ouml", "\u00F6",
            "auml", "\u00E4", "uuml", "\u00FC", "szlig", "\u00DF", "ccedil", "\u00E7"};
        for (int i = 0; i < pairs.length; i += 2) {
            NAMED.put(pairs[i], pairs[i + 1]);
        }
    }

    private static final Pattern ENTITY = Pattern.compile("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,10});");

    /** Entities spelled out; an unknown one is left as it stands rather than lost. */
    static String decode(String s) {
        if (s == null || s.indexOf('&') < 0) {
            return s == null ? "" : s;
        }
        Matcher m = ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String e = m.group(1);
            String put = null;
            try {
                if (e.startsWith("#x") || e.startsWith("#X")) {
                    put = new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
                } else if (e.startsWith("#")) {
                    put = new String(Character.toChars(Integer.parseInt(e.substring(1))));
                } else {
                    put = NAMED.get(e);
                    if (put == null) {
                        put = NAMED.get(e.toLowerCase(Locale.ROOT));
                    }
                }
            } catch (Exception odd) {
                put = null;
            }
            m.appendReplacement(out, Matcher.quoteReplacement(put == null ? m.group() : put));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static final Pattern BREAKS = Pattern.compile("(?i)<\\s*(br|/p|/div|/li|/h[1-6]|/tr|/td|/th|/blockquote)\\b[^>]*>");
    private static final Pattern DROPPED = Pattern.compile("(?is)<(script|style)\\b.*?</\\1\\s*>");
    private static final Pattern TAGS = Pattern.compile("(?s)<[^>]*>");

    /**
     * What an element says, as plain words. Its raw inside may be wrapped in
     * a block of unparsed characters, escaped once as the list requires and
     * once more by habit, and full of markup meant for a page; all of that is
     * taken off. With markup false only the wrapping and the entities go,
     * for addresses and moments.
     */
    static String text(String raw, boolean markup) {
        if (raw == null) {
            return "";
        }
        StringBuilder plain = new StringBuilder();
        int at = 0;
        while (at < raw.length()) {
            int cd = raw.indexOf("<![CDATA[", at);
            if (cd < 0) {
                plain.append(decode(raw.substring(at)));
                break;
            }
            plain.append(decode(raw.substring(at, cd)));
            int end = raw.indexOf("]]>", cd + 9);
            if (end < 0) {
                plain.append(raw.substring(cd + 9));
                break;
            }
            plain.append(raw, cd + 9, end);
            at = end + 3;
        }
        String s = plain.toString();
        if (markup) {
            s = DROPPED.matcher(s).replaceAll(" ");
            s = BREAKS.matcher(s).replaceAll("\n");
            /* Inline markup goes without a trace, so a word and its full stop stay together. */
            s = TAGS.matcher(s).replaceAll("");
            s = decode(s);
            s = s.replace('\u00A0', ' ');
            s = s.replaceAll("[ \\t\\x0B\\f\\r]+", " ").replaceAll(" ?\\n ?", "\n").replaceAll("\\n{2,}", "\n");
            s = s.replace('\n', ' ').replaceAll(" {2,}", " ");
        }
        return s.trim();
    }

    private static final Pattern LAST_LINK = Pattern.compile("(?is)<a\\b[^>]*>[^<]{0,40}</a>\\s*(?:</p>\\s*)?$");

    /**
     * A summary as words. A list often ends its summary with a link that
     * only says the rest is on the page; that link is taken off first, so
     * the summary ends with the writer's words and not the list's button.
     */
    static String prose(String raw) {
        String html = text(raw, false);
        if (html.indexOf('<') < 0) {
            /* Escaped once more than the list requires: the markup is inside the words. */
            return text(raw, true);
        }
        String cut = LAST_LINK.matcher(html.trim()).replaceFirst("");
        return text(cut.length() > 0 ? cut : html, true);
    }

    static String clip(String s, int most) {
        if (s == null || s.length() <= most) {
            return s == null ? "" : s;
        }
        int cut = s.lastIndexOf(' ', most);
        if (cut < most * 2 / 3) {
            cut = most;
        }
        return s.substring(0, cut).trim() + "\u2026";
    }

    // ------------------------------------------------------------------ the scan

    /** Namespaces that are the newer shape's own are read as if unprefixed. */
    private static String local(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.startsWith("atom:") || n.startsWith("rss:") ? n.substring(n.indexOf(':') + 1) : n;
    }

    private static int lastIndex(List<String> open, String name) {
        for (int i = open.size() - 1; i >= 0; i--) {
            if (open.get(i).equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    private static Map<String, String> attrs(String inside) {
        Map<String, String> out = new HashMap<String, String>();
        Matcher m = ATTR.matcher(inside);
        while (m.find()) {
            String v = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            out.put(m.group(1).toLowerCase(Locale.ROOT), v);
        }
        return out;
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    private static int indexOfIgnoreCase(String s, String what) {
        return s.toLowerCase(Locale.ROOT).indexOf(what.toLowerCase(Locale.ROOT));
    }

    /**
     * A walk through markup that never refuses it: start tags with their
     * attributes, end tags, and nothing else; remarks, declarations and loose
     * text are stepped over. An element's inside can be taken raw, up to its
     * own end tag, which is how every field of an entry is read.
     */
    private static final class Scan {
        static final int START = 1;
        static final int END = 2;

        private final String t;
        private int at;
        int kind;
        String name = "";
        boolean closed;
        private Map<String, String> attrs = new HashMap<String, String>();

        Scan(String text) {
            t = text;
        }

        boolean next() {
            while (true) {
                int open = t.indexOf('<', at);
                if (open < 0 || open + 1 >= t.length()) {
                    at = t.length();
                    return false;
                }
                if (t.startsWith("<!--", open)) {
                    int c = t.indexOf("-->", open + 4);
                    at = c < 0 ? t.length() : c + 3;
                    continue;
                }
                if (t.startsWith("<![CDATA[", open)) {
                    int c = t.indexOf("]]>", open + 9);
                    at = c < 0 ? t.length() : c + 3;
                    continue;
                }
                char after = t.charAt(open + 1);
                if (Character.isWhitespace(after) || Character.isDigit(after) || after == '=') {
                    /* A bracket in plain words, never escaped: a comparison, not a tag. */
                    at = open + 1;
                    continue;
                }
                if (after == '?' || after == '!') {
                    int c = t.indexOf('>', open);
                    at = c < 0 ? t.length() : c + 1;
                    continue;
                }
                int close = tagEnd(open);
                if (close < 0) {
                    at = t.length();
                    return false;
                }
                boolean unclosed = t.charAt(close) == '<';
                at = unclosed ? close : close + 1;
                String inside = t.substring(open + 1, close).trim();
                if (inside.length() == 0) {
                    continue;
                }
                if (inside.charAt(0) == '/') {
                    kind = END;
                    name = inside.substring(1).trim().split("\\s+")[0];
                    closed = true;
                    attrs = new HashMap<String, String>();
                    return true;
                }
                if (!Character.isLetter(inside.charAt(0)) && inside.charAt(0) != '_') {
                    continue;
                }
                kind = START;
                closed = inside.endsWith("/");
                if (closed) {
                    inside = inside.substring(0, inside.length() - 1).trim();
                }
                int space = 0;
                while (space < inside.length() && !Character.isWhitespace(inside.charAt(space))) {
                    space++;
                }
                name = inside.substring(0, space);
                attrs = attrs(inside.substring(space));
                return true;
            }
        }

        /** The end of a tag, past any quoted value that holds a closing bracket. */
        private int tagEnd(int open) {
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
                } else if (c == '<' && i > open + 1) {
                    /* A bracket nobody closed: the tag ends where the next begins. */
                    return i;
                }
            }
            return -1;
        }

        String attr(String key) {
            String v = attrs.get(key.toLowerCase(Locale.ROOT));
            return v == null ? "" : decode(v);
        }

        /**
         * The raw inside of the element just started, up to its own end tag,
         * past any block of unparsed characters; the walk goes on after it.
         * An element never closed gives what stands before the next sibling
         * would, which is the best a broken list allows.
         */
        String inner(String element) {
            int from = at;
            int i = from;
            String endTag = "</" + element;
            while (i < t.length()) {
                int cd = t.indexOf("<![CDATA[", i);
                int end = indexOfTag(endTag, i);
                if (end < 0) {
                    break;
                }
                if (cd >= 0 && cd < end) {
                    int cdEnd = t.indexOf("]]>", cd + 9);
                    if (cdEnd < 0) {
                        break;
                    }
                    i = cdEnd + 3;
                    continue;
                }
                String raw = t.substring(from, end);
                int gt = t.indexOf('>', end);
                at = gt < 0 ? t.length() : gt + 1;
                return raw;
            }
            /* No end tag: take what stands before the next tag of any kind. */
            int next = t.indexOf('<', from);
            if (next < 0) {
                next = t.length();
            }
            at = next;
            return t.substring(from, next);
        }

        /** Walks past the end tag of the element just started, whatever lies inside it. */
        void skipTo(String element) {
            inner(element);
        }

        private int indexOfTag(String endTag, int from) {
            int i = from;
            while (true) {
                int k = t.indexOf(endTag, i);
                if (k < 0) {
                    String low = endTag.toLowerCase(Locale.ROOT);
                    if (!low.equals(endTag)) {
                        return t.toLowerCase(Locale.ROOT).indexOf(low, from);
                    }
                    return -1;
                }
                int after = k + endTag.length();
                if (after >= t.length() || t.charAt(after) == '>' || Character.isWhitespace(t.charAt(after))) {
                    return k;
                }
                i = after;
            }
        }
    }
}
