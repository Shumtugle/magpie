package io.github.shumtugle.magpie;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The string table.
 *
 * English lives in the source, keyed by a stable id. Every other tongue lives
 * outside the source, in a module anyone can fill in a text editor and hand
 * to a stranger. A missing key falls back to English silently, so a module is
 * useful from its first line.
 *
 * One module travels inside the package, beside the code rather than in it,
 * and is taken up by itself the first time the application opens on a phone
 * that speaks its language: whoever the application is for should not have to know
 * that languages are modules. Once chosen or refused, the choice is theirs.
 */
public final class Words {

    /** The line a module opens with; it is how a module is told from any other text. */
    public static final String HEAD = "# a language for this application";

    public static final String[] IDS = {
        "search_hint", "all", "src_site", "src_board", "src_small", "src_blog", "reading",
        "read_at", "silent", "first_read", "stream_empty", "talk_n", "kept", "searching",
        "found_n", "found_none", "opening", "no_words", "not_read", "in_browser", "picture",
        "keep", "unkeep", "translate", "talk", "copy", "save_as", "share", "to_journal",
        "follow_site", "unkept", "kept_now", "nothing_opens", "copy_link", "copy_text", "copied",
        "not_yet_read", "saving", "saved", "not_saved", "making", "no_journal", "looking_list",
        "no_list", "list_there", "list_added", "read_here", "share_link", "shelf", "shelf_what",
        "shelf_empty", "settings", "sources", "site_lists", "remove", "add_list",
        "site_list_hint", "blogs", "blogs_none", "add_blog", "blog_hint", "import_lists",
        "imported", "import_none", "original", "glossed_note", "web_through", "mt_title",
        "mt_what", "mt_fetch", "mt_fetching", "mt_ready", "mt_failed", "mt_net", "mt_phone",
        "mt_fallback", "mt_remove", "catalog", "catalog_open", "catalog_what", "catalog_filter",
        "catalog_mine", "catalog_core", "catalog_rest", "catalog_none", "catalog_line",
        "catalog_on", "rubric_all_on", "rubric_all_off", "rubric_add", "rubric_how", "rubric_net",
        "rubric_phone", "rubric_phone_through", "rubric_phone_get", "rubric_phone_none", "cat_ai",
        "cat_asia", "cat_autos", "cat_bay", "cat_books", "cat_business", "cat_celebs_and_movies",
        "cat_culture", "cat_design", "cat_food", "cat_freedom_from_accounts", "cat_gaming",
        "cat_guns", "cat_linux", "cat_middle_east", "cat_music", "cat_podcasts", "cat_science",
        "cat_sports", "cat_technology", "cat_travel", "cat_usa", "cat_web_comics", "cat_world",
        "open_with", "links_title", "link_repo", "card_turned", "sets", "set_own", "sets_what",
        "sets_languages", "sets_more", "set_line", "set_no_model", "set_take", "set_taken",
        "rubric_look", "not_site", "topic_other", "topic_set", "topic_is", "topic_new",
        "topic_hint", "topic_none", "pictures", "pictures_on", "pictures_page", "pictures_how",
        "mt_langs", "mt_langs_what", "mt_langs_wait", "mt_lang_fetch", "mt_lang_fetching",
        "mt_lang_ready", "mt_lang_hold", "mt_lang_removed", "mt_busy", "turn_title",
        "turn_where_phone", "turn_where_net", "turn_hint", "turn_go", "turn_paste", "turn_clear",
        "turn_open", "turn_copy", "turn_share", "turn_waiting", "turn_same", "turn_missing",
        "turn_empty", "turn_open_app", "turn_how", "turn_auto", "turn_found", "turn_through",
        "turn_unmet", "turn_get", "turn_unmet_none", "listen", "listen_pause", "listen_on",
        "listen_end", "listen_title", "listen_at", "listen_voice", "listen_words",
        "listen_no_voice", "listen_no_language", "listen_turned", "listen_voices", "listen_head",
        "listen_how", "actions", "actions_pills", "actions_ring", "actions_ring_how",
        "web_translated", "web_original", "translate_into", "gloss", "gloss_on", "gloss_off",
        "gloss_how", "change", "into_hint", "journal", "journal_open", "journal_what",
        "journal_copy", "not_address", "scale_where", "ago_now", "ago_min", "ago_hour", "ago_day",
    };

    private static final String[] EN = {
        "search",
        "all",
        "",
        "",
        "",
        "blogs",
        "reading the sources",
        "read {t}",
        "silent: {s}",
        "reading the sources for the first time",
        "nothing gathered yet; the round button reads every source",
        "{n} in talk",
        "kept",
        "searching",
        "found: {n}",
        "nothing found here or at the sources that search",
        "opening the page",
        "no words found on the page",
        "the piece did not read here: {why}",
        "in the browser",
        "a picture",
        "keep",
        "take off the shelf",
        "translation",
        "talk",
        "copy",
        "save",
        "share",
        "to the journal",
        "follow the site",
        "taken off the shelf",
        "kept on the shelf",
        "nothing on the phone opens this",
        "copy the link",
        "copy the text",
        "copied",
        "the piece is not read yet",
        "saving",
        "saved",
        "not made: {why}",
        "making the file",
        "the journal is not on the phone, or takes nothing yet",
        "looking for the site's list",
        "this site keeps no list that could be found",
        "already followed",
        "followed: {name}",
        "read here",
        "share the link",
        "shelf",
        "pieces kept with their whole text, readable without the network",
        "nothing kept yet",
        "settings",
        "sources",
        "the site's lists",
        "remove",
        "add a list",
        "a list's address",
        "blogs",
        "none yet: a site's address finds its list by itself",
        "add a site",
        "a site's address",
        "bring the lists from another reader (OPML)",
        "new lists: {n} of {m}",
        "no lists found in the file",
        "as written",
        "translated here; a touch on a paragraph shows it as written",
        "the page through the translator",
        "translation on the phone",
        "English into Russian without the network. The model, {mb} MB, is fetched once and stays on the phone.",
        "fetch the model, {mb} MB",
        "fetching the model: {p}%",
        "the model is on the phone",
        "the model did not come: {why}",
        "through the network",
        "on the phone",
        "when the network translator is silent, the phone takes over by itself",
        "take the model off the phone",
        "catalogue of lists",
        "catalogue of lists",
        "{r} rubrics, {n} lists: topics, countries, cities, gathered by a community of readers",
        "find a rubric: a topic, a country, a language",
        "already read",
        "main topics",
        "topics, countries and cities",
        "no rubric by these words",
        "{lang} · {n} lists",
        "{k} read",
        "take all {n}",
        "let all {n} go",
        "take",
        "A list taken goes to the blogs, under this rubric as its topic; it is read from the next refresh.",
        "Translated through the network, from any language.",
        "Translated on the phone.",
        "Translated on the phone, through English.",
        "On the phone it needs {lang}: fetch it in the settings, under other languages.",
        "There is no model for {lang} to run on the phone; the translation through the network takes it.",
        "AI",
        "Asia",
        "Cars",
        "San Francisco Bay",
        "Books",
        "Business",
        "Celebrities and films",
        "Culture",
        "Design",
        "Food",
        "Free of accounts",
        "Games",
        "Guns",
        "Linux",
        "Middle East",
        "Music",
        "Podcasts",
        "Science",
        "Sports",
        "Technology",
        "Travel",
        "USA",
        "Web comics",
        "World",
        "open with…",
        "links in the piece · {n}",
        "repository · {host}",
        "translated",
        "sets",
        "my lists",
        "Look through lists without taking them: every rubric in a language, or one topic. Switching back to your own lists costs nothing; a set held long on its capsule leaves the row.",
        "languages",
        "Any rubric of the catalogue, a country or a city among them, can be looked through from its own page.",
        "{n} lists of {all} read",
        "no model on the phone for {lang}",
        "take these {n} lists as my own",
        "taken: they go with your own lists from the next refresh",
        "look through, not taking",
        "not the site's own list: it goes to the blogs",
        "other blogs",
        "put this blog under a topic",
        "topic: {t}",
        "a new topic",
        "the name of the topic",
        "under no topic",
        "pictures",
        "pictures on cards",
        "ask the page when the list has none",
        "A picture comes from the list itself; when the list names none, the head of the article is read for it, once for each article.",
        "other languages",
        "Into Russian through English: two models in turn. Each language is fetched on its own; fine shades may thin out on the way.",
        "the list of languages is on its way",
        "{lang}, {mb} MB",
        "fetching {lang}: {p}%",
        "{lang} is on the phone",
        "held, {lang} comes off the phone",
        "{lang} is off the phone",
        "another model is being fetched; a moment",
        "translation",
        "on the phone, without the network",
        "through the network",
        "a text in any language, or a link",
        "translate",
        "paste",
        "clear",
        "open as a piece",
        "copy the translation",
        "share the translation",
        "translating",
        "already in the language of the translation",
        "some paragraphs did not come back; translate tries them again",
        "Paste or type a text above. From any application, share a text to Magpie, or choose words and pick Magpie in the menu over them.",
        "open the translator",
        "held, the language mark above the stream opens it too",
        "by itself",
        "written in {lang}",
        "through English",
        "The phone has no model for {lang} yet.",
        "fetch {lang}, {mb} MB",
        "There is no model for {lang} to run on the phone; through the network it translates.",
        "listen",
        "pause",
        "go on",
        "end the reading",
        "the title",
        "paragraph {n} of {all}",
        "the voice is on its way",
        "the translation is on its way",
        "The phone has no voice that answers.",
        "The phone’s voice does not read this language: {lang}.",
        "listen to the translation",
        "voices of the phone",
        "reading aloud",
        "A piece and a translation are read by the phone’s own voice. Which one, and how fast, is chosen in the settings of the phone.",
        "what can be done with a piece",
        "capsules",
        "Magpie",
        "Magpie: a ring around the finger, opened by the spark beside the date, or by holding the round button and sliding onto a slice",
        "translated; touch for the original",
        "the original; touch for the translation",
        "translation into",
        "translate the cards",
        "titles translated",
        "titles as written",
        "titles and the words under them are translated on the cards; the mark beside the shelf turns it off and on",
        "change",
        "a language, two letters: ru, en, fi",
        "journal",
        "open the journal",
        "what the application did, to send when something goes wrong",
        "copy the journal",
        "no address in what was shared",
        "{i} of {n}",
        "just now",
        "{n} min ago",
        "{n} h ago",
        "{n} d ago",
    };

    private static final Map<String, String> TABLE = new LinkedHashMap<String, String>();
    private static final Map<String, String> MINE = new LinkedHashMap<String, String>();
    /** For every word of the module, the English it was translated from, as the module said. */
    private static final Map<String, String> FROM = new LinkedHashMap<String, String>();
    private static String moduleName = "";

    static {
        for (int i = 0; i < IDS.length; i++) {
            TABLE.put(IDS[i], EN[i]);
        }
    }

    private Words() {
    }

    public static String en(String id) {
        String s = TABLE.get(id);
        return s == null ? id : s;
    }

    /** The word as the reader should see it: their module first, English behind it. */
    public static String s(String id) {
        String s = MINE.get(id);
        if (s != null && s.length() > 0) {
            return s;
        }
        return en(id);
    }

    public static String name() {
        return moduleName;
    }

    public static boolean active() {
        return MINE.size() > 0;
    }

    public static int filled() {
        return MINE.size();
    }

    public static int total() {
        return IDS.length;
    }

    public static void forget() {
        MINE.clear();
        FROM.clear();
        moduleName = "";
    }

    /**
     * How many words of the module were translated from an English that has
     * changed since: the key is the same, the meaning moved on, and the old
     * translation still stands until a newer module comes.
     */
    public static int stale() {
        int n = 0;
        for (Map.Entry<String, String> entry : FROM.entrySet()) {
            if (MINE.containsKey(entry.getKey()) && !entry.getValue().equals(en(entry.getKey()))) {
                n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- storage

    public static void load(Context context) {
        SharedPreferences p = context.getSharedPreferences("words", Context.MODE_PRIVATE);
        moduleName = p.getString("!name", "");
        MINE.clear();
        FROM.clear();
        for (int i = 0; i < IDS.length; i++) {
            String v = p.getString(IDS[i], "");
            if (v.length() > 0) {
                MINE.put(IDS[i], v);
            }
            String was = p.getString("~" + IDS[i], null);
            if (was != null) {
                FROM.put(IDS[i], was);
            }
        }
        if (!p.getBoolean("!settled", false)) {
            settle(context);
        } else if (active() && filled() < total()) {
            refresh(context);
        }
    }

    /** The module that travels inside for this phone's language, or nothing. */
    private static String inside(Context context) {
        String tongue = Locale.getDefault().getLanguage();
        /* A phone that speaks a language no module travels for, and not English, is given the one that does travel. */
        String[] have = new String[0];
        try {
            have = context.getAssets().list("modules");
        } catch (Exception none) {
            have = new String[0];
        }
        boolean there = false;
        for (String h : have) {
            if (h.equals(tongue + ".txt")) {
                there = true;
            }
        }
        if (!there && !tongue.equals("en")) {
            tongue = "ru";
        }
        try {
            InputStream in = context.getAssets().open("modules/" + tongue + ".txt");
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int got;
            while ((got = in.read(chunk)) > 0) {
                all.write(chunk, 0, got);
            }
            in.close();
            String text = new String(all.toByteArray(), "UTF-8");
            return isModule(text) ? text : null;
        } catch (Exception none) {
            return null;
        }
    }

    /**
     * A newer version brought words the module in use lacks. If that module
     * is the one that travels inside, and the one inside now says more, the
     * one inside takes its place; a module loaded by hand is never touched.
     */
    private static void refresh(Context context) {
        String text = inside(context);
        if (text == null) {
            return;
        }
        String hadName = moduleName;
        int had = filled();
        Map<String, String> mine = new LinkedHashMap<String, String>(MINE);
        Map<String, String> from = new LinkedHashMap<String, String>(FROM);
        read(text);
        if (moduleName.equals(hadName) && filled() > had) {
            save(context);
            Trace.note("language: the module inside grew, " + had + " to " + filled());
            return;
        }
        MINE.clear();
        MINE.putAll(mine);
        FROM.clear();
        FROM.putAll(from);
        moduleName = hadName;
    }

    /**
     * The first opening: if the phone speaks the language of the module that
     * travels inside, the module is taken up. Whatever happens, it happens
     * once; afterwards only a hand changes the language.
     */
    private static void settle(Context context) {
        String text = inside(context);
        if (text != null) {
            read(text);
            save(context);
            Trace.note("language: the module inside taken up, " + Locale.getDefault().getLanguage());
        }
        context.getSharedPreferences("words", Context.MODE_PRIVATE).edit()
            .putBoolean("!settled", true).apply();
    }

    public static void save(Context context) {
        SharedPreferences.Editor e =
            context.getSharedPreferences("words", Context.MODE_PRIVATE).edit();
        e.clear();
        e.putBoolean("!settled", true);
        e.putString("!name", moduleName);
        for (Map.Entry<String, String> entry : MINE.entrySet()) {
            e.putString(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, String> entry : FROM.entrySet()) {
            e.putString("~" + entry.getKey(), entry.getValue());
        }
        e.apply();
    }

    // ----------------------------------------------------------------- module

    /**
     * A module is plain text, and it carries every line whether filled or not:
     * the English above as a comment, the key and the word below. Written out
     * whole, it can be finished in any editor by someone who has never seen
     * the application, and brought back in.
     */
    public static String write() {
        StringBuilder b = new StringBuilder();
        b.append(HEAD).append('\n');
        b.append("# fill the empty lines and load the file back\n\n");
        b.append("module ").append(moduleName.length() > 0 ? moduleName : "untitled")
            .append("\n\n");
        for (int i = 0; i < IDS.length; i++) {
            String mine = MINE.get(IDS[i]);
            b.append("# ").append(en(IDS[i])).append('\n');
            b.append(IDS[i]).append('\t').append(mine == null ? "" : mine).append("\n\n");
        }
        return b.toString();
    }

    /** Whether a text is a module at all, judged by its first line. */
    public static boolean isModule(String text) {
        if (text == null) {
            return false;
        }
        String t = text.startsWith("\uFEFF") ? text.substring(1) : text;
        return t.trim().startsWith(HEAD);
    }

    public static void read(String text) {
        if (text == null) {
            return;
        }
        MINE.clear();
        FROM.clear();
        moduleName = "";
        String[] lines = text.split("\n");
        /* The English a line was made from stands as a comment just above it. */
        String above = null;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.length() == 0) {
                continue;
            }
            if (line.charAt(0) == '#') {
                above = line.substring(1).trim();
                continue;
            }
            int cut = line.indexOf('\t');
            if (cut < 0) {
                cut = line.indexOf(' ');
            }
            if (cut <= 0) {
                continue;
            }
            String key = line.substring(0, cut).trim();
            String value = line.substring(cut + 1).trim();
            if (key.equals("module")) {
                moduleName = value;
            } else if (TABLE.containsKey(key) && value.length() > 0) {
                MINE.put(key, value);
                if (above != null) {
                    FROM.put(key, above);
                }
            }
            above = null;
        }
    }
}
