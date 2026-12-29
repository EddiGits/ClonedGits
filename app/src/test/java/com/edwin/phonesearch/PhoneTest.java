package com.edwin.phonesearch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.provider.Settings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.io.InputStream;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads a made-up phone, and checks what each kind of result opens. */
@RunWith(RobolectricTestRunner.class)
public class PhoneTest {
    private App app;

    @Before
    public void start() {
        app = Phone.app();
        Phone.fill();
        app.index.refresh();
        Phone.settle();
    }

    private Map<Kind, List<Item>> find(String typed) {
        return Search.find(app.index.lists(), EnumSet.allOf(Kind.class), new HashMap<>(), typed);
    }

    private Item first(Kind k, String typed) {
        List<Item> l = find(typed).get(k);
        assertNotNull("no " + k + " for " + typed + ": " + find(typed).keySet(), l);
        return l.get(0);
    }

    private Intent opened(Item i) {
        assertTrue(Opener.open(app, i));
        Intent n = shadowOf(app).getNextStartedActivity();
        assertNotNull(n);
        assertTrue((n.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        return n;
    }

    @Test
    public void allOfThePhoneIsRead() {
        assertTrue(app.index.ready());
        assertEquals("Example Chat", first(Kind.APP, "example").title);
        assertFalse(find("phone search").containsKey(Kind.APP));
    }

    @Test
    public void onlyScreensThatOpenAreListed() {
        assertEquals("Camera", first(Kind.SCREEN, "chat camera").title);
        assertEquals("Example Chat", first(Kind.SCREEN, "chat camera").sub);
        assertEquals("Compose", first(Kind.SCREEN, "compose").title);
        assertEquals("Qr Scanner", first(Kind.SCREEN, "qr").title);
        assertFalse(find("secret").containsKey(Kind.SCREEN));
        assertFalse(find("admin panel").containsKey(Kind.SCREEN));
    }

    @Test
    public void settingsHaveTheirOwnCard() {
        assertEquals("[Wi-Fi, Wi-Fi scan throttling, Wireless debugging]", titles(find("wifi").get(Kind.SETTING)));
        assertEquals("Media", first(Kind.SETTING, "media controls").title);
        assertFalse(find("nfc").containsKey(Kind.SETTING));
        assertFalse(find("helper").containsKey(Kind.SETTING));
        assertFalse(find("media controls").containsKey(Kind.SCREEN));
        assertEquals("Developer options", first(Kind.SETTING, "wireless debugging").sub);
    }

    @Test
    public void appsAndScreensOpen() {
        Intent n = opened(first(Kind.APP, "notes"));
        assertEquals(new ComponentName("com.example.notes", "com.example.notes.Main"), n.getComponent());
        assertTrue(n.hasCategory(Intent.CATEGORY_LAUNCHER));
        assertEquals(new ComponentName(Phone.CHAT, Phone.CHAT + ".Compose"), opened(first(Kind.SCREEN, "compose")).getComponent());
        assertEquals("[Compose, Notes]", titles(app.kept.recent()));
    }

    private static String titles(List<Item> l) {
        List<String> s = new ArrayList<>();
        for (Item i : l) s.add(i.title);
        return s.toString();
    }

    @Test
    public void wirelessDebuggingOpensAtItsRow() {
        Intent n = opened(first(Kind.SETTING, "wireless debugging"));
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, n.getAction());
        assertEquals("toggle_adb_wireless", n.getStringExtra(":settings:fragment_args_key"));
        assertEquals("toggle_adb_wireless", n.getBundleExtra(":settings:show_fragment_args").getString(":settings:fragment_args_key"));
    }

    @Test
    public void sumsAreCopied() {
        assertTrue(Opener.open(app, first(Kind.SUM, "25*4")));
        assertEquals("100", app.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText());
        assertTrue(app.kept.recent().isEmpty());
    }

    @Test
    public void contactsOnlyFillInTheNumber() {
        Item i = new Item(Kind.CONTACT, "Amma", "+1 555 · Mobile", "", "content://com.android.contacts/data/7", "+1 555", "content://com.android.contacts/contacts/lookup/k/3", "");
        Intent n = opened(i);
        assertEquals(Intent.ACTION_DIAL, n.getAction());
        assertEquals("+1 555", n.getData().getSchemeSpecificPart());
        assertEquals(Intent.ACTION_SENDTO, Opener.message(i).getAction());
        assertNull(Opener.message(i).getExtras());
    }

    @Test
    public void onlyWebLinksOpen() {
        assertEquals("https://claude.ai/code", opened(first(Kind.CODE, "claude code")).getDataString());
        assertFalse(Opener.open(app, new Item(Kind.LINK, "x", "", "", "", "", "file:///data/x", "")));
        assertFalse(Opener.open(app, new Item(Kind.LINK, "x", "", "", "", "", "intent://x#Intent;end", "")));
    }

    /** A real app file with its own names, so that its long-press options are read as on a phone. */
    private List<Item> shortcuts() throws Exception {
        File apk = File.createTempFile("other", ".apk");
        try (InputStream in = PhoneTest.class.getResourceAsStream("/other-app.apk")) {
            java.nio.file.Files.copy(in, apk.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        AssetManager assets = AssetManager.class.getDeclaredConstructor().newInstance();
        AssetManager.class.getDeclaredMethod("addAssetPath", String.class).invoke(assets, apk.getPath());
        Resources res = new Resources(assets, app.getResources().getDisplayMetrics(), app.getResources().getConfiguration());
        List<Item> l = new ArrayList<>();
        try (XmlResourceParser x = res.getXml(res.getIdentifier("shortcuts", "xml", Phone.CHAT))) {
            new AppReader(app).shortcuts(x, res, Phone.CHAT, "Example Chat", l);
        }
        return l;
    }

    @Test
    public void fixedLongPressOptionsAreReadAndOpen() throws Exception {
        List<Item> l = shortcuts();
        // The one that is off and the one whose screen is closed to other apps stay away.
        assertEquals("[New chat, Start a voice chat now]", titles(l));
        assertTrue(Opener.open(app, l.get(0)));
        List<Intent> all = new ArrayList<>();
        for (Intent n; (n = shadowOf(app).getNextStartedActivity()) != null; ) all.add(n);
        assertEquals(2, all.size());
        Intent last = all.get(0).getAction().equals("com.example.NEW") ? all.get(0) : all.get(1);
        assertEquals(Phone.CHAT + ".Compose", last.getComponent().getClassName());
        assertEquals("example://new", last.getDataString());
        assertEquals("shortcut", last.getStringExtra("from"));
        Item kept = Item.fromJson(l.get(0).toJson());
        assertEquals(l.get(0).key(), kept.key());
        assertEquals(l.get(0).data, kept.data);
    }

    @Test
    public void aLongPressOptionCannotReachIntoThisApp() {
        String own = new Intent(Intent.ACTION_VIEW).setClass(app, OpenActivity.class).toUri(Intent.URI_INTENT_SCHEME);
        assertFalse(Opener.open(app, new Item(Kind.SHORTCUT, "x", "", Phone.CHAT, "", "x", own, "")));
        assertNull(shadowOf(app).getNextStartedActivity());
        assertNotNull(ShadowToast.getLatestToast());
    }

    @Test
    public void aHomeScreenIconOpensTheSameThing() {
        Item i = first(Kind.SCREEN, "qr");
        ShortcutInfo s = Pins.info(app, i);
        assertEquals("Qr Scanner", s.getShortLabel());
        Robolectric.buildActivity(OpenActivity.class, s.getIntent()).create();
        assertEquals("com.example.camera.QrScannerActivity", shadowOf(app).getNextStartedActivity().getComponent().getClassName());
        assertFalse(Pins.info(app, first(Kind.APP, "notes")).getId().equals(s.getId()));
        assertEquals(Pins.info(app, i).getId(), s.getId());
    }

    @Test
    public void aRemovedAppSaysSo() {
        Item gone = new Item(Kind.APP, "Gone", "", "com.gone", "com.gone.Main", "", "", "");
        shadowOf(app).checkActivities(true);
        assertFalse(Opener.open(app, gone));
        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("Gone can't be opened"));
    }

    @Test
    public void newAppsAppearAndRemovedOnesGo() {
        Phone.app("com.example.maps", "Maps", 0xFF00AA00, Phone.screen("com.example.maps", "com.example.maps.Main", "Maps", true),
                Phone.screen("com.example.maps", "com.example.maps.OfflineRegionActivity", "Maps", true));
        Phone.pm().clearIntentFilterForActivity(new ComponentName("com.example.notes", "com.example.notes.Main"));
        Phone.pm().removePackage("com.example.notes");
        app.index.refresh();
        Phone.settle();
        assertEquals("Offline Region", first(Kind.SCREEN, "offline").title);
        assertFalse(find("notes").containsKey(Kind.APP));
    }

    @Test
    public void whatWasReadIsKeptForNextTime() {
        Index again = new Index(app);
        // Same version, so its screens must come from the file: the phone now has none for it.
        PackageInfo p = Phone.pm().getInternalMutablePackageInfo("com.example.camera");
        p.activities = null;
        again.refresh();
        Phone.settle();
        assertTrue(again.ready());
        List<Item> l = Search.find(again.lists(), EnumSet.allOf(Kind.class), new HashMap<>(), "qr").get(Kind.SCREEN);
        assertEquals("[Qr Scanner]", titles(l));
    }

    @Test
    public void nothingPrivateIsAskedForAtFirst() throws Exception {
        assertFalse(app.prefs.works(Kind.CONTACT));
        assertFalse(app.prefs.works(Kind.FILE));
        PackageInfo own = app.getPackageManager().getPackageInfo(app.getPackageName(), PackageManager.GET_PERMISSIONS);
        for (String s : own.requestedPermissions) assertFalse("no way out for data", s.equals("android.permission.INTERNET"));
    }

    @Test
    public void fileTypesComeFromTheNameWhenAndroidDoesNotKnow() {
        assertEquals("application/vnd.android.package-archive", Files.type("App.APK", "application/octet-stream"));
        assertEquals("application/pdf", Files.type("a", "application/pdf"));
        assertEquals("*/*", Files.type("noend", null));
    }
}
