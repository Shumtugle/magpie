package io.github.shumtugle.magpie;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A list of lists, as another reader hands it over: outlines, each with the
 * address of a list in its xmlUrl. Folders are outlines too and carry none;
 * they are walked through, not kept. Only addresses come out, each once.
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

    /** The marks an attribute's value is written with, read back. */
    static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&#38;", "&").replace("&amp;", "&");
    }
}
