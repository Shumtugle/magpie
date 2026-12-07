package io.github.shumtugle.magpie;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

/**
 * Where things are fetched from, and the marks a page is read by.
 *
 * None of it is in the source. The addresses belong to other people's
 * services and the marks to other people's pages; either may change on a
 * morning nobody chose, and when it does, the file beside the code is
 * mended, not the code. The source knows only that a source has a list,
 * that a list has entries, and that a page has a body.
 */
final class Ways {

    private static final Map<String, String> SAID = new HashMap<String, String>();

    private Ways() {
    }

    static synchronized void ready(android.content.Context context) {
        if (!SAID.isEmpty()) {
            return;
        }
        try {
            read(context.getAssets().open("ways.txt"));
        } catch (Exception unread) {
            Trace.note("ways: the package did not give them, " + unread.getClass().getSimpleName());
        }
    }

    static synchronized void read(InputStream in) {
        SAID.clear();
        if (in == null) {
            return;
        }
        try {
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            String line;
            while ((line = lines.readLine()) != null) {
                if (line.trim().length() == 0 || line.trim().charAt(0) == '#') {
                    continue;
                }
                int cut = line.indexOf('\t');
                if (cut <= 0) {
                    continue;
                }
                SAID.put(line.substring(0, cut).trim(), line.substring(cut + 1).trim());
            }
            lines.close();
        } catch (Exception unread) {
            Trace.note("ways: not read, " + unread.getClass().getSimpleName());
        }
    }

    static synchronized String get(String key) {
        String v = SAID.get(key);
        return v == null ? "" : v;
    }

    /** An address with the words looked for put in, made safe for an address. */
    static String asking(String key, String words) {
        try {
            return get(key).replace("{q}", URLEncoder.encode(words, "UTF-8"));
        } catch (Exception never) {
            return get(key).replace("{q}", words);
        }
    }

    /** An address with one number or name put in. */
    static String with(String key, String id) {
        return get(key).replace("{id}", id);
    }

    /** The parts of a value parted by spaces. */
    static String[] list(String key) {
        String v = get(key);
        return v.length() == 0 ? new String[0] : v.split("\\s+");
    }
}
