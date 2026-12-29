package com.edwin.phonesearch;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Favourites, the last things opened from here, and how often each was opened. Stays on the phone. */
final class Kept {
    private static final int RECENT = 8;
    private static final int COUNTED = 300;
    private final SharedPreferences p;

    Kept(Context c) {
        p = c.getSharedPreferences("kept", Context.MODE_PRIVATE);
    }

    List<Item> favourites() {
        return read("favourites");
    }

    /** The last things opened, without the favourites: those are shown anyway. */
    List<Item> recent() {
        List<Item> l = new ArrayList<>();
        for (Item i : read("recent")) if (!isFavourite(i)) l.add(i);
        return l;
    }

    boolean isFavourite(Item item) {
        return at(favourites(), item) >= 0;
    }

    void setFavourite(Item item, boolean on) {
        List<Item> l = favourites();
        int i = at(l, item);
        if (on && i < 0) l.add(item);
        if (!on && i >= 0) l.remove(i);
        write("favourites", l);
    }

    synchronized void opened(Item item) {
        if (!item.kind.keeps()) return;
        List<Item> l = read("recent");
        int i = at(l, item);
        if (i >= 0) l.remove(i);
        l.add(0, item);
        write("recent", l.size() > RECENT ? l.subList(0, RECENT) : l);
        Map<String, Integer> n = counts();
        n.merge(item.key(), 1, Integer::sum);
        if (n.size() > COUNTED) n.values().removeIf(v -> v < 2);
        p.edit().putString("counts", new JSONObject(n).toString()).apply();
    }

    void clearRecent() {
        p.edit().remove("recent").remove("counts").apply();
    }

    synchronized Map<String, Integer> counts() {
        Map<String, Integer> m = new HashMap<>();
        try {
            JSONObject o = new JSONObject(p.getString("counts", "{}"));
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                m.put(k, o.getInt(k));
            }
        } catch (JSONException ignored) {
            // An unreadable count only costs the order of the results.
        }
        return m;
    }

    private static int at(List<Item> l, Item item) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).key().equals(item.key())) return i;
        return -1;
    }

    private List<Item> read(String name) {
        List<Item> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(name, "[]"));
            for (int i = 0; i < a.length(); i++) {
                Item item = Item.fromJson(a.getString(i));
                if (item != null) l.add(item);
            }
        } catch (JSONException ignored) {
            // Nothing kept yet.
        }
        return l;
    }

    private void write(String name, List<Item> l) {
        JSONArray a = new JSONArray();
        for (Item i : l) a.put(i.toJson());
        p.edit().putString(name, a.toString()).apply();
    }
}
