package com.edwin.phonesearch;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Pictures for results, drawn once and kept while the app runs. */
final class Icons {
    private final Context c;
    private final ExecutorService painter = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> made = new LruCache<>(300);

    Icons(Context c) {
        this.c = c;
    }

    void show(ImageView v, Item i) {
        String key = i.kind == Kind.APP ? i.pkg + "/" + i.cls : i.pkg;
        v.setTag(key + i.kind);
        boolean picture = !i.pkg.isEmpty() && i.kind != Kind.SETTING;
        Bitmap b = picture ? made.get(key) : null;
        if (b != null) {
            v.setImageBitmap(b);
            return;
        }
        v.setImageResource(symbol(i.kind));
        if (!picture) return;
        int size = Math.round(40 * c.getResources().getDisplayMetrics().density);
        painter.execute(() -> {
            Bitmap done = made.get(key);
            if (done == null) {
                Drawable d = load(i);
                if (d == null) return;
                done = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, size, size);
                d.draw(new Canvas(done));
                made.put(key, done);
            }
            Bitmap ready = done;
            v.post(() -> {
                if ((key + i.kind).equals(v.getTag())) v.setImageBitmap(ready);
            });
        });
    }

    static int symbol(Kind k) {
        switch (k) {
            case SETTING: return R.drawable.ic_settings;
            case CONTACT: return R.drawable.ic_person;
            case FILE: return R.drawable.ic_file;
            case SUM: return R.drawable.ic_sum;
            case WEB: return R.drawable.ic_web;
            case CODE: case CHAT: case CODEX: case LINK: return R.drawable.ic_link;
            default: return R.drawable.ic_search;
        }
    }

    private Drawable load(Item i) {
        PackageManager pm = c.getPackageManager();
        try {
            return i.kind == Kind.APP ? pm.getActivityIcon(new ComponentName(i.pkg, i.cls)) : pm.getApplicationIcon(i.pkg);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null; // Such as a Claude link on a phone without the Claude app.
        }
    }

    /** The picture for a home screen icon, in the shape the home app gives all icons. */
    Icon forHome(Item i) {
        int size = Math.round(108 * c.getResources().getDisplayMetrics().density);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Drawable d = i.pkg.isEmpty() || i.kind == Kind.SETTING ? null : load(i);
        if (d instanceof AdaptiveIconDrawable && ((AdaptiveIconDrawable) d).getBackground() != null) {
            for (Drawable layer : new Drawable[]{((AdaptiveIconDrawable) d).getBackground(), ((AdaptiveIconDrawable) d).getForeground()}) {
                if (layer == null) continue;
                layer.setBounds(0, 0, size, size);
                layer.draw(canvas);
            }
        } else {
            canvas.drawColor(c.getColor(d == null ? R.color.tint : R.color.icon_plain));
            if (d == null) d = c.getDrawable(symbol(i.kind));
            int edge = size * 30 / 100;
            d.setBounds(edge, edge, size - edge, size - edge);
            d.draw(canvas);
        }
        return Icon.createWithAdaptiveBitmap(b);
    }
}
