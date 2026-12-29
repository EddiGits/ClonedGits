package com.edwin.phonesearch;

import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class App extends Application {
    /** Reads the phone: apps, screens, shortcuts, contacts. One thing at a time. */
    final ExecutorService reader = Executors.newSingleThreadExecutor();
    /** Does the searching, so that typing never waits. */
    final ExecutorService searcher = Executors.newSingleThreadExecutor();
    final Handler main = new Handler(Looper.getMainLooper());

    Prefs prefs;
    Kept kept;
    Links links;
    Icons icons;
    Index index;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        kept = new Kept(this);
        links = new Links(this);
        icons = new Icons(this);
        index = new Index(this);
    }

    static App of(Context c) {
        return (App) c.getApplicationContext();
    }
}
