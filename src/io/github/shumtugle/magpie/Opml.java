package io.github.shumtugle.magpie;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A list of lists, as another reader hands it over: outlines, each with the
 * address of a list in its xmlUrl. Folders are outlines too and carry none;
 * their names are the topics the lists inside them are kept under.
 */
final class Opml {

    private static final Pattern OUTLINE = Pattern.compile("(?is)<outline\\b([^>]*)>");
    private static final Pattern XML_URL = Pattern.compile("(?is)\\bxmlUrl\\s*=\\s*(\"([^\"]*)\"|'([^']*)')");
    private static final Pattern ROOT = Pattern.compile("(?is)<opml\\b");

    private Opml() {
    }

    /** True when the words look like such a list, before anything is read out of them. */
    static boolean looksLike(String text) {
        return text != null && ROOT.matcher(text).find();
    }

    /** Every list's address in the order written, each once, only the web's own. */
    static ArrayList<String> addresses(String text) {
        ArrayList<String> out = new ArrayList<String>();
        if (text == null) {
            return out;
        }
        Matcher m = OUTLINE.matcher(text);
        while (m.find()) {
            Matcher u = XML_URL.matcher(m.group(1));
            if (!u.find()) {
                continue;
            }
            String a = unescape(u.group(2) != null ? u.group(2) : u.group(3)).trim();
            if (!a.matches("(?i)https?://\\S+")) {
                continue;
            }
            if (a.regionMatches(true, 0, "http://", 0, 7)) {
                a = "http://" + a.substring(7);
            } else {
                a = "https://" + a.substring(8);
            }
            if (!out.contains(a)) {
                out.add(a);
            }
        }
        return out;
    }

    private static final Pattern TAG = Pattern.compile("(?is)<(/?)outline\\b([^>]*?)(/?)>");
    private static final Pattern TITLE = Pattern.compile("(?is)\\b(?:title|text)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')");
    /** Folder names that sort nothing: every list is in them. */
    private static final Pattern NO_TOPIC = Pattern.compile("(?i)^(all|everything|uncategori[sz]ed|feeds|subscriptions|\\u0432\\u0441\\u0435|kaikki)$");

    /** Each list's address with the name of the folder it lies in, the nearest folder; lists in no folder are left out. */
    static Map<String, String> topics(String text) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (text == null) {
            return out;
        }
        ArrayList<String> folders = new ArrayList<String>();
        Matcher m = TAG.matcher(text);
        while (m.find()) {
            if (m.group(1).length() > 0) {
                if (!folders.isEmpty()) {
                    folders.remove(folders.size() - 1);
                }
                continue;
            }
            String inside = m.group(2);
            boolean closed = m.group(3).length() > 0 || inside.endsWith("/");
            Matcher u = XML_URL.matcher(inside);
            if (u.find()) {
                String a = unescape(u.group(2) != null ? u.group(2) : u.group(3)).trim();
                String topic = folders.isEmpty() ? "" : folders.get(folders.size() - 1);
                if (a.matches("(?i)https?://\\S+") && topic.length() > 0 && !out.containsKey(a)) {
                    out.put(a, topic);
                }
                if (!closed) {
                    folders.add(folders.isEmpty() ? "" : folders.get(folders.size() - 1));
                }
                continue;
            }
            if (!closed) {
                Matcher t = TITLE.matcher(inside);
                String name = t.find() ? unescape(t.group(2) != null ? t.group(2) : t.group(3)).trim() : "";
                folders.add(NO_TOPIC.matcher(name).matches() ? "" : name);
            }
        }
        return out;
    }

    /** The marks an attribute's value is written with, read back. */
    static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&#38;", "&").replace("&amp;", "&");
    }
}
