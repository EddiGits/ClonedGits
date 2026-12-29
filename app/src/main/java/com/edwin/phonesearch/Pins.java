package com.edwin.phonesearch;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Home screen icons for results. The home app shows its own box to confirm each one. */
final class Pins {
    static final String ITEM = "item";

    private Pins() {}

    static boolean add(Context c, Item i) {
        ShortcutManager m = c.getSystemService(ShortcutManager.class);
        if (m == null || !m.isRequestPinShortcutSupported() || !m.requestPinShortcut(info(c, i), null)) {
            Toast.makeText(c, "Your home screen app doesn't take icons from other apps.", Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    static ShortcutInfo info(Context c, Item i) {
        String name = i.title.isEmpty() ? "Open" : i.title;
        return new ShortcutInfo.Builder(c, id(i)).setShortLabel(name).setLongLabel(name).setIcon(App.of(c).icons.forHome(i))
                .setIntent(new Intent(Intent.ACTION_VIEW).setClass(c, OpenActivity.class).putExtra(ITEM, i.toJson())).build();
    }

    private static String id(Item i) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(i.key().getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder("p");
            for (int n = 0; n < 12; n++) b.append(String.format(java.util.Locale.ROOT, "%02x", h[n]));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
