package com.edwin.phonesearch;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

/** Opens a result. Nothing here calls anyone, sends anything or changes a setting by itself. */
final class Opener {
    private static final String ROW = ":settings:fragment_args_key";
    private static final String ARGS = ":settings:show_fragment_args";

    private Opener() {}

    /** Opens the item and says so on screen if that fails. */
    static boolean open(Context c, Item i) {
        try {
            if (i.kind == Kind.SUM) {
                c.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Sum", i.data));
                Toast.makeText(c, "Copied " + i.data, Toast.LENGTH_SHORT).show();
                return true;
            }
            if (i.kind == Kind.SHORTCUT) shortcut(c, i);
            else if (i.kind == Kind.WEB) web(c, i.data);
            else c.startActivity(intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            App.of(c).kept.opened(i);
            return true;
        } catch (RuntimeException e) {
            Log.w("PhoneSearch", "Couldn't open " + i.kind, e);
            Toast.makeText(c, i.kind == Kind.FILE ? "No app on this phone opens this file."
                    : i.title + " can't be opened. Its app may have changed or been removed.", Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** What a tap starts, for all but long-press options and web searches. */
    static Intent intent(Item i) {
        switch (i.kind) {
            case APP:
                return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(i.pkg, i.cls))
                        .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            case SCREEN:
                return new Intent(Intent.ACTION_VIEW).setComponent(new ComponentName(i.pkg, i.cls));
            case SETTING:
                Intent s = i.data.isEmpty() ? new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(i.pkg, i.cls)) : new Intent(i.data);
                if (!i.id.isEmpty()) {
                    // The phone's Settings app scrolls to this row and lights it up. One that doesn't know it just opens.
                    Bundle b = new Bundle();
                    b.putString(ROW, i.id);
                    s.putExtra(ROW, i.id).putExtra(ARGS, b);
                    // Without this an already open Settings page comes back as it was.
                    s.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
                }
                return s;
            case CONTACT:
                return call(i);
            case FILE:
                return new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(i.data), i.id).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            default:
                if (!i.data.startsWith("https://")) throw new IllegalArgumentException("Not a web address");
                return new Intent(Intent.ACTION_VIEW, Uri.parse(i.data)).addCategory(Intent.CATEGORY_BROWSABLE);
        }
    }

    private static void shortcut(Context c, Item i) {
        LauncherApps l = c.getSystemService(LauncherApps.class);
        if (l.hasShortcutHostPermission()) {
            try {
                l.startShortcut(i.pkg, i.id, null, null, Process.myUserHandle());
                return;
            } catch (RuntimeException e) {
                if (i.data.isEmpty()) throw e; // Otherwise its own intents may still do it.
            }
        }
        if (i.data.isEmpty()) throw new IllegalStateException("Needs the assistant role");
        List<Intent> all = new ArrayList<>();
        for (String line : i.data.split("\n")) {
            try {
                Intent n = Intent.parseUri(line, Intent.URI_INTENT_SCHEME);
                // It came from another app, so it mustn't reach into this one or pass on access to files.
                n.setSelector(null);
                n.removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                ComponentName to = n.resolveActivity(c.getPackageManager());
                if (to == null || to.getPackageName().equals(c.getPackageName())) throw new IllegalStateException("Nowhere to go");
                all.add(n);
            } catch (URISyntaxException e) {
                throw new IllegalStateException(e);
            }
        }
        // The same flags as Android's own long-press menu.
        all.get(0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_TASK_ON_HOME);
        c.startActivities(all.toArray(new Intent[0]));
    }

    static void web(Context c, String words) {
        Intent i = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, words).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (i.resolveActivity(c.getPackageManager()) == null) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(words))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        c.startActivity(i);
    }

    /** The dialer with the number filled in. The user still presses call. */
    static Intent call(Item i) {
        return new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", i.id, null));
    }

    /** An empty message to this number. */
    static Intent message(Item i) {
        return new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", i.id, null));
    }

    static Intent whatsApp(Item i) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(i.cls));
    }

    static Intent person(Item i) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(i.data));
    }

    static Intent appInfo(Item i) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", i.pkg, null));
    }

    static void start(Context c, Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Toast.makeText(c, "No app on this phone does that.", Toast.LENGTH_LONG).show();
        }
    }
}
