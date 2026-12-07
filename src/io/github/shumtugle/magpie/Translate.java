package io.github.shumtugle.magpie;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A page's address as the translator serves it: the same page, under the
 * translator's own host, read in another language, with a way back to the
 * original on the page itself. The window that read the piece stays the
 * original.
 *
 * The translator names its host after the site's: every dash in the site's
 * name doubled, then every dot made a dash. The shape of that address is
 * kept beside the code.
 */
final class Translate {

    private Translate() {
    }

    static String through(String address, String into) {
        Matcher m = Pattern.compile("(?i)^https?://([^/?#]+)([^?#]*)(?:\\?([^#]*))?").matcher(address == null ? "" : address);
        String shape = Ways.get("translate");
        if (!m.find() || shape.length() == 0) {
            return address;
        }
        String host = m.group(1).toLowerCase(java.util.Locale.ROOT);
        int colon = host.indexOf(':');
        if (colon >= 0) {
            host = host.substring(0, colon);
        }
        String named = host.replace("-", "--").replace('.', '-');
        String path = m.group(2).length() == 0 ? "/" : m.group(2);
        String query = m.group(3) == null || m.group(3).length() == 0 ? "" : "&" + m.group(3);
        return shape.replace("{host}", named).replace("{path}", path).replace("{to}", into).replace("{query}", query);
    }
}
