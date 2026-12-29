package com.edwin.phonesearch;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Claude Code sessions, chats, Codex tasks and other links. Neither Claude nor ChatGPT lets another
 * app read a person's list, so this holds what the user pasted or shared here, and the chat names from
 * the export files that both services give out.
 */
final class Links {
    static final class Link {
        final String name;
        final String url;
        final String group;

        Link(String name, String url, String group) {
            this.name = name;
            this.url = url;
            this.group = group;
        }
    }

    private static final Pattern ADDRESS = Pattern.compile("https://[^\\s<>\"|]+");
    /** ChatGPT cuts a long export into conversations-000.json, -001.json and so on. */
    private static final Pattern EXPORT = Pattern.compile("(^|.*/)conversations([-_]\\d+)?\\.json", Pattern.CASE_INSENSITIVE);

    private final SharedPreferences p;
    private final AtomicFile chats;

    Links(Context c) {
        p = c.getSharedPreferences("links", Context.MODE_PRIVATE);
        chats = new AtomicFile(new File(c.getFilesDir(), "chats.json"));
    }

    /** Which card a link belongs on. */
    static Kind kind(String url) {
        try {
            URI u = new URI(url);
            String host = u.getHost() == null ? "" : u.getHost().replaceFirst("^www\\.", "");
            String path = u.getPath() == null ? "" : u.getPath();
            if (host.equals("claude.ai")) {
                if (path.equals("/code") || path.startsWith("/code/")) return Kind.CODE;
                if (path.startsWith("/chat/") || path.equals("/recents")) return Kind.CHAT;
            }
            if (host.equals("chatgpt.com") || host.equals("chat.openai.com")) {
                if (path.equals("/codex") || path.startsWith("/codex/")) return Kind.CODEX;
                if (path.startsWith("/c/") || path.contains("/c/")) return Kind.CHAT;
            }
        } catch (java.net.URISyntaxException ignored) {
            // Not one of theirs.
        }
        return Kind.LINK;
    }

    /** The first https address in a text, or null. */
    static String address(String text) {
        Matcher m = ADDRESS.matcher(text == null ? "" : text);
        return m.find() ? m.group().replaceAll("[.,;:!?)\\]]+$", "") : null;
    }

    /** Reads "Name | https://…" lines, with "# Group" lines between them. */
    static List<Link> parse(String text) {
        List<Link> l = new ArrayList<>();
        String group = "";
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.startsWith("#")) {
                group = line.replaceFirst("^#+", "").trim();
                continue;
            }
            String url = address(line);
            if (url == null) continue;
            String name = line.substring(0, line.indexOf(url)).replaceAll("[|\\s:–—-]+$", "").trim();
            l.add(new Link(name.isEmpty() ? url.replaceFirst("https://(www\\.)?", "") : name, url, group));
        }
        return l;
    }

    synchronized List<Link> own() {
        List<Link> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("own", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                l.add(new Link(o.getString("name"), o.getString("url"), o.optString("group")));
            }
        } catch (JSONException ignored) {
            // None yet.
        }
        return l;
    }

    /** Adds links; one that is already here takes the new name and group. */
    synchronized void add(List<Link> more) {
        Map<String, Link> m = new LinkedHashMap<>();
        for (Link l : own()) m.put(l.url, l);
        for (Link l : more) m.put(l.url, l);
        save(new ArrayList<>(m.values()));
    }

    synchronized void remove(String url) {
        List<Link> l = own();
        l.removeIf(x -> x.url.equals(url));
        save(l);
    }

    private void save(List<Link> l) {
        JSONArray a = new JSONArray();
        try {
            for (Link x : l) a.put(new JSONObject().put("name", x.name).put("url", x.url).put("group", x.group));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        p.edit().putString("own", a.toString()).apply();
    }

    synchronized List<Link> imported() {
        List<Link> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(new String(chats.readFully(), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONArray x = a.getJSONArray(i);
                l.add(new Link(x.getString(0), x.getString(1), x.getString(2)));
            }
        } catch (IOException | JSONException ignored) {
            // Nothing imported.
        }
        return l;
    }

    synchronized void clearImported() {
        chats.delete();
    }

    /**
     * Takes the chat names out of an export file, zipped or not, and keeps only those and their
     * addresses. A newer export replaces the older one of the same service. Returns how many chats.
     */
    synchronized int importExport(InputStream in) throws IOException {
        List<Link> found = new ArrayList<>();
        BufferedInputStream b = new BufferedInputStream(in);
        b.mark(4);
        boolean zip = b.read() == 'P' && b.read() == 'K';
        b.reset();
        if (zip) {
            ZipInputStream z = new ZipInputStream(b);
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (EXPORT.matcher(e.getName()).matches()) readChats(keepOpen(z), found);
            }
        } else {
            readChats(b, found);
        }
        if (found.isEmpty()) return 0;
        java.util.Set<String> services = new java.util.HashSet<>();
        Map<String, Link> all = new LinkedHashMap<>();
        for (Link l : found) {
            services.add(l.group);
            all.put(l.url, l);
        }
        int count = all.size();
        for (Link l : imported()) if (!services.contains(l.group)) all.put(l.url, l);
        JSONArray a = new JSONArray();
        for (Link l : all.values()) a.put(new JSONArray().put(l.name).put(l.url).put(l.group));
        FileOutputStream out = chats.startWrite();
        try {
            out.write(a.toString().getBytes(StandardCharsets.UTF_8));
            chats.finishWrite(out);
        } catch (IOException e) {
            chats.failWrite(out);
            throw e;
        }
        return count;
    }

    private static InputStream keepOpen(InputStream in) {
        return new FilterInputStream(in) {
            @Override
            public void close() {
                // The next file in the zip still has to be read.
            }
        };
    }

    /** Claude: uuid and name. ChatGPT: id (or conversation_id) and title. Messages are skipped unread. */
    private static void readChats(InputStream in, List<Link> found) throws IOException {
        JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        try {
            if (r.peek() != JsonToken.BEGIN_ARRAY) return;
            r.beginArray();
            while (r.hasNext()) {
                if (r.peek() != JsonToken.BEGIN_OBJECT) {
                    r.skipValue();
                    continue;
                }
                String uuid = null, name = null, id = null, title = null;
                r.beginObject();
                while (r.hasNext()) {
                    String key = r.nextName();
                    boolean text = r.peek() == JsonToken.STRING;
                    if (text && key.equals("uuid")) uuid = r.nextString();
                    else if (text && key.equals("name")) name = r.nextString();
                    else if (text && (key.equals("id") || key.equals("conversation_id"))) id = r.nextString();
                    else if (text && key.equals("title")) title = r.nextString();
                    else r.skipValue();
                }
                r.endObject();
                if (safe(uuid) && name != null && !name.trim().isEmpty()) found.add(new Link(name.trim(), "https://claude.ai/chat/" + uuid, "Claude chat"));
                else if (safe(id) && title != null && !title.trim().isEmpty()) found.add(new Link(title.trim(), "https://chatgpt.com/c/" + id, "ChatGPT chat"));
            }
        } catch (IllegalStateException | android.util.MalformedJsonException e) {
            throw new IOException("This isn't an export file.", e);
        }
    }

    private static boolean safe(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{8,80}");
    }

    /** Everything as results, with a way in to each full list. */
    List<Item> items() {
        List<Item> l = new ArrayList<>();
        l.add(item("All Claude Code sessions", "https://claude.ai/code", "Opens the list in Claude"));
        l.add(item("All Claude chats", "https://claude.ai/recents", "Opens the list in Claude"));
        l.add(item("Codex", "https://chatgpt.com/codex", "Opens Codex in ChatGPT"));
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Link x : own()) if (seen.add(x.url)) l.add(item(x.name, x.url, x.group));
        for (Link x : imported()) if (seen.add(x.url)) l.add(item(x.name, x.url, x.group));
        return l;
    }

    boolean isOwn(String url) {
        for (Link l : own()) if (l.url.equals(url)) return true;
        return false;
    }

    private static Item item(String name, String url, String group) {
        Kind k = kind(url);
        String app = url.startsWith("https://claude.ai/") ? "com.anthropic.claude" : url.startsWith("https://chatgpt.com/") ? "com.openai.chatgpt" : "";
        String more = k == Kind.CODE ? "claude code session" : k == Kind.CODEX ? "codex chatgpt" : k == Kind.CHAT ? "chat" : "link";
        return new Item(k, name, group, app, "", "", url, more);
    }
}
