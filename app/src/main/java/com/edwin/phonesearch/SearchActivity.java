package com.edwin.phonesearch;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** The search itself: a field, and under it one card for each kind of result. */
public final class SearchActivity extends Activity implements Index.Listener {
    /** Rows on a card before "Show all". */
    static final int FIRST = 4;

    private App app;
    private EditText field;
    private ImageButton clear;
    private ScrollView scroll;
    private LinearLayout page;
    private TextView reading;
    /** Counts the searches, so that a late answer to an older one is dropped. */
    private final AtomicInteger latest = new AtomicInteger();
    private final Set<Kind> open = EnumSet.noneOf(Kind.class);
    private Map<Kind, List<Item>> shown = new EnumMap<>(Kind.class);
    private String shownFor = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.of(this);
        LinearLayout root = Ui.column(this);
        Ui.insets(this, root);

        LinearLayout bar = Ui.row(this);
        bar.setBackgroundResource(R.drawable.field);
        ImageView lens = new ImageView(this);
        lens.setImageResource(R.drawable.ic_search);
        lens.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.addView(lens, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        ((LinearLayout.LayoutParams) lens.getLayoutParams()).setMarginStart(Ui.dp(this, 16));

        field = new EditText(this);
        field.setId(android.R.id.edit);
        field.setHint(R.string.hint);
        field.setBackground(null);
        field.setTextSize(18);
        field.setTextColor(getColor(R.color.text));
        field.setHintTextColor(getColor(R.color.text2));
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 4), 0);
        bar.addView(field, new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1));
        clear = Ui.iconButton(this, R.drawable.ic_clear, "Clear", v -> field.setText(""));
        bar.addView(clear);
        bar.addView(Ui.iconButton(this, R.drawable.ic_settings, getString(R.string.prefs_title), v -> startActivity(new Intent(this, PrefsActivity.class))));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.FILL, Ui.WRAP);
        bp.setMargins(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 6));
        root.addView(bar, bp);

        reading = Ui.text(this, "", 13, R.color.text2, false);
        reading.setPadding(Ui.dp(this, 28), Ui.dp(this, 2), Ui.dp(this, 28), Ui.dp(this, 2));
        root.addView(reading);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, Ui.dp(this, 16));
        page = Ui.column(this);
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(Ui.FILL, 0, 1));
        setContentView(root);

        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int n, int m) {}

            @Override
            public void afterTextChanged(Editable s) {
                open.clear();
                scroll.scrollTo(0, 0);
                search();
            }
        });
        field.setOnEditorActionListener((v, action, e) -> {
            if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) openFirst();
            return true;
        });
        field.requestFocus();
        if (b == null) take(getIntent());
        search();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        field.setText("");
        take(i);
        field.requestFocus();
        field.post(() -> getSystemService(InputMethodManager.class).showSoftInput(field, 0));
    }

    private void take(Intent i) {
        String words = i.getStringExtra(android.app.SearchManager.QUERY);
        if (words != null) field.setText(words);
        field.setSelection(field.length());
    }

    @Override
    protected void onStart() {
        super.onStart();
        app.index.listener = this;
        app.index.refresh();
        search(); // A card may have been turned on or off, or a favourite added.
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (app.index.listener == this) app.index.listener = null;
    }

    @Override
    public void indexChanged() {
        search();
    }

    private void search() {
        String typed = field.getText().toString();
        clear.setVisibility(typed.isEmpty() ? View.GONE : View.VISIBLE);
        Index x = app.index;
        reading.setVisibility(x.ready() ? View.GONE : View.VISIBLE);
        if (!x.ready()) reading.setText(x.total <= 1 ? "Reading your apps…" : "Reading your apps: " + x.done + " of " + x.total);
        int turn = latest.incrementAndGet();
        if (typed.trim().isEmpty()) {
            showStart();
            return;
        }
        Set<Kind> on = app.prefs.working();
        List<Item> lastFiles = shown.get(Kind.FILE);
        app.searcher.execute(() -> {
            if (turn != latest.get()) return;
            Map<Kind, List<Item>> found = Search.find(x.lists(), on, app.kept.counts(), typed);
            boolean files = on.contains(Kind.FILE);
            Map<Kind, List<Item>> first = new EnumMap<>(Kind.class);
            first.putAll(found);
            // Files take longer. Until they are in, the last ones stay, so that the page doesn't jump.
            if (files && lastFiles != null) first.put(Kind.FILE, lastFiles);
            if (!files || !first.isEmpty()) runOnUiThread(() -> show(turn, typed, first, !files));
            if (!files || turn != latest.get()) return;
            List<Item> l = Files.find(this, typed, Search.MOST);
            if (!l.isEmpty()) found.put(Kind.FILE, l);
            runOnUiThread(() -> show(turn, typed, found, true));
        });
    }

    private void show(int turn, String typed, Map<Kind, List<Item>> found, boolean complete) {
        if (turn != latest.get()) return;
        shown = found;
        shownFor = typed;
        page.removeAllViews();
        for (Map.Entry<Kind, List<Item>> e : found.entrySet()) card(e.getKey(), e.getValue());
        if (complete && found.isEmpty()) {
            if (!app.index.ready()) {
                note("Nothing yet. Some apps are still being read.");
            } else if (app.prefs.on(Kind.WEB)) {
                note("Nothing on your phone matches.");
                List<Item> l = new ArrayList<>();
                l.add(web(typed));
                card(Kind.WEB, l);
            } else {
                note("Nothing on your phone matches.");
            }
        }
    }

    private static Item web(String typed) {
        return new Item(Kind.WEB, "Search the web for “" + typed.trim() + "”", "", "", "", "", typed.trim(), "");
    }

    /** Before anything is typed: favourites, the last things opened, and what else can be turned on. */
    private void showStart() {
        shown = new EnumMap<>(Kind.class);
        shownFor = "";
        page.removeAllViews();
        List<Item> favourites = app.kept.favourites();
        List<Item> recent = app.kept.recent();
        if (!favourites.isEmpty()) rows(Ui.heading(this, "Favourites"), favourites, favourites.size(), null);
        if (!recent.isEmpty()) rows(Ui.heading(this, "Recent"), recent, recent.size(), null);
        if (!app.prefs.tipsHidden()) tips();
        else if (favourites.isEmpty() && recent.isEmpty()) note("Apps, screens inside them, long-press options and settings: type a few letters.");
    }

    private void tips() {
        Map<String, Kind> more = new LinkedHashMap<>();
        if (!app.prefs.works(Kind.CONTACT)) more.put("Contacts", Kind.CONTACT);
        if (!app.prefs.works(Kind.FILE)) more.put("Files", Kind.FILE);
        boolean assistant = PrefsActivity.canBeAssistant(this) && app.index.ready() && !app.index.seesAllShortcuts;
        if (more.isEmpty() && !assistant) return;
        LinearLayout card = Ui.card(this);
        card.addView(Ui.heading(this, "Search more"));
        LinearLayout list = Ui.column(this);
        list.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 14));
        for (Map.Entry<String, Kind> e : more.entrySet()) {
            list.addView(tip(e.getKey(), "Turn on", v -> startActivity(new Intent(this, PrefsActivity.class).putExtra(PrefsActivity.TURN_ON, e.getValue().name()))));
        }
        if (assistant) list.addView(tip("Every long-press option", "See how", v -> startActivity(new Intent(this, PrefsActivity.class).putExtra(PrefsActivity.TURN_ON, "ASSISTANT"))));
        TextView hide = Ui.text(this, "Hide this", 14, R.color.accent, true);
        hide.setMinHeight(Ui.dp(this, 48));
        hide.setGravity(android.view.Gravity.CENTER_VERTICAL);
        hide.setOnClickListener(v -> {
            app.prefs.hideTips();
            showStart();
        });
        list.addView(hide);
        card.addView(list);
        page.addView(card);
    }

    private View tip(String what, String button, View.OnClickListener l) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        r.addView(Ui.text(this, what, 16, R.color.text, false), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        TextView b = Ui.button(this, button, l);
        b.setContentDescription(button + ": " + what);
        r.addView(b);
        return r;
    }

    private void note(String s) {
        TextView t = Ui.text(this, s, 15, R.color.text2, false);
        t.setPadding(Ui.dp(this, 28), Ui.dp(this, 16), Ui.dp(this, 28), Ui.dp(this, 10));
        page.addView(t);
    }

    private void card(Kind k, List<Item> l) {
        int most = open.contains(k) ? l.size() : Math.min(FIRST, l.size());
        rows(k == Kind.WEB ? null : Ui.heading(this, k.title), l, most, l.size() <= FIRST ? null : () -> {
            if (!open.remove(k)) open.add(k);
            show(latest.get(), shownFor, shown, true);
        });
    }

    private void rows(TextView heading, List<Item> l, int most, Runnable toggle) {
        LinearLayout card = Ui.card(this);
        if (heading != null) card.addView(heading);
        for (Item i : l.subList(0, most)) card.addView(row(i));
        if (toggle != null) {
            boolean all = most == l.size();
            TextView t = Ui.text(this, all ? "Show fewer" : l.size() >= Search.MOST ? "Show the best " + Search.MOST : "Show all " + l.size(), 14, R.color.accent, true);
            t.setGravity(android.view.Gravity.CENTER_VERTICAL);
            t.setMinHeight(Ui.dp(this, 48));
            t.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
            t.setBackground(Ui.ripple(this));
            t.setOnClickListener(v -> toggle.run());
            card.addView(t);
        } else {
            card.setPadding(0, heading == null ? Ui.dp(this, 6) : 0, 0, Ui.dp(this, 6));
        }
        page.addView(card);
    }

    private View row(Item i) {
        LinearLayout r = Ui.row(this);
        r.setMinimumHeight(Ui.dp(this, 60));
        r.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        r.setBackground(Ui.ripple(this));
        ImageView icon = new ImageView(this);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        boolean symbol = i.pkg.isEmpty() || i.kind == Kind.SETTING;
        int edge = symbol ? Ui.dp(this, 6) : 0;
        icon.setPadding(edge, edge, edge, edge);
        app.icons.show(icon, i);
        r.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));

        LinearLayout names = Ui.column(this);
        TextView title = Ui.text(this, i.title, i.kind == Kind.SUM ? 22 : 16, R.color.text, i.kind == Kind.SUM);
        if (i.kind == Kind.WEB || i.kind == Kind.FILE) {
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        } else {
            Ui.oneLine(title);
        }
        names.addView(title);
        if (!i.sub.isEmpty()) {
            TextView sub = Ui.text(this, i.sub, 13, R.color.text2, false);
            Ui.oneLine(sub);
            names.addView(sub);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
        p.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 4), 0);
        r.addView(names, p);

        if (i.kind == Kind.CONTACT) {
            r.addView(Ui.iconButton(this, R.drawable.ic_call, "Call " + i.title, v -> use(i, Opener.call(i))));
            r.addView(Ui.iconButton(this, R.drawable.ic_message, "Message " + i.title, v -> use(i, Opener.message(i))));
        } else if (i.kind.keeps()) {
            r.addView(Ui.iconButton(this, R.drawable.ic_home_add, "Put " + i.title + " on the home screen", v -> Pins.add(this, i)));
        }
        r.setOnClickListener(v -> Opener.open(this, i));
        if (i.kind.keeps()) {
            r.setOnLongClickListener(v -> {
                menu(v, i);
                return true;
            });
        }
        return r;
    }

    private void use(Item i, Intent what) {
        app.kept.opened(i);
        Opener.start(this, what);
    }

    private void menu(View at, Item i) {
        PopupMenu m = new PopupMenu(this, at, android.view.Gravity.END);
        boolean favourite = app.kept.isFavourite(i);
        List<Runnable> does = new ArrayList<>();
        if (i.kind == Kind.CONTACT) {
            if (!i.cls.isEmpty()) add(m, does, "WhatsApp chat", () -> use(i, Opener.whatsApp(i)));
            add(m, does, "Open contact", () -> use(i, Opener.person(i)));
        }
        add(m, does, "Put on home screen", () -> Pins.add(this, i));
        add(m, does, favourite ? "Remove from favourites" : "Add to favourites", () -> {
            app.kept.setFavourite(i, !favourite);
            if (field.getText().toString().trim().isEmpty()) showStart();
        });
        if (!i.pkg.isEmpty() && !i.kind.isLink() && i.kind != Kind.SETTING) add(m, does, "App info", () -> Opener.start(this, Opener.appInfo(i)));
        if (i.kind.isLink() && app.links.isOwn(i.data)) {
            add(m, does, "Remove from search", () -> {
                app.links.remove(i.data);
                app.kept.setFavourite(i, false);
                app.index.refresh();
            });
        }
        m.setOnMenuItemClickListener(x -> {
            does.get(x.getItemId()).run();
            return true;
        });
        m.show();
    }

    private static void add(PopupMenu m, List<Runnable> does, String name, Runnable what) {
        m.getMenu().add(0, does.size(), does.size(), name);
        does.add(what);
    }

    /** The keyboard's Go key opens the best result. */
    private void openFirst() {
        String typed = field.getText().toString();
        if (typed.trim().isEmpty() || !typed.equals(shownFor)) return;
        for (List<Item> l : shown.values()) {
            Opener.open(this, l.get(0));
            return;
        }
        if (app.index.ready() && app.prefs.on(Kind.WEB)) Opener.open(this, web(typed));
    }
}
