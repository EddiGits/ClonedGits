package com.edwin.phonesearch;

import java.text.Normalizer;
import java.util.Locale;

/** Brings names and what is typed to the same plain form: "Wi-Fi", "wifi" and "WiFi" have to meet. */
final class Text {
    private Text() {}

    /** Lower case words with one space between them. Accents go; Tamil vowel signs stay. */
    static String plain(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); ) {
            int c = n.codePointAt(i);
            i += Character.charCount(c);
            if (c >= 0x300 && c <= 0x36F) continue;
            int type = Character.getType(c);
            boolean part = Character.isLetterOrDigit(c) || type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK;
            if (part) b.appendCodePoint(c);
            else if (c == '\'' || c == 0x2019 || type == Character.FORMAT) continue;
            else if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
        }
        return Normalizer.normalize(b.toString().trim(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    static String[] words(String plain) {
        return plain.isEmpty() ? new String[0] : plain.split(" ");
    }

    /** "WifiSettingsActivity" to "Wifi Settings Activity", "HTMLPage2" to "HTML Page 2". */
    static String spaced(String name) {
        return name.replaceAll("(?<=[\\p{Ll}\\d])(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})|(?<=\\p{L})(?=\\d)", " ");
    }

    /** A readable name for a screen that has none: its class name in words. */
    static String fromClass(String cls) {
        String s = cls.substring(Math.max(cls.lastIndexOf('.'), cls.lastIndexOf('$')) + 1);
        String cut = s.replaceAll("(Activity|Screen)(Alias)?$", "");
        String words = spaced((cut.isEmpty() ? s : cut).replaceAll("[_\\-]+", " ")).trim().replaceAll(" +", " ");
        return words.isEmpty() ? s : words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1);
    }

    /**
     * How many slips (a wrong, missing, extra or swapped letter) turn what was typed into the start of
     * the word. More than max comes back as max + 1.
     */
    static int slips(String typed, String word, int max) {
        int n = typed.length();
        int m = Math.min(word.length(), n + max);
        if (n - m > max) return max + 1;
        int[] before = new int[m + 1];
        int[] last = new int[m + 1];
        int[] now = new int[m + 1];
        for (int j = 0; j <= m; j++) last[j] = j;
        for (int i = 1; i <= n; i++) {
            now[0] = i;
            int low = i;
            for (int j = 1; j <= m; j++) {
                int cost = typed.charAt(i - 1) == word.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(last[j] + 1, now[j - 1] + 1), last[j - 1] + cost);
                if (i > 1 && j > 1 && typed.charAt(i - 1) == word.charAt(j - 2) && typed.charAt(i - 2) == word.charAt(j - 1)) {
                    v = Math.min(v, before[j - 2] + 1);
                }
                now[j] = v;
                low = Math.min(low, v);
            }
            if (low > max) return max + 1;
            int[] t = before;
            before = last;
            last = now;
            now = t;
        }
        int best = max + 1;
        for (int j = Math.max(0, n - max); j <= m; j++) best = Math.min(best, last[j]);
        return best;
    }
}
