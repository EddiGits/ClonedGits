package com.edwin.phonesearch;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.os.Process;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads what other apps offer. Only things that this app may really open are returned. */
final class AppReader {
    private final Context c;
    private final PackageManager pm;
    private final LauncherApps launcher;
    /** The phone's own Settings app; its screens get the Settings card. */
    final String settingsApp;

    AppReader(Context c) {
        this.c = c;
        pm = c.getPackageManager();
        launcher = c.getSystemService(LauncherApps.class);
        ResolveInfo r = pm.resolveActivity(new Intent(Settings.ACTION_SETTINGS), 0);
        settingsApp = r == null ? "com.android.settings" : r.activityInfo.packageName;
    }

    /** Every icon in the app drawer, but for this app's own. */
    List<Item> apps() {
        List<Item> l = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            ActivityInfo a = r.activityInfo;
            if (a.packageName.equals(c.getPackageName())) continue;
            l.add(new Item(Kind.APP, String.valueOf(r.loadLabel(pm)).trim(), "", a.packageName, a.name, "", "", ""));
        }
        return l;
    }

    /** The screens and the fixed long-press options of one app. */
    List<Item> read(String pkg) {
        List<Item> l = new ArrayList<>();
        PackageInfo info;
        Resources res;
        try {
            info = pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES | PackageManager.GET_META_DATA);
            res = pm.getResourcesForApplication(info.applicationInfo);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return l; // Gone, or too big for Android to hand over.
        }
        if (info.activities == null || !info.applicationInfo.enabled) return l;
        String app = label(res, info.applicationInfo.labelRes, info.applicationInfo.nonLocalizedLabel, pkg);
        Set<String> icons = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg), PackageManager.GET_META_DATA)) {
            icons.add(r.activityInfo.name);
            shortcuts(r.activityInfo, res, app, l);
        }
        boolean settings = pkg.equals(settingsApp);
        for (ActivityInfo a : info.activities) {
            if (icons.contains(a.name) || !opens(a)) continue;
            String fromClass = Text.fromClass(a.name);
            String own = label(res, a.labelRes, a.nonLocalizedLabel, "");
            boolean named = !own.isEmpty() && !own.equals(app);
            if (settings && !named) continue; // Internal steps of Settings that nobody would look for.
            String title = named ? own : fromClass;
            String sub = settings ? "" : named && !own.equalsIgnoreCase(fromClass) ? app + " · " + fromClass : app;
            l.add(new Item(settings ? Kind.SETTING : Kind.SCREEN, title, sub, pkg, a.name, "", "", settings ? fromClass : ""));
        }
        return l;
    }

    /** Whether another app may open this screen. */
    private boolean opens(ActivityInfo a) {
        return a.exported && a.enabled && (a.permission == null || a.permission.isEmpty()
                || c.checkSelfPermission(a.permission) == PackageManager.PERMISSION_GRANTED);
    }

    private static String label(Resources res, int id, CharSequence plain, String other) {
        if (plain != null) return plain.toString().trim();
        if (id != 0) {
            try {
                String s = res.getText(id).toString().replaceAll("\\s+", " ").trim();
                if (!s.isEmpty()) return s;
            } catch (RuntimeException ignored) {
                // Its name is missing in this language or was stripped out.
            }
        }
        return other;
    }

    /** Long-press options that an app declares up front. They can be read without being the home app. */
    private void shortcuts(ActivityInfo a, Resources res, String app, List<Item> l) {
        try (XmlResourceParser x = a.loadXmlMetaData(pm, "android.app.shortcuts")) {
            if (x != null) shortcuts(x, res, a.packageName, app, l);
        } catch (IOException | XmlPullParserException | RuntimeException ignored) {
            // A file this app can't read: the app's other results still count.
        }
    }

    void shortcuts(XmlPullParser x, Resources res, String pkg, String app, List<Item> l) throws IOException, XmlPullParserException {
        AttributeSet s = Xml.asAttributeSet(x);
        String id = null;
        String title = null;
        boolean on = false;
        List<Intent> intents = new ArrayList<>();
        for (int t; (t = x.next()) != XmlPullParser.END_DOCUMENT; ) {
            String tag = x.getName();
            if (t == XmlPullParser.START_TAG && "shortcut".equals(tag)) {
                id = text(res, s, android.R.attr.shortcutId);
                title = text(res, s, android.R.attr.shortcutShortLabel);
                if (title == null || title.isEmpty()) title = text(res, s, android.R.attr.shortcutLongLabel);
                on = flag(res, s, android.R.attr.enabled);
                intents.clear();
            } else if (t == XmlPullParser.START_TAG && "intent".equals(tag) && id != null) {
                intents.add(Intent.parseIntent(res, x, s));
            } else if (t == XmlPullParser.END_TAG && "shortcut".equals(tag)) {
                if (on && id != null && title != null && !title.isEmpty() && startable(intents)) {
                    StringBuilder b = new StringBuilder();
                    for (Intent i : intents) b.append(b.length() == 0 ? "" : "\n").append(i.toUri(Intent.URI_INTENT_SCHEME));
                    l.add(new Item(Kind.SHORTCUT, title, app, pkg, "", id, b.toString(), ""));
                }
                id = null;
            }
        }
    }

    private boolean startable(List<Intent> intents) {
        if (intents.isEmpty()) return false;
        for (Intent i : intents) {
            ResolveInfo r = pm.resolveActivity(i, 0);
            if (r == null || !opens(r.activityInfo) || r.activityInfo.packageName.equals(c.getPackageName())) return false;
        }
        return true;
    }

    private static String text(Resources res, AttributeSet s, int attr) {
        TypedArray t = res.obtainAttributes(s, new int[]{attr});
        try {
            CharSequence v = t.getText(0);
            return v == null ? null : v.toString().trim();
        } finally {
            t.recycle();
        }
    }

    private static boolean flag(Resources res, AttributeSet s, int attr) {
        TypedArray t = res.obtainAttributes(s, new int[]{attr});
        try {
            return t.getBoolean(0, true);
        } finally {
            t.recycle();
        }
    }

    /** True while the user has made this app the phone's assistant. */
    boolean seesAllShortcuts() {
        try {
            return launcher.hasShortcutHostPermission();
        } catch (IllegalStateException e) {
            return false; // The phone is still locked after a restart.
        }
    }

    /** Every long-press option of every app, also those an app makes as it goes. */
    List<Item> allShortcuts() {
        List<Item> l = new ArrayList<>();
        for (int which : new int[]{LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC, LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST}) {
            try {
                List<ShortcutInfo> found = launcher.getShortcuts(new LauncherApps.ShortcutQuery().setQueryFlags(which), Process.myUserHandle());
                if (found == null) continue;
                for (ShortcutInfo s : found) {
                    CharSequence name = s.getShortLabel() != null && s.getShortLabel().length() > 0 ? s.getShortLabel() : s.getLongLabel();
                    if (name == null || !s.isEnabled() || s.getPackage().equals(c.getPackageName())) continue;
                    l.add(new Item(Kind.SHORTCUT, name.toString(), appName(s.getPackage()), s.getPackage(), "", s.getId(), "", ""));
                }
            } catch (RuntimeException ignored) {
                // No longer the assistant, or the phone is locked. The fixed options are still there.
            }
        }
        return l;
    }

    private String appName(String pkg) {
        try {
            ApplicationInfo a = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(a));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    /** The well-known settings, as far as this phone has them, with the names people use for them. */
    List<Item> settings() {
        List<Item> l = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("settings.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] p = line.split("\\|", -1);
                if (line.startsWith("#") || p.length < 4) continue;
                ResolveInfo i = pm.resolveActivity(new Intent(p[1]), 0);
                if (i == null || !opens(i.activityInfo)) continue;
                boolean developer = p[3].endsWith("developer options") && !p[2].isEmpty();
                l.add(new Item(Kind.SETTING, p[0], developer ? "Developer options" : "", i.activityInfo.packageName, i.activityInfo.name, p[2], p[1], p[3]));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return l;
    }
}
