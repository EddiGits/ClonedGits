package com.edwin.phonesearch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Types into the real screens, and draws them into build/preview. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-420dpi")
public class ScreenTest {
    private App app;

    @Before
    public void start() {
        app = Phone.app();
        Phone.fill();
        app.links.add(Links.parse("# Work\nCamera app build | https://claude.ai/code/session_example\nCamera colours | https://chatgpt.com/codex/tasks/task_example"));
    }

    private SearchActivity open() {
        SearchActivity a = Robolectric.buildActivity(SearchActivity.class).setup().get();
        Phone.settle();
        return a;
    }

    private void type(Activity a, String s) {
        ((EditText) a.findViewById(android.R.id.edit)).setText(s);
        Phone.settle();
    }

    private static List<String> texts(View v) {
        List<String> l = new ArrayList<>();
        if (v.getVisibility() != View.VISIBLE) return l;
        if (v instanceof TextView) l.add(((TextView) v).getText().toString());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(texts(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private static View find(View v, String says) {
        if (v instanceof TextView && says.contentEquals(((TextView) v).getText())) return v;
        if (v.getContentDescription() != null && says.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), says);
            if (f != null) return f;
        }
        return null;
    }

    private static View root(Activity a) {
        return a.findViewById(android.R.id.content);
    }

    private static void picture(Activity a, String name) throws Exception {
        try {
            Thread.sleep(300); // The icons are drawn on threads of their own.
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        shadowOf(android.os.Looper.getMainLooper()).idle();
        View v = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        File f = new File("build/preview/" + name + ".png");
        assertTrue(f.getParentFile().isDirectory() || f.getParentFile().mkdirs());
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    @Test
    public void typingShowsACardForEachKind() throws Exception {
        SearchActivity a = open();
        picture(a, "1-start");
        type(a, "camera");
        List<String> t = texts(root(a));
        int apps = t.indexOf("Apps"), screens = t.indexOf("Screens inside apps"), code = t.indexOf("Claude Code sessions"), codex = t.indexOf("Codex");
        assertTrue(t.toString(), apps >= 0 && apps < screens && screens < code && code < codex);
        assertFalse(t.contains("Phone settings"));
        assertTrue(t.toString(), t.contains("Show all 5"));
        picture(a, "2-camera");
        assertNotNull(find(root(a), "Show all 5"));
        find(root(a), "Show all 5").performClick();
        assertTrue(texts(root(a)).contains("Show fewer"));
        type(a, "wireless debugging");
        picture(a, "3-setting");
        type(a, "zzkkq");
        assertTrue(texts(root(a)).contains("Search the web for “zzkkq”"));
        picture(a, "4-nothing");
        type(a, "18% of 2499");
        assertTrue(texts(root(a)).contains("449.82"));
        picture(a, "5-sum");
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-night-420dpi")
    public void night() throws Exception {
        SearchActivity a = open();
        type(a, "camera");
        picture(a, "6-night");
    }

    @Test
    public void aTapOpensAndIsRemembered() {
        SearchActivity a = open();
        type(a, "notes");
        ((View) find(root(a), "Notes").getParent().getParent()).performClick();
        assertEquals("com.example.notes.Main", shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        type(a, "");
        assertTrue(texts(root(a)).contains("Recent"));
        assertTrue(texts(root(a)).contains("Notes"));
        app.kept.setFavourite(app.kept.recent().get(0), true);
        type(a, "x");
        type(a, "");
        assertTrue(texts(root(a)).contains("Favourites"));
        assertFalse(texts(root(a)).contains("Recent"));
    }

    @Test
    public void theGoKeyOpensTheBestResult() {
        SearchActivity a = open();
        type(a, "notes");
        ((EditText) a.findViewById(android.R.id.edit)).onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        assertEquals("com.example.notes.Main", shadowOf(a).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void aRowPutsItselfOnTheHomeScreen() {
        SearchActivity a = open();
        type(a, "notes");
        View b = find(root(a), "Put Notes on the home screen");
        assertNotNull(b);
        shadowOf(a.getSystemService(android.content.pm.ShortcutManager.class)).setIsRequestPinShortcutSupported(true);
        b.performClick();
        assertEquals(1, a.getSystemService(android.content.pm.ShortcutManager.class).getPinnedShortcuts().size());
    }

    @Test
    public void settingsPageTurnsCardsOff() throws Exception {
        PrefsActivity p = Robolectric.buildActivity(PrefsActivity.class).setup().get();
        Phone.settle();
        picture(p, "7-settings");
        ((android.widget.Switch) find(root(p), "Screens inside apps")).setChecked(false);
        SearchActivity a = open();
        type(a, "camera");
        assertFalse(texts(root(a)).contains("Screens inside apps"));
    }

    @Test
    public void aSharedLinkIsKept() throws Exception {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Fix the kettle https://claude.ai/code/session_kettle");
        AddLinkActivity s = Robolectric.buildActivity(AddLinkActivity.class, i).setup().get();
        picture(s, "8-share");
        find(root(s), "Add").performClick();
        assertTrue(s.isFinishing());
        SearchActivity a = open();
        type(a, "kettle");
        assertTrue(texts(root(a)).toString(), texts(root(a)).contains("Fix the kettle"));
        assertTrue(texts(root(a)).contains("Claude Code sessions"));
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.5f)
    public void aSmallScreenWithBigTextStillFits() throws Exception {
        SearchActivity a = open();
        type(a, "camera");
        picture(a, "9-small");
    }
}
