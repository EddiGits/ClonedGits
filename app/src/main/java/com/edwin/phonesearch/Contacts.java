package com.edwin.phonesearch;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** People with a phone number. Held in memory while the app runs, never written anywhere. */
final class Contacts {
    private static final String WHATSAPP = "vnd.android.cursor.item/vnd.com.whatsapp.profile";

    private Contacts() {}

    static List<Item> read(Context c) {
        List<Item> l = new ArrayList<>();
        ContentResolver r = c.getContentResolver();
        try {
            Map<Long, String> chats = new HashMap<>();
            try (Cursor q = r.query(ContactsContract.Data.CONTENT_URI, new String[]{ContactsContract.Data._ID, ContactsContract.Data.CONTACT_ID},
                    ContactsContract.Data.MIMETYPE + "=?", new String[]{WHATSAPP}, null)) {
                while (q != null && q.moveToNext()) {
                    chats.putIfAbsent(q.getLong(1), ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, q.getLong(0)).toString());
                }
            }
            Set<String> seen = new HashSet<>();
            try (Cursor q = r.query(Phone.CONTENT_URI, new String[]{Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL},
                    null, null, Phone.DISPLAY_NAME)) {
                while (q != null && q.moveToNext()) {
                    String name = q.getString(2);
                    String number = q.getString(3);
                    if (name == null || number == null || number.trim().isEmpty()) continue;
                    String digits = number.replaceAll("[^+\\d]", "");
                    if (!seen.add(q.getLong(0) + " " + digits)) continue;
                    Uri person = ContactsContract.Contacts.getLookupUri(q.getLong(0), q.getString(1));
                    CharSequence type = Phone.getTypeLabel(c.getResources(), q.getInt(4), q.getString(5));
                    l.add(new Item(Kind.CONTACT, name, number + " · " + type, "", chats.getOrDefault(q.getLong(0), ""), number, String.valueOf(person), digits));
                }
            }
        } catch (SecurityException e) {
            l.clear(); // The permission was taken back meanwhile.
        }
        return l;
    }
}
