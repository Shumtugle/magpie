package io.github.shumtugle.magpie;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Cyrillic words spelled in Latin letters, for file names: a name that any
 * file system and any address keeps as it is.
 */
final class Translit {

    private static final Map<Character, String> TABLE = new HashMap<Character, String>();

    static {
        String[] pairs = {
        "\u0430", "a",
        "\u0431", "b",
        "\u0432", "v",
        "\u0433", "g",
        "\u0434", "d",
        "\u0435", "e",
        "\u0451", "yo",
        "\u0436", "zh",
        "\u0437", "z",
        "\u0438", "i",
        "\u0439", "y",
        "\u043a", "k",
        "\u043b", "l",
        "\u043c", "m",
        "\u043d", "n",
        "\u043e", "o",
        "\u043f", "p",
        "\u0440", "r",
        "\u0441", "s",
        "\u0442", "t",
        "\u0443", "u",
        "\u0444", "f",
        "\u0445", "kh",
        "\u0446", "ts",
        "\u0447", "ch",
        "\u0448", "sh",
        "\u0449", "shch",
        "\u044a", "",
        "\u044b", "y",
        "\u044c", "",
        "\u044d", "e",
        "\u044e", "yu",
        "\u044f", "ya",
        };
        for (int i = 0; i < pairs.length; i += 2) {
            TABLE.put(pairs[i].charAt(0), pairs[i + 1]);
        }
    }

    private Translit() {
    }

    static String latin(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char low = Character.toLowerCase(c);
            String t = TABLE.get(low);
            if (t == null) {
                b.append(c);
            } else if (c != low && t.length() > 0) {
                b.append(t.substring(0, 1).toUpperCase(Locale.ROOT)).append(t.substring(1));
            } else {
                b.append(t);
            }
        }
        return b.toString();
    }
}
