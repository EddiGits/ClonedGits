package com.edwin.phonesearch;

/** An item made ready for matching, so that a keystroke only has to compare. */
final class Entry {
    final Item item;
    private final String title;
    private final String compact;
    private final String[] words;
    private final String initials;
    private final String[] more;

    Entry(Item item) {
        this.item = item;
        title = Text.plain(item.title);
        compact = title.replace(" ", "");
        words = Text.words(Text.plain(Text.spaced(item.title)));
        StringBuilder b = new StringBuilder();
        for (String w : words) b.append(w.charAt(0));
        initials = b.toString();
        more = Text.words(Text.plain(item.sub + " " + item.words));
    }

    /** What was typed, prepared once for all entries. */
    static final class Query {
        final String plain;
        final String compact;
        final String[] words;

        Query(String typed) {
            plain = Text.plain(typed);
            compact = plain.replace(" ", "");
            words = Text.words(plain);
        }

        boolean empty() {
            return words.length == 0;
        }
    }

    /** 0 if it doesn't match; the better the match, the higher. */
    int score(Query q) {
        if (title.equals(q.plain) || compact.equals(q.compact)) return 1000;
        int longer = Math.min(60, Math.max(0, compact.length() - q.compact.length()));
        if (compact.startsWith(q.compact)) return 900 - longer;
        int byWords = 0;
        int inTitle = 0;
        for (String w : q.words) {
            int best = 0;
            for (String t : words) best = Math.max(best, part(w, t));
            for (String t : Text.words(title)) best = Math.max(best, part(w, t));
            if (best > 0) inTitle++;
            else for (String t : more) best = Math.max(best, part(w, t) / 3);
            if (best == 0) {
                byWords = 0;
                break;
            }
            byWords += best;
        }
        if (byWords > 0) byWords = byWords * 6 / q.words.length + (inTitle == q.words.length ? 150 : inTitle > 0 ? 60 : 0) - longer / 2;
        int whole = 0;
        if (q.compact.length() >= 2 && initials.startsWith(q.compact)) whole = 520 - longer;
        else if (q.compact.length() >= 3 && compact.contains(q.compact)) whole = 400 - longer;
        return Math.max(0, Math.max(byWords, whole));
    }

    private static int part(String typed, String word) {
        if (word.equals(typed)) return 100;
        if (word.startsWith(typed)) return 85;
        return typed.length() >= 3 && word.contains(typed) ? 40 : 0;
    }

    /** Like score, but allows for typing slips. Used only when a card would otherwise be empty. */
    int scoreWithSlips(Query q) {
        int total = 0;
        for (String w : q.words) {
            int allowed = w.length() >= 8 ? 2 : w.length() >= 4 ? 1 : 0;
            int best = allowed + 1;
            for (String t : words) best = Math.min(best, slips(w, t, allowed));
            if (best > 0) for (String t : more) best = Math.min(best, slips(w, t, allowed));
            if (best > allowed) {
                total = -1;
                break;
            }
            total += best;
        }
        int allowed = q.compact.length() >= 8 ? 2 : q.compact.length() >= 4 ? 1 : 0;
        int whole = allowed == 0 ? 1 : Text.slips(q.compact, compact, allowed);
        int best = total < 0 ? whole > allowed ? -1 : whole : whole > allowed ? total : Math.min(total, whole);
        return best < 0 ? 0 : Math.max(1, 300 - 80 * best - Math.min(60, Math.max(0, compact.length() - q.compact.length())));
    }

    private static int slips(String typed, String word, int allowed) {
        if (allowed == 0) return word.startsWith(typed) ? 0 : 1;
        // People rarely get the first letter wrong; without this rule "code" brings up "mode".
        if (typed.charAt(0) != word.charAt(0) && (typed.length() < 2 || word.length() < 2 || typed.charAt(0) != word.charAt(1))) return allowed + 1;
        return Text.slips(typed, word, allowed);
    }
}
