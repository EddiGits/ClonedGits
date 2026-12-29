package com.edwin.phonesearch;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Which cards to search, long-press options, and the list of links. */
public final class PrefsActivity extends Activity {
    static final String TURN_ON = "turn_on";
    private static final int CONTACTS = 1;
    private static final int STORAGE = 2;
    private static final int EXPORT = 3;

    private App app;
    private ScrollView scroll;
    private LinearLayout page;
    private View assistantCard;
    /** True while the user is away on Android's page for file access. */
    private boolean asking;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.of(this);
        LinearLayout root = Ui.column(this);
        Ui.insets(this, root);
        TextView title = Ui.text(this, getString(R.string.prefs_title), 24, R.color.text, false);
        title.setPadding(Ui.dp(this, 28), Ui.dp(this, 20), Ui.dp(this, 28), Ui.dp(this, 10));
        title.setAccessibilityHeading(true);
        root.addView(title);
        scroll = new ScrollView(this);
        page = Ui.column(this);
        page.setPadding(0, 0, 0, Ui.dp(this, 24));
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(Ui.FILL, 0, 1));
        setContentView(root);
        fill();
        String on = b == null ? getIntent().getStringExtra(TURN_ON) : null;
        if ("ASSISTANT".equals(on)) scroll.post(() -> scroll.scrollTo(0, assistantCard == null ? 0 : assistantCard.getTop()));
        else if (Kind.CONTACT.name().equals(on)) turn(Kind.CONTACT, true);
        else if (Kind.FILE.name().equals(on)) turn(Kind.FILE, true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (asking) {
            asking = false;
            if (!app.prefs.allowed(Kind.FILE)) app.prefs.set(Kind.FILE, false);
        }
        fill();
    }

    private void fill() {
        int at = scroll.getScrollY();
        page.removeAllViews();
        LinearLayout c = Ui.card(this);
        c.addView(Ui.heading(this, "Cards"));
        for (Kind k : Kind.values()) c.addView(toggle(k));
        page.addView(c);
        assistantCard = null;
        if (canBeAssistant(this)) page.addView(assistantCard = assistant());
        page.addView(links());
        page.addView(about());
        scroll.post(() -> scroll.scrollTo(0, at));
    }

    private View toggle(Kind k) {
        Switch s = new Switch(this);
        s.setText(k == Kind.WEB ? "Web search when nothing matches" : k == Kind.SUM ? "Quick sums" : k.title);
        s.setTextSize(16);
        s.setTextColor(getColor(R.color.text));
        s.setMinHeight(Ui.dp(this, 52));
        s.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        s.setChecked(app.prefs.works(k));
        s.setOnCheckedChangeListener((v, on) -> turn(k, on));
        return s;
    }

    private void turn(Kind k, boolean on) {
        app.prefs.set(k, on);
        if (on && !app.prefs.allowed(k)) {
            if (k == Kind.CONTACT) requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, CONTACTS);
            else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, STORAGE);
            else askForFiles();
            return;
        }
        if (k == Kind.CONTACT) app.index.refresh();
    }

    /** Android shows other files than pictures, sound and video only to apps with this access. */
    private void askForFiles() {
        new AlertDialog.Builder(this).setTitle("Find files")
                .setMessage("Android's next page is called \"All files access\". Turn it on for Phone Search, then come back.\n\nIt also allows changing files. This app only reads their names and never changes one.")
                .setPositiveButton("Continue", (d, w) -> {
                    asking = true;
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", getPackageName(), null)));
                    } catch (ActivityNotFoundException e) {
                        Opener.start(this, new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                    }
                })
                .setNegativeButton("Not now", (d, w) -> refuse(Kind.FILE))
                .setOnCancelListener(d -> refuse(Kind.FILE)).show();
    }

    private void refuse(Kind k) {
        app.prefs.set(k, false);
        fill();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] given) {
        Kind k = code == CONTACTS ? Kind.CONTACT : Kind.FILE;
        if (given.length > 0 && given[0] == PackageManager.PERMISSION_GRANTED) {
            app.index.refresh();
            fill();
            return;
        }
        refuse(k);
        if (given.length > 0 && !shouldShowRequestPermissionRationale(names[0])) {
            Toast.makeText(this, "Android has this turned off for Phone Search. You can allow it in App info > Permissions.", Toast.LENGTH_LONG).show();
        }
    }

    static boolean canBeAssistant(Context c) {
        return c.getResources().getBoolean(R.bool.can_be_assistant);
    }

    private View assistant() {
        boolean on = new AppReader(this).seesAllShortcuts();
        LinearLayout c = Ui.card(this);
        c.addView(Ui.heading(this, "Every long-press option"));
        LinearLayout in = inside(c);
        in.addView(body(on ? "On. This app is your phone's assistant, so every app's long-press options show up."
                : "Android shows an app's changing options, such as recent chats, only to your phone's assistant. Without that, just the fixed ones show up.\n\n"
                + "To see them all, choose Phone Search as the default digital assistant. It then opens in place of Gemini or your current assistant, until you change it back on the same page."));
        in.addView(button(on ? "Change assistant" : "Choose assistant", v -> chooseAssistant()));
        return c;
    }

    private void chooseAssistant() {
        for (String a : new String[]{Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS}) {
            try {
                startActivity(new Intent(a));
                return;
            } catch (RuntimeException ignored) {
                // Not on this phone; try the next page.
            }
        }
    }

    private View links() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.heading(this, "Claude, ChatGPT and Codex"));
        LinearLayout in = inside(c);
        int own = app.links.own().size();
        int imported = app.links.imported().size();
        in.addView(body("Neither Claude nor ChatGPT lets another app read your list. You can add yours in three ways:\n\n"
                + "• In Claude, ChatGPT or your browser, share a link and pick Phone Search.\n"
                + "• Paste a list of names and links.\n"
                + "• Load the export file from Claude's or ChatGPT's privacy settings. It holds your chats up to that day.\n\n"
                + "In the search now: " + own + (own == 1 ? " link" : " links") + " and " + imported + " exported " + (imported == 1 ? "chat." : "chats.")));
        in.addView(button("Paste links", v -> paste()));
        in.addView(button("Load an export file", v -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), EXPORT);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "This phone has no app for choosing a file.", Toast.LENGTH_LONG).show();
            }
        }));
        if (imported > 0) in.addView(button("Remove exported chats", v -> {
            app.links.clearImported();
            app.index.refresh();
            fill();
        }));
        return c;
    }

    private void paste() {
        EditText t = new EditText(this);
        t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        t.setHint("# Group\nName | https://claude.ai/code/…");
        t.setMinLines(5);
        t.setMaxLines(10);
        t.setGravity(Gravity.TOP);
        LinearLayout box = Ui.column(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        box.addView(t);
        new AlertDialog.Builder(this).setTitle("One link on each line").setView(box)
                .setPositiveButton("Add", (d, w) -> {
                    List<Links.Link> l = Links.parse(t.getText().toString());
                    app.links.add(l);
                    app.index.refresh();
                    Toast.makeText(this, l.isEmpty() ? "No https link in that text." : "Added " + l.size() + (l.size() == 1 ? " link." : " links."), Toast.LENGTH_LONG).show();
                    fill();
                })
                .setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != EXPORT || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri file = data.getData();
        Toast.makeText(this, "Reading the chat names…", Toast.LENGTH_SHORT).show();
        app.reader.execute(() -> {
            String says;
            try (InputStream in = getContentResolver().openInputStream(file)) {
                int n = in == null ? 0 : app.links.importExport(in);
                says = n == 0 ? "No chats in that file. It should be the export, as it was downloaded." : n + (n == 1 ? " chat is" : " chats are") + " in the search now.";
            } catch (IOException | RuntimeException e) {
                says = "That file can't be read as a Claude or ChatGPT export.";
            }
            String done = says;
            app.index.refresh();
            runOnUiThread(() -> {
                Toast.makeText(this, done, Toast.LENGTH_LONG).show();
                if (!isDestroyed()) fill();
            });
        });
    }

    private View about() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.heading(this, "About"));
        LinearLayout in = inside(c);
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
            // Can't happen: it's this app.
        }
        in.addView(body("Version " + version + "\nThis app has no internet access, so what it reads stays on your phone.\nLong-press a result for favourites and more."));
        in.addView(button("Clear recent items", v -> {
            app.kept.clearRecent();
            Toast.makeText(this, "Cleared.", Toast.LENGTH_SHORT).show();
        }));
        return c;
    }

    private LinearLayout inside(LinearLayout card) {
        LinearLayout in = Ui.column(this);
        in.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 16));
        card.addView(in);
        return in;
    }

    private TextView body(String s) {
        TextView t = Ui.text(this, s, 15, R.color.text, false);
        t.setLineSpacing(Ui.dp(this, 2), 1);
        return t;
    }

    private TextView button(String s, View.OnClickListener l) {
        TextView t = Ui.button(this, s, l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        p.topMargin = Ui.dp(this, 10);
        t.setLayoutParams(p);
        return t;
    }
}
