package com.edwin.phonesearch;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Sorts what matches into one list a kind, best first. A kind with no match has no list. */
final class Search {
    /** The most that "Show all" can show on one card. */
    static final int MOST = 60;
    /** From here on something was plainly meant, so near misses on other cards stay away. */
    private static final int PLAIN_MATCH = 400;

    private Search() {}

    private static final class Hit {
        final Item item;
        final int score;

        Hit(Item item, int score) {
            this.item = item;
            this.score = score;
        }
    }

    static Map<Kind, List<Item>> find(Map<Kind, List<Entry>> lists, Set<Kind> on, Map<String, Integer> opened, String typed) {
        Map<Kind, List<Item>> found = new EnumMap<>(Kind.class);
        Entry.Query q = new Entry.Query(typed);
        if (!q.empty()) {
            int best = 0;
            for (Map.Entry<Kind, List<Entry>> e : lists.entrySet()) {
                if (on.contains(e.getKey())) best = Math.max(best, take(e.getKey(), e.getValue(), q, false, opened, found));
            }
            if (best < PLAIN_MATCH) {
                for (Map.Entry<Kind, List<Entry>> e : lists.entrySet()) {
                    if (on.contains(e.getKey()) && !found.containsKey(e.getKey())) take(e.getKey(), e.getValue(), q, true, opened, found);
                }
            }
        }
        if (on.contains(Kind.SUM)) {
            String sum = Sum.solve(typed);
            if (sum != null) {
                List<Item> l = new ArrayList<>();
                l.add(new Item(Kind.SUM, sum, typed.trim() + " · tap to copy", "", "", "", sum, ""));
                found.put(Kind.SUM, l);
            }
        }
        return found;
    }

    private static int take(Kind k, List<Entry> all, Entry.Query q, boolean slips, Map<String, Integer> opened, Map<Kind, List<Item>> found) {
        List<Hit> hits = new ArrayList<>();
        int best = 0;
        for (Entry e : all) {
            int s = slips ? e.scoreWithSlips(q) : e.score(q);
            if (s <= 0) continue;
            best = Math.max(best, s);
            Integer n = opened.isEmpty() ? null : opened.get(e.item.key());
            hits.add(new Hit(e.item, s + (n == null ? 0 : Math.min(120, 30 + 10 * n))));
        }
        if (hits.isEmpty()) return 0;
        // Stable, so equal ones keep their order: screens of apps with an icon come first.
        hits.sort((a, b) -> b.score != a.score ? b.score - a.score : Integer.compare(a.item.title.length(), b.item.title.length()));
        List<Item> l = new ArrayList<>();
        for (Hit h : hits.subList(0, Math.min(MOST, hits.size()))) l.add(h.item);
        found.put(k, l);
        return best;
    }
}
