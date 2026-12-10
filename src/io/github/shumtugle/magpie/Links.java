package io.github.shumtugle.magpie;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Links in a piece's words: addresses written out, and the places where code
 * is kept, told apart from the rest, so a repository a piece speaks of can be
 * seen at a glance and opened where one likes.
 */
final class Links {

    /** An address written out, or a code host named without its scheme and followed by an owner and a name. */
    static final Pattern WRITTEN = Pattern.compile(
        "(?i)\\bhttps?://[^\\s<>\"«»“”]+"
        + "|(?<![\\w./@-])(?:github\\.com|gitlab\\.com|codeberg\\.org|bitbucket\\.org|gitee\\.com|huggingface\\.co)"
        + "/[\\w.-]+/[\\w.-]+");

    /** Hosts where code is kept, a project at owner/name. */
    private static final Set<String> HOSTS = new HashSet<String>(Arrays.asList(
        "github.com", "gitlab.com", "codeberg.org", "bitbucket.org", "gitee.com", "huggingface.co", "git.sr.ht"));

    /** First parts of such a host's paths that are its own pages, not an owner. */
    private static final Set<String> NOT_OWNERS = new HashSet<String>(Arrays.asList(
        "about", "account", "apps", "blog", "collections", "contact", "customer-stories", "datasets", "docs", "enterprise",
        "events", "explore", "features", "join", "login", "marketplace", "models", "new", "notifications", "orgs", "papers",
        "pricing", "pulls", "search", "security", "settings", "signup", "site", "spaces", "sponsors", "team", "topics",
        "trending", "users", "issues"));

    private Links() {
    }

    /**
     * A repository a link leads to, as owner/name, from any page inside it;
     * empty when it leads elsewhere. A model or a space at its host is one too.
     */
    static String repo(String href) {
        if (href == null) {
            return "";
        }
        String h = Feed.host(href).toLowerCase(Locale.ROOT);
        if (h.startsWith("www.")) {
            h = h.substring(4);
        }
        if (!HOSTS.contains(h)) {
            return "";
        }
        String path = href.replaceFirst("(?i)^https?://[^/]+", "").replaceAll("[?#].*$", "");
        String[] parts = path.replaceAll("^/+", "").split("/");
        int at = 0;
        /* A model's address names it straight; a space's and a set's carry their kind first. */
        if (h.equals("huggingface.co") && parts.length > 2 && (parts[0].equals("spaces") || parts[0].equals("datasets"))) {
            at = 1;
        }
        if (parts.length < at + 2 || parts[at].length() == 0 || parts[at + 1].length() == 0) {
            return "";
        }
        if (at == 0 && NOT_OWNERS.contains(parts[0].toLowerCase(Locale.ROOT))) {
            return "";
        }
        String name = parts[at + 1].replaceAll("\\.git$", "");
        return parts[at] + "/" + name;
    }

    /** The site's own furniture around a piece: its writers' pages, its sections, sharing and sign-in, a search engine's settings. */
    private static final Pattern CHROME = Pattern.compile(
        "(?i)^https?://[^/]+/(?:[^?#]*/)?(?:author|authors|writer|writers|staff|people|profile|user|users|tag|tags|category|"
        + "categories|topic|topics|section|about|about-us|contact|contact-us|login|signin|sign-in|register|signup|subscribe|"
        + "newsletter|newsletters|privacy|privacy-policy|terms|cookies|advertise|careers|jobs)(?:/[^/?#]*)?/?(?:[?#].*)?$"
        + "|^https?://(?:www\\.)?google\\.[a-z.]+/preferences"
        + "|^https?://(?:www\\.)?(?:facebook\\.com/sharer|twitter\\.com/intent|x\\.com/intent|linkedin\\.com/share"
        + "|reddit\\.com/submit|pinterest\\.com/pin/create|t\\.me/share|wa\\.me/|api\\.whatsapp\\.com/send)");

    /** Whether a link is the site's furniture rather than a place the piece speaks of. */
    static boolean chrome(String href) {
        return href != null && repo(href).length() == 0 && CHROME.matcher(href).find();
    }

    /** Where an address written in words ends: the stops of the sentence around it are not part of it. */
    static int trimmed(String text, int from, int to) {
        while (to > from) {
            char c = text.charAt(to - 1);
            if (".,;:!?'’”»".indexOf(c) >= 0) {
                to--;
            } else if (c == ')' || c == ']') {
                /* A closing bracket stays only when the address opened it. */
                char open = c == ')' ? '(' : '[';
                int opened = 0;
                int closed = 0;
                for (int i = from; i < to; i++) {
                    if (text.charAt(i) == open) {
                        opened++;
                    } else if (text.charAt(i) == c) {
                        closed++;
                    }
                }
                if (closed > opened) {
                    to--;
                } else {
                    break;
                }
            } else {
                break;
            }
        }
        return to;
    }
}
