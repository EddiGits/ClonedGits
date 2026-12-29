package com.edwin.phonesearch;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.JsonReader;
import android.util.JsonWriter;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Everything that can be found except files. Reading each app's screens takes a while the first time,
 * so apps come first and the rest is added as it is read. What was read is kept, and an app is read
 * again only when it was updated.
 */
final class Index {
    interface Listener {
        void indexChanged();
    }

    /** What was read from one app, and which version of it. */
    private static final class Pack {
        final long updated;
        final List<Item> items;

        Pack(long updated, List<Item> items) {
            this.updated = updated;
            this.items = items;
        }
    }

    private final App app;
    private final AtomicFile file;
    private final AtomicBoolean waiting = new AtomicBoolean();
    private Map<String, Pack> packs;

    private volatile Map<Kind, List<Entry>> lists = Collections.emptyMap();
    /** Apps read and apps there are. Equal once all is read. */
    volatile int done;
    volatile int total = 1;
    volatile boolean seesAllShortcuts;
    Listener listener;

    Index(App app) {
        this.app = app;
        file = new AtomicFile(new File(app.getFilesDir(), "index.json"));
    }

    Map<Kind, List<Entry>> lists() {
        return lists;
    }

    boolean ready() {
        return done >= total;
    }

    /** Looks for what is new. Cheap when nothing is. */
    void refresh() {
        if (!waiting.compareAndSet(false, true)) return;
        app.reader.execute(() -> {
            waiting.set(false);
            try {
                read();
            } catch (RuntimeException e) {
                Log.e("PhoneSearch", "Reading the phone stopped", e);
                done = total;
                changed();
            }
        });
    }

    private void read() {
        AppReader reader = new AppReader(app);
        if (packs == null) packs = load();

        List<Item> apps = reader.apps();
        put(Kind.APP, apps);
        List<Item> settings = reader.settings();
        if (packs.isEmpty()) put(Kind.SETTING, settings);
        Map<Kind, List<Item>> links = new EnumMap<>(Kind.class);
        for (Kind k : Kind.values()) if (k.isLink()) links.put(k, new ArrayList<>());
        for (Item i : app.links.items()) links.get(i.kind).add(i);
        for (Map.Entry<Kind, List<Item>> e : links.entrySet()) put(e.getKey(), e.getValue());
        put(Kind.CONTACT, app.prefs.works(Kind.CONTACT) ? Contacts.read(app) : new ArrayList<>());
        seesAllShortcuts = reader.seesAllShortcuts();
        List<Item> live = seesAllShortcuts ? reader.allShortcuts() : null;

        Set<String> withIcon = new HashSet<>();
        for (Item i : apps) withIcon.add(i.pkg);
        List<PackageInfo> installed = new ArrayList<>(app.getPackageManager().getInstalledPackages(0));
        installed.removeIf(p -> p.packageName.equals(app.getPackageName()));
        // Apps with an icon first: they are what people look for.
        installed.sort((a, b) -> Boolean.compare(withIcon.contains(b.packageName), withIcon.contains(a.packageName)));
        Set<String> names = new HashSet<>();
        for (PackageInfo p : installed) names.add(p.packageName);
        boolean changed = packs.keySet().retainAll(names);
        List<PackageInfo> toRead = new ArrayList<>();
        for (PackageInfo p : installed) {
            Pack known = packs.get(p.packageName);
            if (known == null || known.updated != stamp(p)) toRead.add(p);
        }
        total = installed.size();
        done = total - toRead.size();
        publish(settings, live, withIcon);
        long last = SystemClock.uptimeMillis();
        for (PackageInfo p : toRead) {
            packs.put(p.packageName, new Pack(stamp(p), reader.read(p.packageName)));
            changed = true;
            done++;
            if (done < total && SystemClock.uptimeMillis() - last > 700) {
                publish(settings, live, withIcon);
                last = SystemClock.uptimeMillis();
            }
        }
        if (!toRead.isEmpty()) publish(settings, live, withIcon);
        if (changed) save();
    }

    private static long stamp(PackageInfo p) {
        ApplicationInfo a = p.applicationInfo;
        return p.lastUpdateTime * 2 + (a != null && a.enabled ? 1 : 0);
    }

    private void publish(List<Item> settings, List<Item> live, Set<String> withIcon) {
        List<Item> screens = new ArrayList<>();
        List<Item> hidden = new ArrayList<>();
        List<Item> shortcuts = new ArrayList<>();
        List<Item> allSettings = new ArrayList<>(settings);
        Set<String> listed = new HashSet<>();
        for (Item i : settings) if (i.id.isEmpty()) listed.add(i.cls);
        for (Map.Entry<String, Pack> e : packs.entrySet()) {
            for (Item i : e.getValue().items) {
                if (i.kind == Kind.SCREEN) (withIcon.contains(i.pkg) ? screens : hidden).add(i);
                else if (i.kind == Kind.SHORTCUT) shortcuts.add(i);
                else if (i.kind == Kind.SETTING && listed.add(i.cls)) allSettings.add(i);
            }
        }
        screens.addAll(hidden);
        if (live != null) {
            // A fixed option keeps the entry with its intents, for when this app is no longer the assistant.
            Set<String> known = new HashSet<>();
            for (Item i : shortcuts) known.add(i.key());
            for (Item i : live) if (known.add(i.key())) shortcuts.add(i);
        }
        put(Kind.SETTING, allSettings);
        put(Kind.SHORTCUT, shortcuts);
        put(Kind.SCREEN, screens);
        changed();
    }

    private void put(Kind k, List<Item> items) {
        List<Entry> l = new ArrayList<>(items.size());
        for (Item i : items) l.add(new Entry(i));
        Map<Kind, List<Entry>> m = new EnumMap<>(Kind.class);
        m.putAll(lists);
        m.put(k, l);
        lists = m;
    }

    private void changed() {
        app.main.post(() -> {
            if (listener != null) listener.indexChanged();
        });
    }

    /** Names come in the phone's language, so another language means reading again. */
    private String version() {
        return "1 " + Build.VERSION.SDK_INT + " " + app.getResources().getConfiguration().getLocales().toLanguageTags();
    }

    private Map<String, Pack> load() {
        Map<String, Pack> m = new HashMap<>();
        try (JsonReader r = new JsonReader(new InputStreamReader(file.openRead(), StandardCharsets.UTF_8))) {
            r.beginArray();
            if (!r.nextString().equals(version())) return m;
            while (r.hasNext()) {
                r.beginArray();
                String pkg = r.nextString();
                long updated = r.nextLong();
                List<Item> l = new ArrayList<>();
                while (r.hasNext()) {
                    l.add(new Item(Kind.valueOf(r.nextString()), r.nextString(), r.nextString(), pkg, r.nextString(), r.nextString(), r.nextString(), r.nextString()));
                }
                r.endArray();
                m.put(pkg, new Pack(updated, l));
            }
        } catch (IOException | RuntimeException e) {
            return new HashMap<>(); // None yet, or cut short: read everything again.
        }
        return m;
    }

    private void save() {
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            JsonWriter w = new JsonWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
            w.beginArray().value(version());
            for (Map.Entry<String, Pack> e : packs.entrySet()) {
                w.beginArray().value(e.getKey()).value(e.getValue().updated);
                for (Item i : e.getValue().items) {
                    w.value(i.kind.name()).value(i.title).value(i.sub).value(i.cls).value(i.id).value(i.data).value(i.words);
                }
                w.endArray();
            }
            w.endArray().flush();
            file.finishWrite(out);
        } catch (IOException e) {
            if (out != null) file.failWrite(out);
        }
    }
}
