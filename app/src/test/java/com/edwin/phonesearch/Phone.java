package com.edwin.phonesearch;

import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;

import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.concurrent.TimeUnit;

/** A made-up phone with a few apps on it. */
final class Phone {
    static final String CHAT = "com.example.chat";
    static final String SETTINGS = "com.android.settings";

    private Phone() {}

    static ShadowPackageManager pm() {
        return shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
    }

    static ActivityInfo screen(String pkg, String cls, String label, boolean exported) {
        ActivityInfo a = new ActivityInfo();
        a.packageName = pkg;
        a.name = cls;
        a.nonLocalizedLabel = label;
        a.exported = exported;
        a.enabled = true;
        a.applicationInfo = new ApplicationInfo();
        a.applicationInfo.packageName = pkg;
        return a;
    }

    /** The first screen is the one with the icon. */
    static void app(String pkg, String name, int color, ActivityInfo... screens) {
        PackageInfo p = new PackageInfo();
        p.packageName = pkg;
        p.lastUpdateTime = 1;
        p.applicationInfo = new ApplicationInfo();
        p.applicationInfo.packageName = pkg;
        p.applicationInfo.nonLocalizedLabel = name;
        p.applicationInfo.enabled = true;
        p.applicationInfo.flags = ApplicationInfo.FLAG_INSTALLED;
        for (ActivityInfo a : screens) a.applicationInfo = p.applicationInfo;
        pm().installPackage(p);
        for (ActivityInfo a : screens) {
            pm().addActivityIfNotPresent(new ComponentName(pkg, a.name));
            pm().addOrUpdateActivity(a);
        }
        GradientDrawable round = new GradientDrawable();
        round.setColor(color);
        round.setShape(GradientDrawable.OVAL);
        pm().setApplicationIcon(pkg, round);
        ComponentName main = new ComponentName(pkg, screens[0].name);
        pm().addActivityIcon(main, round);
        filter(main, Intent.ACTION_MAIN, Intent.CATEGORY_LAUNCHER);
    }

    static void filter(ComponentName c, String action, String... categories) {
        IntentFilter f = new IntentFilter(action);
        f.addCategory(Intent.CATEGORY_DEFAULT);
        for (String x : categories) f.addCategory(x);
        pm().addIntentFilterForActivity(c, f);
    }

    static void fill() {
        ActivityInfo guarded = screen(CHAT, CHAT + ".Admin", "Admin panel", true);
        guarded.permission = "com.example.chat.ADMIN";
        app(CHAT, "Example Chat", 0xFF25A366, screen(CHAT, CHAT + ".Main", "Example Chat", true),
                screen(CHAT, CHAT + ".Compose", "Example Chat", true), screen(CHAT, CHAT + ".CameraActivity", "Camera", true),
                screen(CHAT, CHAT + ".Secret", "Secret page", false), guarded);
        app("com.example.camera", "Camera", 0xFF5C6BC0, screen("com.example.camera", "com.example.camera.Main", "Camera", true),
                screen("com.example.camera", "com.example.camera.QrScannerActivity", "Camera", true),
                screen("com.example.camera", "com.example.camera.PanoramaActivity", "Camera", true),
                screen("com.example.camera", "com.example.camera.ProVideoActivity", "Camera", true),
                screen("com.example.camera", "com.example.camera.SlowMotionActivity", "Camera", true));
        app("com.example.notes", "Notes", 0xFFF9A825, screen("com.example.notes", "com.example.notes.Main", "Notes", true));
        app(SETTINGS, "Settings", 0xFF607D8B, screen(SETTINGS, SETTINGS + ".Settings", "Settings", true),
                screen(SETTINGS, SETTINGS + ".Settings$DevelopmentSettingsActivity", "Developer options", true),
                screen(SETTINGS, SETTINGS + ".Settings$WifiSettingsActivity", "Wi\u2011Fi", true),
                screen(SETTINGS, SETTINGS + ".Settings$MediaControlsSettingsActivity", "Media", true),
                screen(SETTINGS, SETTINGS + ".Settings$NfcSettingsActivity", "NFC", false),
                screen(SETTINGS, SETTINGS + ".HelperActivity", null, true));
        filter(new ComponentName(SETTINGS, SETTINGS + ".Settings"), Settings.ACTION_SETTINGS);
        filter(new ComponentName(SETTINGS, SETTINGS + ".Settings$DevelopmentSettingsActivity"), Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        filter(new ComponentName(SETTINGS, SETTINGS + ".Settings$WifiSettingsActivity"), Settings.ACTION_WIFI_SETTINGS);
        filter(new ComponentName(SETTINGS, SETTINGS + ".Settings$NfcSettingsActivity"), Settings.ACTION_NFC_SETTINGS);
    }

    static App app() {
        return (App) RuntimeEnvironment.getApplication();
    }

    /** Waits for the app's own threads, then lets the screen catch up. */
    static void settle() {
        try {
            for (int i = 0; i < 3; i++) {
                app().reader.submit(() -> {}).get(30, TimeUnit.SECONDS);
                shadowOf(android.os.Looper.getMainLooper()).idle();
                app().searcher.submit(() -> {}).get(30, TimeUnit.SECONDS);
                shadowOf(android.os.Looper.getMainLooper()).idle();
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
