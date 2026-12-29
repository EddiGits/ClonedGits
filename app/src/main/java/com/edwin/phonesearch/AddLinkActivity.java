package com.edwin.phonesearch;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Collections;

/** Keeps a link that was shared from another app, under a name the user can change first. */
public final class AddLinkActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String text = getIntent().getStringExtra(Intent.EXTRA_TEXT);
        String url = Links.address(text);
        if (url == null) {
            Toast.makeText(this, "There's no https link in that.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        LinearLayout box = Ui.column(this);
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 16));
        box.addView(Ui.text(this, getString(R.string.add_link_title), 20, R.color.text, true));
        TextView at = Ui.text(this, url, 13, R.color.text2, false);
        at.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        at.setMaxLines(2);
        at.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(at);
        EditText name = new EditText(this);
        name.setHint("Name");
        name.setSingleLine(true);
        name.setTextColor(getColor(R.color.text));
        name.setHintTextColor(getColor(R.color.text2));
        name.setId(android.R.id.edit);
        name.setText(suggest(getIntent().getStringExtra(Intent.EXTRA_SUBJECT), text, url));
        name.setSelection(name.length());
        box.addView(name);
        LinearLayout buttons = Ui.row(this);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, Ui.dp(this, 14), 0, 0);
        buttons.addView(Ui.button(this, "Cancel", v -> finish()));
        TextView add = Ui.button(this, "Add", v -> {
            String n = name.getText().toString().trim();
            App app = App.of(this);
            app.links.add(Collections.singletonList(new Links.Link(n.isEmpty() ? url.replaceFirst("https://(www\\.)?", "") : n, url, "")));
            app.index.refresh();
            Toast.makeText(this, "Added to " + Links.kind(url).title + ".", Toast.LENGTH_SHORT).show();
            finish();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        p.setMarginStart(Ui.dp(this, 8));
        buttons.addView(add, p);
        box.addView(buttons);
        setContentView(box);
    }

    /** The subject of the share, or the words around the link. */
    static String suggest(String subject, String text, String url) {
        if (subject != null && !subject.trim().isEmpty()) return subject.trim();
        String rest = text.replace(url, " ").replaceAll("\\s+", " ").replaceAll("^[\\s:|–—-]+|[\\s:|–—-]+$", "");
        return rest.length() > 80 ? rest.substring(0, 80).trim() : rest;
    }
}
