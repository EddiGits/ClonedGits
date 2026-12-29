package com.edwin.phonesearch;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * One result: enough to show it and to open it again later, so that a favourite, a recent item and a
 * home screen icon all hold the same thing.
 */
final class Item {
    final Kind kind;
    final String title;
    final String sub;
    /** The app it belongs to, for its icon. Empty if it has none. */
    final String pkg;
    /** APP, SCREEN, SETTING: the screen's class. CONTACT: address of the WhatsApp chat, if any. */
    final String cls;
    /** SHORTCUT: its id. SETTING: the row to highlight. CONTACT: the number. FILE: its type. */
    final String id;
    /** SHORTCUT: its intents, one a line. SETTING: the action. Others: the address to open. */
    final String data;
    /** More words that find it. Not kept in favourites. */
    final String words;

    Item(Kind kind, String title, String sub, String pkg, String cls, String id, String data, String words) {
        this.kind = kind;
        this.title = title;
        this.sub = sub;
        this.pkg = pkg;
        this.cls = cls;
        this.id = id;
        this.data = data;
        this.words = words;
    }

    /** The same thing has the same key, whatever it is called now. */
    String key() {
        String rest = kind == Kind.SHORTCUT ? id
                : kind == Kind.CONTACT ? data + " " + id
                : kind == Kind.FILE || kind.isLink() ? data
                : cls + " " + data + " " + id;
        return (kind.isLink() ? "URL" : kind.name()) + " " + pkg + " " + rest;
    }

    String toJson() {
        try {
            return new JSONObject().put("kind", kind.name()).put("title", title).put("sub", sub).put("pkg", pkg)
                    .put("cls", cls).put("id", id).put("data", data).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Null if the text isn't an item. */
    static Item fromJson(String text) {
        if (text == null) return null;
        try {
            JSONObject o = new JSONObject(text);
            return new Item(Kind.valueOf(o.getString("kind")), o.getString("title"), o.optString("sub"),
                    o.optString("pkg"), o.optString("cls"), o.optString("id"), o.optString("data"), "");
        } catch (JSONException | IllegalArgumentException e) {
            return null;
        }
    }
}
