package io.github.shumtugle.magpie;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings that belong to the owner of the phone: the seed of the colours,
 * which sources are read, the lists of blogs, and the language a page is
 * translated into.
 */
public final class Keep {

    private Keep() {
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("keep", Context.MODE_PRIVATE);
    }

    /** Hue in degrees and richness from nought to one. */
    public static float[] look(Context context) {
        SharedPreferences kept = store(context);
        return new float[] {kept.getFloat("hue", Tone.HUE), kept.getFloat("rich", Tone.RICH)};
    }

    /** Whether the seed follows the wallpaper; it does not until asked. */
    public static boolean wall(Context context) {
        return store(context).getBoolean("wall", false);
    }

    public static void saveLook(Context context, float hue, float rich, boolean wall) {
        store(context).edit().putFloat("hue", hue).putFloat("rich", rich).putBoolean("wall", wall).apply();
    }

    /** Whether a source is read for the stream; all are, until switched off. */
    public static boolean on(Context context, String source) {
        return store(context).getBoolean("on." + source, true);
    }

    public static void setOn(Context context, String source, boolean on) {
        store(context).edit().putBoolean("on." + source, on).apply();
    }

    /** The lists of one source, one address to a line; empty means the ones that come with the application. */
    public static String lists(Context context, String source) {
        return store(context).getString("lists." + source, "");
    }

    public static void saveLists(Context context, String source, String lines) {
        store(context).edit().putString("lists." + source, lines).apply();
    }

    /** A plain kept text, by its name. */
    public static String text(Context context, String name, String otherwise) {
        return store(context).getString(name, otherwise);
    }

    public static void saveText(Context context, String name, String value) {
        store(context).edit().putString(name, value).apply();
    }

    /** The topic each list is kept under, by its address; a list with none is not in the map. */
    public static java.util.LinkedHashMap<String, String> topics(Context context) {
        java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<String, String>();
        for (String line : store(context).getString("topics", "").split("\n")) {
            int tab = line.indexOf('\t');
            if (tab > 0 && tab < line.length() - 1) {
                out.put(line.substring(tab + 1), line.substring(0, tab));
            }
        }
        return out;
    }

    /** A list put under a topic; an empty topic takes it out of every one. */
    public static void saveTopic(Context context, String list, String topic) {
        java.util.LinkedHashMap<String, String> all = topics(context);
        if (topic == null || topic.trim().length() == 0) {
            all.remove(list);
        } else {
            all.put(list, topic.trim().replace('\t', ' ').replace('\n', ' '));
        }
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : all.entrySet()) {
            b.append(e.getValue()).append('\t').append(e.getKey()).append('\n');
        }
        store(context).edit().putString("topics", b.toString()).apply();
    }

    /** Whether cards carry pictures at all. */
    public static boolean pictures(Context context) {
        return store(context).getBoolean("pictures", true);
    }

    public static void savePictures(Context context, boolean on) {
        store(context).edit().putBoolean("pictures", on).apply();
    }

    /** Whether a card whose list names no picture asks the piece's own page for one. */
    public static boolean pagePictures(Context context) {
        return store(context).getBoolean("pictures.page", true);
    }

    public static void savePagePictures(Context context, boolean on) {
        store(context).edit().putBoolean("pictures.page", on).apply();
    }

    /** Whether a piece's doings wait in a ring rather than stand as capsules over the text. */
    /** Where the translation is made: "net" through the network, "phone" on the phone itself. */
    public static String mt(Context context) {
        return store(context).getString("mt", "net");
    }

    public static void saveMt(Context context, String where) {
        store(context).edit().putString("mt", where).apply();
    }

    public static boolean ring(Context context) {
        return store(context).getBoolean("ring", false);
    }

    public static void saveRing(Context context, boolean on) {
        store(context).edit().putBoolean("ring", on).apply();
    }

    /** The language pages are translated into: the phone's own speech may be another. */
    public static String into(Context context) {
        return store(context).getString("into", "ru");
    }

    public static void saveInto(Context context, String language) {
        store(context).edit().putString("into", language).apply();
    }

    /** Whether the cards show their titles translated. */
    public static boolean gloss(Context context) {
        return store(context).getBoolean("gloss", true);
    }

    public static void saveGloss(Context context, boolean on) {
        store(context).edit().putBoolean("gloss", on).apply();
    }

    public static long readAt(Context context) {
        return store(context).getLong("readAt", 0L);
    }

    public static void saveReadAt(Context context, long when) {
        store(context).edit().putLong("readAt", when).apply();
    }
}
