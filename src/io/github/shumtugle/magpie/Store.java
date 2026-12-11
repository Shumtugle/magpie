package io.github.shumtugle.magpie;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * What the application keeps on the phone: the last stream as it came, the
 * pieces put aside with their whole text, and pages already read, so a piece
 * opened twice is not fetched twice.
 *
 * Every file is written beside itself first and then put in place, so a
 * write cut short by the phone leaves the old file whole.
 */
final class Store {

    private static final int PAGES_KEPT = 60;

    private Store() {
    }

    // ------------------------------------------------------------------ the stream

    static void saveStream(Context c, List<Item> items) {
        saveStream(c, items, "");
    }

    /** One's own stream under the empty name; a set's under its own, in a file of its own. */
    static void saveStream(Context c, List<Item> items, String kept) {
        JSONArray all = new JSONArray();
        for (Item i : items) {
            all.put(i.json());
        }
        write(streamFile(c, kept), all.toString());
    }

    private static File streamFile(Context c, String kept) {
        if (kept == null || kept.length() == 0) {
            return new File(c.getFilesDir(), "stream.json");
        }
        File d = new File(c.getFilesDir(), "sets");
        d.mkdirs();
        return new File(d, Integer.toHexString(kept.hashCode()) + ".json");
    }

    /** When a set's stream was last read; 0 when never. */
    static long streamAt(Context c, String kept) {
        File f = streamFile(c, kept);
        return f.exists() ? f.lastModified() : 0;
    }

    static ArrayList<Item> stream(Context c) {
        return stream(c, "");
    }

    static ArrayList<Item> stream(Context c, String kept) {
        ArrayList<Item> out = new ArrayList<Item>();
        String s = read(streamFile(c, kept));
        if (s.length() == 0) {
            return out;
        }
        try {
            JSONArray all = new JSONArray(s);
            for (int k = 0; k < all.length(); k++) {
                out.add(Item.of(all.getJSONObject(k)));
            }
        } catch (Exception unread) {
            Trace.note("store: the stream did not read, " + unread.getClass().getSimpleName());
        }
        return out;
    }

    // ------------------------------------------------------------------ put aside

    private static File shelf(Context c) {
        File d = new File(c.getFilesDir(), "saved");
        if (!d.isDirectory() && !d.mkdirs()) {
            Trace.note("store: no shelf");
        }
        return d;
    }

    private static String name(Item i) {
        return Integer.toHexString(i.key().hashCode()) + ".json";
    }

    static boolean saved(Context c, Item i) {
        return new File(shelf(c), name(i)).exists();
    }

    /** A piece put aside: what was found, and what was read, together, with the moment it was put. */
    static void save(Context c, Item i, Article a) {
        try {
            JSONObject o = new JSONObject();
            o.put("item", i.json());
            if (a != null) {
                o.put("article", a.json());
            }
            o.put("at", System.currentTimeMillis());
            write(new File(shelf(c), name(i)), o.toString());
        } catch (Exception never) {
            Trace.note("store: not put aside, " + never.getClass().getSimpleName());
        }
    }

    static void unsave(Context c, Item i) {
        if (!new File(shelf(c), name(i)).delete()) {
            Trace.note("store: nothing to take off the shelf");
        }
    }

    /** One piece on the shelf. */
    static final class Kept {
        Item item;
        Article article;
        long at;
    }

    /** The shelf, the last put first. */
    static ArrayList<Kept> shelfAll(Context c) {
        ArrayList<Kept> out = new ArrayList<Kept>();
        File[] files = shelf(c).listFiles();
        if (files == null) {
            return out;
        }
        for (File f : files) {
            if (!f.getName().endsWith(".json")) {
                continue;
            }
            try {
                JSONObject o = new JSONObject(read(f));
                Kept k = new Kept();
                k.item = Item.of(o.getJSONObject("item"));
                JSONObject a = o.optJSONObject("article");
                k.article = a == null ? null : Article.of(a);
                k.at = o.optLong("at", f.lastModified());
                out.add(k);
            } catch (Exception unread) {
                Trace.note("store: a shelf file did not read, " + f.getName());
            }
        }
        Collections.sort(out, new Comparator<Kept>() {
            public int compare(Kept a, Kept b) {
                return a.at > b.at ? -1 : a.at < b.at ? 1 : 0;
            }
        });
        return out;
    }

    static Article savedArticle(Context c, Item i) {
        File f = new File(shelf(c), name(i));
        if (!f.exists()) {
            return null;
        }
        try {
            JSONObject a = new JSONObject(read(f)).optJSONObject("article");
            return a == null ? null : Article.of(a);
        } catch (Exception unread) {
            return null;
        }
    }

    // ------------------------------------------------------------------ pages read

    private static File pages(Context c) {
        File d = new File(c.getCacheDir(), "pages");
        if (!d.isDirectory() && !d.mkdirs()) {
            Trace.note("store: no page cache");
        }
        return d;
    }

    static void keepPage(Context c, String link, Article a) {
        write(new File(pages(c), Integer.toHexString(Feed.canonical(link).hashCode()) + ".json"), a.json().toString());
        File[] all = pages(c).listFiles();
        if (all != null && all.length > PAGES_KEPT) {
            java.util.Arrays.sort(all, new Comparator<File>() {
                public int compare(File x, File y) {
                    return Long.compare(x.lastModified(), y.lastModified());
                }
            });
            for (int k = 0; k < all.length - PAGES_KEPT; k++) {
                if (!all[k].delete()) {
                    Trace.note("store: an old page stays");
                }
            }
        }
    }

    static Article page(Context c, String link) {
        File f = new File(pages(c), Integer.toHexString(Feed.canonical(link).hashCode()) + ".json");
        if (!f.exists()) {
            return null;
        }
        try {
            return Article.of(new JSONObject(read(f)));
        } catch (Exception unread) {
            return null;
        }
    }

    // ------------------------------------------------------------------ files

    static void write(File f, String text) {
        File side = new File(f.getPath() + ".new");
        try {
            FileOutputStream out = new FileOutputStream(side);
            out.write(text.getBytes("UTF-8"));
            out.getFD().sync();
            out.close();
            if (!side.renameTo(f)) {
                throw new IOException("not put in place");
            }
        } catch (IOException unwritten) {
            Trace.note("store: " + f.getName() + " not written, " + unwritten.getMessage());
        }
    }

    static String read(File f) {
        if (!f.exists()) {
            return "";
        }
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] all = new byte[(int) f.length()];
            int got = 0;
            while (got < all.length) {
                int n = in.read(all, got, all.length - got);
                if (n < 0) {
                    break;
                }
                got += n;
            }
            in.close();
            return new String(all, 0, got, "UTF-8");
        } catch (IOException unread) {
            return "";
        }
    }
}
