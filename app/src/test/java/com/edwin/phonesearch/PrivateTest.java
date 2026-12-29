package com.edwin.phonesearch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.ProviderInfo;
import android.content.pm.ShortcutInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.UserHandle;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowLauncherApps;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;

/** Contacts, files and the assistant's view of long-press options, with stand-ins for Android's own lists. */
@RunWith(RobolectricTestRunner.class)
public class PrivateTest {
    private App app;

    /** Files in a real database, so that the question asked of Android is checked as well. */
    public static class FileList extends Empty {
        private final SQLiteDatabase db = SQLiteDatabase.create(null);

        @Override
        public boolean onCreate() {
            db.execSQL("CREATE TABLE f(_id INTEGER, _display_name TEXT, relative_path TEXT, mime_type TEXT, _size INTEGER, date_modified INTEGER, volume_name TEXT)");
            db.execSQL("INSERT INTO f VALUES(1,'Rent 100% paid.pdf','Documents/','application/pdf',2048,100,'external_primary')");
            db.execSQL("INSERT INTO f VALUES(2,'Rent 1000 paid.pdf','Documents/','application/pdf',2048,200,'external_primary')");
            db.execSQL("INSERT INTO f VALUES(3,'Rent','Documents/',NULL,NULL,300,'external_primary')");
            db.execSQL("INSERT INTO f VALUES(4,'app-1.0.apk','Download/','application/octet-stream',9,50,'external_primary')");
            return true;
        }

        @Override
        public Cursor query(Uri u, String[] p, Bundle q, CancellationSignal c) {
            return db.query("f", p, q.getString(ContentResolver.QUERY_ARG_SQL_SELECTION), q.getStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS), null, null, q.getString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER));
        }
    }

    public static class People extends Empty {
        @Override
        public Cursor query(Uri u, String[] p, String where, String[] args, String sort) {
            MatrixCursor m = new MatrixCursor(p);
            if (args != null) {
                m.addRow(new Object[]{77L, 5L});
            } else {
                m.addRow(new Object[]{5L, "k5", "Amma", "+1 555 0100 200", 2, null});
                m.addRow(new Object[]{5L, "k5", "Amma", "+15550100200", 2, null});
                m.addRow(new Object[]{6L, "k6", "Arun Office", "044 123", 3, null});
                m.addRow(new Object[]{7L, "k7", null, "1", 3, null});
            }
            return m;
        }
    }

    public static class Empty extends ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public Cursor query(Uri u, String[] p, String w, String[] a, String s) { return null; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String w, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
    }

    private static void provide(Class<? extends ContentProvider> c, String authority) {
        ProviderInfo i = new ProviderInfo();
        i.authority = authority;
        Robolectric.buildContentProvider(c).create(i);
    }

    @Before
    public void start() {
        app = Phone.app();
        Phone.fill();
    }

    private static String titles(List<Item> l) {
        StringBuilder b = new StringBuilder();
        for (Item i : l) b.append('[').append(i.title).append(']');
        return b.toString();
    }

    @Test
    public void filesAreFoundByAnyPartOfTheirName() {
        provide(FileList.class, "media");
        List<Item> l = Files.find(app, "paid RENT", 60);
        assertEquals("newest first, no folder", "[Rent 1000 paid.pdf][Rent 100% paid.pdf]", titles(l));
        assertTrue(l.get(0).sub, l.get(0).sub.startsWith("Documents · "));
        assertEquals("[Rent 100% paid.pdf]", titles(Files.find(app, "100%", 60)));
        assertEquals("", titles(Files.find(app, "r_nt", 60)));
        assertEquals("", titles(Files.find(app, "r", 60)));
        assertEquals("[Rent 1000 paid.pdf]", titles(Files.find(app, "rent", 1)));
        Item apk = Files.find(app, "app-1", 60).get(0);
        assertEquals("application/vnd.android.package-archive", apk.id);
        assertTrue(Opener.open(app, apk));
        Intent n = shadowOf(app).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, n.getAction());
        assertEquals("content://media/external_primary/file/4", n.getDataString());
        assertTrue((n.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void contactsAreReadOnceEach() {
        provide(People.class, "com.android.contacts");
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS);
        app.prefs.set(Kind.CONTACT, true);
        app.index.refresh();
        Phone.settle();
        List<Item> l = Search.find(app.index.lists(), EnumSet.allOf(Kind.class), new HashMap<>(), "amma").get(Kind.CONTACT);
        assertEquals("[Amma]", titles(l));
        assertEquals("content://com.android.contacts/data/77", l.get(0).cls);
        assertEquals("[Arun Office]", titles(Search.find(app.index.lists(), EnumSet.allOf(Kind.class), new HashMap<>(), "arun").get(Kind.CONTACT)));
        assertEquals("[Amma]", titles(Search.find(app.index.lists(), EnumSet.allOf(Kind.class), new HashMap<>(), "0100").get(Kind.CONTACT)));
        app.prefs.set(Kind.CONTACT, false);
        app.index.refresh();
        Phone.settle();
        assertTrue(app.index.lists().get(Kind.CONTACT).isEmpty());
    }

    /** Android hands the assistant the options of all apps at once; the simulator can't. It can't start them either. */
    @Implements(LauncherApps.class)
    public static class Assistant extends ShadowLauncherApps {
        static final List<ShortcutInfo> made = new ArrayList<>();
        static String started;

        @Implementation
        protected boolean hasShortcutHostPermission() {
            return true;
        }

        @Implementation
        protected List<ShortcutInfo> getShortcuts(LauncherApps.ShortcutQuery q, UserHandle u) {
            return made;
        }

        @Implementation
        protected void startShortcut(String pkg, String id, Rect r, Bundle b, UserHandle u) {
            started = pkg + " " + id;
        }
    }

    @Test
    @Config(shadows = Assistant.class)
    public void asTheAssistantItSeesOptionsThatAppsMakeAsTheyGo() {
        Assistant.made.add(new ShortcutInfo.Builder(new ContextWrapper(app) {
            @Override
            public String getPackageName() {
                return Phone.CHAT;
            }
        }, "recent1").setShortLabel("Family group").setIntent(new Intent("x")).build());
        app.index.refresh();
        Phone.settle();
        assertTrue(app.index.seesAllShortcuts);
        List<Item> l = Search.find(app.index.lists(), EnumSet.allOf(Kind.class), new HashMap<>(), "family").get(Kind.SHORTCUT);
        assertEquals("[Family group]", titles(l));
        assertEquals("Example Chat", l.get(0).sub);
        assertTrue(Opener.open(app, l.get(0)));
        assertEquals(Phone.CHAT + " recent1", Assistant.started);
    }

    /** Android's own reader of the assistant file, which it hides from apps, has to accept ours. */
    @Test
    public void androidAcceptsItAsAnAssistant() throws Exception {
        android.content.pm.PackageManager pm = app.getPackageManager();
        android.content.pm.ServiceInfo info = pm.getServiceInfo(new android.content.ComponentName(app, AssistService.class), android.content.pm.PackageManager.GET_META_DATA);
        Class<?> reader = Class.forName("android.service.voice.VoiceInteractionServiceInfo");
        Object read = reader.getConstructor(android.content.pm.PackageManager.class, android.content.pm.ServiceInfo.class).newInstance(pm, info);
        assertEquals(null, reader.getMethod("getParseError").invoke(read));
        assertEquals(true, reader.getMethod("getSupportsAssist").invoke(read));
        assertEquals(AssistSessionService.class.getName(), reader.getMethod("getSessionService").invoke(read));
        assertEquals(NoSpeechService.class.getName(), reader.getMethod("getRecognitionService").invoke(read));
    }
}
