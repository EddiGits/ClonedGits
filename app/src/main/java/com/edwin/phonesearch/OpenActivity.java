package com.edwin.phonesearch;

import android.app.Activity;
import android.os.Bundle;

/** Started by a home screen icon. Not exported, so only icons this app made can start it. */
public final class OpenActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Item i = Item.fromJson(getIntent().getStringExtra(Pins.ITEM));
        if (i != null) Opener.open(this, i);
        finish();
    }
}
