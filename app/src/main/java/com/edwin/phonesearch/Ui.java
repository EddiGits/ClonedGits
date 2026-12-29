package com.edwin.phonesearch;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The few building blocks that every screen here is made of. */
final class Ui {
    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static TextView text(Context c, String s, float sp, int color, boolean strong) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(c.getColor(color));
        if (strong) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static void oneLine(TextView t) {
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setBackgroundResource(R.drawable.card);
        l.setClipToOutline(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(FILL, WRAP);
        p.setMargins(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        l.setLayoutParams(p);
        return l;
    }

    static TextView heading(Context c, String s) {
        TextView t = text(c, s, 13, R.color.accent, true);
        t.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 4));
        t.setAccessibilityHeading(true);
        return t;
    }

    static TextView button(Context c, String s, View.OnClickListener l) {
        TextView t = text(c, s, 14, R.color.text, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 44));
        t.setPadding(dp(c, 18), dp(c, 8), dp(c, 18), dp(c, 8));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(c, 22));
        shape.setColor(c.getColor(R.color.tint));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(c.getColor(R.color.ripple)), shape, null));
        t.setOnClickListener(l);
        t.setAccessibilityDelegate(asButton());
        return t;
    }

    static ImageButton iconButton(Context c, int icon, String says, View.OnClickListener l) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(icon);
        b.setContentDescription(says);
        b.setTooltipText(says);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(c.getColor(R.color.ripple)), null, null));
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        return b;
    }

    static RippleDrawable ripple(Context c) {
        return new RippleDrawable(ColorStateList.valueOf(c.getColor(R.color.ripple)), null, new android.graphics.drawable.ColorDrawable(0xFFFFFFFF));
    }

    private static View.AccessibilityDelegate asButton() {
        return new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClassName("android.widget.Button");
            }
        };
    }

    /** Keeps the page clear of the status bar, the navigation bar, a camera hole and the keyboard. */
    static void insets(Activity a, View root) {
        root.setBackgroundColor(a.getColor(R.color.page));
        root.setOnApplyWindowInsetsListener((v, w) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets i = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(w.getSystemWindowInsetLeft(), w.getSystemWindowInsetTop(), w.getSystemWindowInsetRight(), w.getSystemWindowInsetBottom());
            return w.consumeSystemWindowInsets();
        });
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) a.getWindow().setDecorFitsSystemWindows(false);
    }
}
