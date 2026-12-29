package com.edwin.phonesearch;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.webkit.MimeTypeMap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Files by name, from the list that Android keeps itself. Asked anew at each search. */
final class Files {
    private Files() {}

    static List<Item> find(Context c, String typed, int limit) {
        List<Item> l = new ArrayList<>();
        StringBuilder where = new StringBuilder("_size>0");
        List<String> args = new ArrayList<>();
        for (String w : typed.trim().split("\\s+")) {
            if (w.isEmpty()) continue;
            where.append(" AND _display_name LIKE ? ESCAPE '\\'");
            args.add("%" + w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        if (args.isEmpty() || typed.trim().length() < 2) return l;
        Bundle q = new Bundle();
        q.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, where.toString());
        q.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args.toArray(new String[0]));
        q.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "date_modified DESC");
        Uri all = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        try (Cursor r = c.getContentResolver().query(all, new String[]{"_id", "_display_name", "relative_path", "mime_type", "_size", "date_modified", "volume_name"}, q, null)) {
            while (r != null && l.size() < limit && r.moveToNext()) {
                String name = r.getString(1);
                if (name == null) continue;
                String folder = r.getString(2) == null ? "" : r.getString(2).replaceAll("/$", "");
                String volume = r.getString(6) == null ? MediaStore.VOLUME_EXTERNAL : r.getString(6);
                String about = (folder.isEmpty() ? "" : folder + " · ") + Formatter.formatShortFileSize(c, r.getLong(4)) + " · "
                        + DateUtils.formatDateTime(c, r.getLong(5) * 1000, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
                l.add(new Item(Kind.FILE, name, about, "", "", type(name, r.getString(3)), MediaStore.Files.getContentUri(volume, r.getLong(0)).toString(), ""));
            }
        } catch (SecurityException | IllegalArgumentException e) {
            l.clear(); // The permission was taken back, or a card was pulled out.
        }
        return l;
    }

    /** Its type, going by the name where Android only knows that it is a file. */
    static String type(String name, String known) {
        if (known != null && !known.isEmpty() && !known.equals("application/octet-stream")) return known;
        String end = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (end.equals("apk")) return "application/vnd.android.package-archive";
        String t = MimeTypeMap.getSingleton().getMimeTypeFromExtension(end);
        return t == null ? "*/*" : t;
    }
}
