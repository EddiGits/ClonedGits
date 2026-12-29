package com.edwin.phonesearch;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;

import java.util.EnumSet;
import java.util.Set;

/** Which cards are on. */
final class Prefs {
    private final Context c;
    private final SharedPreferences p;

    Prefs(Context c) {
        this.c = c;
        p = c.getSharedPreferences("prefs", Context.MODE_PRIVATE);
    }

    boolean on(Kind k) {
        return p.getBoolean("on_" + k.name(), !k.offAtFirst());
    }

    void set(Kind k, boolean on) {
        p.edit().putBoolean("on_" + k.name(), on).apply();
    }

    /** On, and allowed by Android too. */
    boolean works(Kind k) {
        return on(k) && allowed(k);
    }

    boolean allowed(Kind k) {
        if (k == Kind.CONTACT) return c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        if (k == Kind.FILE) {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? Environment.isExternalStorageManager()
                    : c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    Set<Kind> working() {
        EnumSet<Kind> s = EnumSet.noneOf(Kind.class);
        for (Kind k : Kind.values()) if (works(k)) s.add(k);
        return s;
    }

    boolean tipsHidden() {
        return p.getBoolean("tips_hidden", false);
    }

    void hideTips() {
        p.edit().putBoolean("tips_hidden", true).apply();
    }
}
