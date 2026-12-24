package io.github.shumtugle.magpie;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The going out: every source read at once, each on its own thread, and the
 * stream laid together as they come back. One source that does not answer
 * holds nobody up; it says so in the journal and in the line under the
 * stream, and the rest stand.
 *
 * A search goes out the same way, to the sources that can search, while
 * what is already gathered is searched on the phone at once.
 */
final class Gather {

    interface Heard {
        /** Results so far; done is true once every source has answered or given up. */
        void heard(List<Item> items, List<String> silent, boolean done);
    }

    private static Handler main;
    private static volatile boolean busy;
    /** How many lists are read at once. */
    private static final int READERS = 6;

    private Gather() {
    }

    static boolean busy() {
        return busy;
    }

    private static void post(Runnable r) {
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        main.post(r);
    }

    /** The sources that are on, each with the addresses it is read from. */
    static ArrayList<String[]> plan(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (Keep.on(c, Item.SITE)) {
            for (String a : addresses(Keep.lists(c, Item.SITE), Ways.list("site.lists"))) {
                out.add(new String[] {Item.SITE, a});
            }
        }
        if (Keep.on(c, Item.BOARD)) {
            out.add(new String[] {Item.BOARD, Ways.get("board.front")});
        }
        if (Keep.on(c, Item.SMALL)) {
            out.add(new String[] {Item.SMALL, Ways.get("small.front")});
        }
        if (Keep.on(c, Item.BLOG)) {
            for (String a : addresses(Keep.lists(c, Item.BLOG), new String[0])) {
                out.add(new String[] {Item.BLOG, a});
            }
        }
        return out;
    }

    /**
     * Lists kept among the site's own that are not on the site, moved to the
     * blogs, once: everything under the site's name was read as the site's,
     * whatever it was.
     */
    static void sortLists(Context c) {
        String kept = Keep.lists(c, Item.SITE);
        if (kept == null || kept.trim().length() == 0) {
            return;
        }
        String home = Ways.get("site.host");
        ArrayList<String> site = new ArrayList<String>();
        ArrayList<String> blogs = addresses(Keep.lists(c, Item.BLOG), new String[0]);
        boolean moved = false;
        for (String a : addresses(kept, new String[0])) {
            String h = Feed.host(a);
            if (h.equals(home) || h.endsWith("." + home)) {
                site.add(a);
            } else {
                moved = true;
                if (!blogs.contains(a)) {
                    blogs.add(a);
                }
                Trace.note("gather: " + h + " moved from the site's lists to the blogs");
            }
        }
        if (moved) {
            StringBuilder b = new StringBuilder();
            for (String a : site) {
                b.append(a).append('\n');
            }
            Keep.saveLists(c, Item.SITE, b.toString());
            StringBuilder g = new StringBuilder();
            for (String a : blogs) {
                g.append(a).append('\n');
            }
            Keep.saveLists(c, Item.BLOG, g.toString());
            Keep.setOn(c, Item.BLOG, true);
        }
    }

    static ArrayList<String> addresses(String kept, String[] given) {
        ArrayList<String> out = new ArrayList<String>();
        if (kept != null && kept.trim().length() > 0) {
            for (String line : kept.split("\\s+")) {
                if (line.startsWith("http")) {
                    out.add(line.trim());
                }
            }
            return out;
        }
        Collections.addAll(out, given);
        return out;
    }

    /** One address of one source, read into things found. */
    static ArrayList<Item> readOne(String source, String address) throws Exception {
        Net.Got got = Net.get(address);
        String text = got.text();
        if (source.equals(Item.BOARD)) {
            /* A page instead of the data (a wall, an error in the shape of a page) is silence, not an empty board. */
            if (new org.json.JSONObject(text).optJSONArray("hits") == null) {
                throw new Exception("not the board's data");
            }
            return Sources.fromBoard(text);
        }
        if (source.equals(Item.SMALL)) {
            new org.json.JSONArray(text);
            return Sources.fromSmallBoard(text);
        }
        if (!Feed.looksLike(text)) {
            /*
             * Only a page kept as a page is read for its links. A list's own address that answers
             * with a page (a wall, a block, a moved list) is silent, not a front page: read as one,
             * it filled the stream with its site's headlines, every one new, dates and all.
             */
            if (Feed.namesList(address)) {
                throw new Exception("not a list");
            }
            Feed page = Feed.fromPage(text, got.address);
            if (page.entries.isEmpty()) {
                throw new Exception("not a list");
            }
            return datedOnce(Sources.fromList(page, source));
        }
        ArrayList<Item> items = Sources.fromList(Feed.parse(text, got.address), source);
        /*
         * A list that stamps every piece with one moment (the moment it was made, not the moments
         * they were written) says nothing of when: its pieces are dated as first seen, so they do
         * not all stand on top as just now at every reading.
         */
        if (items.size() >= 3) {
            long low = Long.MAX_VALUE;
            long high = Long.MIN_VALUE;
            for (Item i : items) {
                low = Math.min(low, i.when);
                high = Math.max(high, i.when);
            }
            if (low > 0 && high - low < 90_000L) {
                Trace.note("gather: " + Feed.host(address) + " stamps every piece alike, dated as first seen");
                return datedOnce(items);
            }
        }
        return items;
    }

    /** When each piece of the last stream was first seen, for pieces whose page does not say when they were written. */
    private static final Map<String, Long> firstSeen = new ConcurrentHashMap<String, Long>();

    /**
     * Pieces read off a page carry no moment of their own: one seen before
     * keeps the moment it was first seen; a new one takes this moment, the
     * page's order kept a second apart, so they neither sink nor leap at
     * every reading.
     */
    static ArrayList<Item> datedOnce(ArrayList<Item> items) {
        long now = System.currentTimeMillis();
        for (int k = 0; k < items.size(); k++) {
            Item i = items.get(k);
            Long seen = firstSeen.get(i.link);
            if (seen != null) {
                i.when = seen.longValue();
            } else {
                i.when = now - k * 1000L;
                firstSeen.put(i.link, i.when);
            }
        }
        return items;
    }

    /** Every source read again; the stream is laid anew and kept. */
    static void stream(final Context context, final Heard heard) {
        stream(context, plan(context.getApplicationContext()), "", heard);
    }

    /**
     * A stream read from a plan of lists and kept under a name: the empty name
     * is one's own stream; a set looked through without taking it keeps its own.
     */
    static void stream(final Context context, final ArrayList<String[]> plan, final String kept, final Heard heard) {
        if (busy) {
            return;
        }
        busy = true;
        final Context c = context.getApplicationContext();
        final List<List<Item>> lists = new ArrayList<List<Item>>();
        final List<String> silent = new ArrayList<String>();
        /* The addresses not heard from: not yet, or not at all. Their pieces of the last stream stand meanwhile. */
        final java.util.HashSet<String> unheard = new java.util.HashSet<String>();
        for (String[] one : plan) {
            unheard.add(one[1]);
        }
        final ArrayList<Item> last = new ArrayList<Item>();
        final boolean[] ready = {false};
        final int[] left = {plan.size()};
        Trace.note("gather: " + plan.size() + " lists");
        if (plan.isEmpty()) {
            busy = false;
            heard.heard(new ArrayList<Item>(), silent, true);
            return;
        }
        // a few readers take the lists in turn, so a long list of blogs does not open a thread for each
        final ConcurrentLinkedQueue<String[]> queue = new ConcurrentLinkedQueue<String[]>(plan);
        int readers = Math.min(READERS, plan.size());
        for (int r = 0; r < readers; r++) {
            new Thread(new Runnable() {
                public void run() {
                    /* The last stream is read here, not on the window's thread, by whichever reader comes first. */
                    synchronized (last) {
                        if (!ready[0]) {
                            ready[0] = true;
                            last.addAll(Store.stream(c, kept));
                            if (firstSeen.isEmpty()) {
                                for (Item i : kept.length() == 0 ? last : Store.stream(c)) {
                                    if (i.link != null && i.when > 0) {
                                        firstSeen.put(i.link, i.when);
                                    }
                                }
                            }
                        }
                    }
                    for (String[] next = queue.poll(); next != null; next = queue.poll()) {
                        final String[] one = next;
                        ArrayList<Item> got = null;
                        try {
                            got = readOne(one[0], one[1]);
                            for (Item i : got) {
                                i.list = one[1];
                            }
                            Trace.note("gather: " + one[0] + " " + Feed.host(one[1]) + ", " + got.size());
                        } catch (Throwable t) {
                            got = null;
                            Trace.note("gather: " + one[0] + " " + Feed.host(one[1]) + " silent, " + Net.why(t));
                        }
                        /*
                         * One answer at a time, from the laying together to the telling, so that a part of the
                         * stream is never told after the whole of it.
                         */
                        synchronized (lists) {
                            if (got != null) {
                                lists.add(got);
                                unheard.remove(one[1]);
                            } else {
                                silent.add(one[0] + "\t" + one[1]);
                            }
                            left[0]--;
                            final boolean done = left[0] == 0;
                            ArrayList<Item> laid = new ArrayList<Item>();
                            try {
                                /*
                                 * A set draws its lists anew each day: the pieces of yesterday's draw give way only
                                 * once at least half of today's have answered.
                                 */
                                boolean settled = kept.length() == 0 || done && lists.size() * 2 >= plan.size();
                                laid = laid(lists, last, settled ? unheard : null);
                                if (done && !laid.isEmpty()) {
                                    Store.saveStream(c, laid, kept);
                                    if (kept.length() == 0) {
                                        Keep.saveReadAt(c, System.currentTimeMillis());
                                    }
                                } else if (done) {
                                    /* Nothing came at all: the stream kept before stays, and so does its moment. */
                                    Trace.note("gather: nothing came, the kept stream stays");
                                }
                            } finally {
                                if (done) {
                                    busy = false;
                                }
                            }
                            final ArrayList<Item> merged = laid;
                            final ArrayList<String> quiet = new ArrayList<String>(silent);
                            post(new Runnable() {
                                public void run() {
                                    heard.heard(merged, quiet, done);
                                }
                            });
                        }
                    }
                }
            }, "gather").start();
        }
    }

    /**
     * The stream as it stands: what came, and from the last stream the pieces
     * of the lists not heard from. A list that did not answer has not taken
     * its pieces back; one piece may have come from several lists, and stays
     * while any of them is unheard. With unheard null the whole last stream
     * stays under what came. Empty when nothing came: then the last stream is
     * the stream, untouched.
     */
    static ArrayList<Item> laid(List<List<Item>> came, List<Item> last, java.util.Set<String> unheard) {
        boolean any = false;
        for (List<Item> l : came) {
            any |= !l.isEmpty();
        }
        if (!any) {
            return new ArrayList<Item>();
        }
        ArrayList<Item> stay = new ArrayList<Item>();
        for (Item i : last) {
            boolean open = unheard == null;
            for (String l : (i.list + " " + i.also).trim().split(" ")) {
                open |= unheard != null && l.length() > 0 && unheard.contains(l);
            }
            if (open) {
                stay.add(i);
            }
        }
        ArrayList<List<Item>> all = new ArrayList<List<Item>>(came);
        all.add(stay);
        return Sources.merge(all);
    }

    /**
     * A search: what is gathered, searched on the phone at once, and the
     * sources that search answered as they come, each answer added to the
     * last under the ones already shown.
     */
    static void search(final Context context, final String asked, final List<Item> have, final Heard heard) {
        final Context c = context.getApplicationContext();
        final ArrayList<Item> near = Sources.local(have, asked);
        final List<List<Item>> lists = Collections.synchronizedList(new ArrayList<List<Item>>());
        final List<String> silent = Collections.synchronizedList(new ArrayList<String>());
        lists.add(near);
        heard.heard(new ArrayList<Item>(near), silent, false);
        final ArrayList<String[]> asks = new ArrayList<String[]>();
        if (Keep.on(c, Item.BOARD)) {
            asks.add(new String[] {Item.BOARD, Ways.asking("board.search", asked)});
        }
        if (Keep.on(c, Item.SITE)) {
            asks.add(new String[] {Item.SITE, Ways.asking("site.search", asked)});
        }
        Trace.note("search: " + asked.length() + " letters, " + near.size() + " on the phone");
        if (asks.isEmpty()) {
            heard.heard(new ArrayList<Item>(near), silent, true);
            return;
        }
        final int[] left = {asks.size()};
        for (final String[] one : asks) {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        Net.Got got = Net.get(one[1]);
                        ArrayList<Item> found = one[0].equals(Item.BOARD) ? Sources.fromBoard(got.text())
                            : Sources.fromSearchPage(got.text(), got.address, Ways.get("site.article"), Item.SITE);
                        lists.add(found);
                        Trace.note("search: " + one[0] + ", " + found.size());
                    } catch (Throwable t) {
                        silent.add(one[0]);
                        Trace.note("search: " + one[0] + " silent, " + Net.why(t));
                    }
                    final boolean done;
                    synchronized (left) {
                        left[0]--;
                        done = left[0] == 0;
                    }
                    final ArrayList<Item> all = new ArrayList<Item>();
                    synchronized (lists) {
                        java.util.HashSet<String> seen = new java.util.HashSet<String>();
                        for (List<Item> l : lists) {
                            for (Item i : l) {
                                if (seen.add(i.key())) {
                                    all.add(i);
                                }
                            }
                        }
                    }
                    post(new Runnable() {
                        public void run() {
                            heard.heard(all, new ArrayList<String>(silent), done);
                        }
                    });
                }
            }, "search").start();
        }
    }

    // ------------------------------------------------------------------ a site's list

    /** What was found behind an address: a list and where it lives, or why there is none. */
    static final class Door {
        Feed feed;
        String address = "";
        String why = "";
    }

    /**
     * The list behind an address: the address may be the list itself; more
     * often it is a page that names its list in its head; failing that, the
     * list may still stand where sites usually put one.
     */
    static Door door(String address) {
        Door d = new Door();
        Net.Got page;
        try {
            page = Net.get(address);
        } catch (Throwable t) {
            d.why = Net.why(t);
            Trace.note("door: " + Feed.host(address) + " did not open, " + d.why);
            return d;
        }
        String text = page.text();
        if (Feed.looksLike(text)) {
            d.feed = Feed.parse(text, page.address);
            d.address = page.address;
            return d;
        }
        ArrayList<Feed.Found> named = Feed.discover(text, page.address);
        ArrayList<String> tries = new ArrayList<String>();
        for (int i = 0; i < named.size() && i < 3; i++) {
            tries.add(named.get(i).address);
        }
        if (named.isEmpty()) {
            tries.addAll(Feed.guesses(page.address));
        }
        Trace.note("door: " + Feed.host(page.address) + " names " + named.size() + " lists");
        Feed itself = Feed.fromPage(text, page.address);
        for (String t : tries) {
            try {
                Net.Got got = Net.get(t);
                String body = got.text();
                if (Feed.looksLike(body)) {
                    Feed f = Feed.parse(body, got.address);
                    if (!f.entries.isEmpty()) {
                        d.feed = f;
                        d.address = got.address;
                        Trace.note("door: " + t + ", " + f.entries.size() + " entries");
                        return d;
                    }
                }
            } catch (Throwable unread) {
                Trace.note("door: " + t + " " + Net.why(unread));
            }
        }
        // no list anywhere: the page itself is read for the links to its pieces
        if (!itself.entries.isEmpty()) {
            d.feed = itself;
            d.address = page.address;
            Trace.note("door: " + Feed.host(page.address) + " read as a page, " + itself.entries.size() + " pieces");
            return d;
        }
        d.why = "none";
        return d;
    }

    // ------------------------------------------------------------------ one piece

    /** Why a piece could not be read, when it could not. */
    static final class Reading {
        Article article;
        String why = "";
    }

    /**
     * A piece read: from the shelf if it was put aside, from the pages read
     * before, or from its page now. A piece with no page of its own is made
     * of the words its source carried.
     */
    static Reading read(Context c, Item i) {
        Reading r = new Reading();
        Article kept = Store.savedArticle(c, i);
        if (kept == null && i.link.length() > 0) {
            kept = Store.page(c, i.link);
        }
        if (kept != null && !kept.blocks.isEmpty()) {
            r.article = kept;
            return r;
        }
        if (i.link.length() == 0) {
            r.article = fromWords(i);
            return r;
        }
        try {
            Net.Got got = Net.get(i.link);
            String type = got.type.toLowerCase(java.util.Locale.ROOT);
            if (type.length() > 0 && !type.contains("html") && !type.contains("xml") && !type.contains("text")) {
                r.why = "not a page: " + type.split(";")[0];
                return r;
            }
            Article a = Page.read(got.text(), got.address);
            if (a.title.length() == 0) {
                a.title = i.title;
            }
            if (a.author.length() == 0) {
                a.author = i.author;
            }
            if (a.when < 0) {
                a.when = i.when;
            }
            if (a.blocks.isEmpty() && i.text.length() > 0) {
                a = fromWords(i);
            }
            if (!a.blocks.isEmpty()) {
                Store.keepPage(c, i.link, a);
            } else {
                r.why = "no words found";
            }
            r.article = a;
        } catch (Throwable t) {
            r.why = Net.why(t);
            Trace.note("read: " + i.host() + " " + r.why);
        }
        return r;
    }

    /** A piece made of the words its source carried: a question asked on a board, a note. */
    static Article fromWords(Item i) {
        Article a = Page.read("<html><body><article>" + i.text + "</article></body></html>",
            i.talk.length() > 0 ? i.talk : i.link);
        a.title = i.title;
        a.link = i.talk.length() > 0 ? i.talk : i.link;
        a.author = i.author;
        a.when = i.when;
        return a;
    }
}
