package com.snjackson.callvars;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 4.0 full history on the phone (SQLite): every call and typed chat, store-agent and Creative Studio sessions, with titles,
 * dates, tags, pins and favorites, plus the Ideas &amp; Brainstorms notebook. Before 4.0 conversations lived only in memory
 * until the app closed (only learned facts were saved, in brain.json); those facts are imported once as a read-only entry.
 */
final class HistoryDb extends SQLiteOpenHelper {
    static final String[] TAGS = {"Idea", "Brainstorm", "Store", "Movie", "Code", "Work", "Personal", "To do"};
    private static final long GAP_MS = 30 * 60000L;    // a new conversation starts after 30 quiet minutes
    private static HistoryDb instance;

    private long current = -1, lastAt;

    static synchronized HistoryDb get(Context c) {
        if (instance == null) instance = new HistoryDb(c.getApplicationContext());
        return instance;
    }

    private HistoryDb(Context c) { super(c, "history.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE convs(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, kind TEXT, started INTEGER, updated INTEGER, "
                + "pinned INTEGER DEFAULT 0, favorite INTEGER DEFAULT 0, tags TEXT DEFAULT '', summary TEXT DEFAULT '', titled INTEGER DEFAULT 0)");
        db.execSQL("CREATE TABLE msgs(id INTEGER PRIMARY KEY AUTOINCREMENT, conv INTEGER, at INTEGER, who TEXT, kind TEXT, text TEXT, extra TEXT)");
        db.execSQL("CREATE INDEX msgs_conv ON msgs(conv)");
        db.execSQL("CREATE TABLE ideas(id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER, updated INTEGER, title TEXT, body TEXT, tags TEXT DEFAULT '', "
                + "conv INTEGER DEFAULT 0, pinned INTEGER DEFAULT 0)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) { }

    // ---------- Recording ----------

    /** Adds one line to the current conversation, starting a new one after a quiet gap or when kind changes. */
    synchronized long record(String kind, String who, String type, String text, String extra) {
        long now = System.currentTimeMillis();
        if (current < 0 || now - lastAt > GAP_MS || !kind.equals(kindOf(current))) current = newConv(kind, null);
        ContentValues v = new ContentValues();
        v.put("conv", current); v.put("at", now); v.put("who", who); v.put("kind", type); v.put("text", text == null ? "" : text); v.put("extra", extra == null ? "" : extra);
        getWritableDatabase().insert("msgs", null, v);
        ContentValues u = new ContentValues();
        u.put("updated", now);
        if ("You".equals(who) && "text".equals(type)) {
            try (Cursor q = getReadableDatabase().rawQuery("SELECT titled, title FROM convs WHERE id=?", new String[]{String.valueOf(current)})) {
                if (q.moveToFirst() && q.getInt(0) == 0 && (q.getString(1) == null || q.getString(1).startsWith("Conversation"))) u.put("title", Ui.clip(text, 60).replace("\n[truncated]", "\u2026"));
            }
        }
        String tags = autoTags(text);
        if (!tags.isEmpty()) u.put("tags", merge(tagsOf(current), tags));
        getWritableDatabase().update("convs", u, "id=?", new String[]{String.valueOf(current)});
        lastAt = now;
        return current;
    }

    synchronized long newConv(String kind, String title) {
        long now = System.currentTimeMillis();
        ContentValues v = new ContentValues();
        v.put("kind", kind); v.put("started", now); v.put("updated", now);
        v.put("title", title == null ? "Conversation " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new java.util.Date(now)) : title);
        if (title != null) v.put("titled", 1);
        v.put("tags", "store".equals(kind) ? "Store" : "studio".equals(kind) ? "Movie" : "");
        current = getWritableDatabase().insert("convs", null, v);
        lastAt = now;
        return current;
    }

    /** A whole agent session (daily report, studio render) as its own entry. */
    long session(String kind, String title, String text, String tags) {
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        v.put("kind", kind); v.put("started", now); v.put("updated", now); v.put("title", title); v.put("titled", 1); v.put("tags", tags);
        long id = getWritableDatabase().insert("convs", null, v);
        ContentValues m = new ContentValues();
        m.put("conv", id); m.put("at", now); m.put("who", "Agent"); m.put("kind", "text"); m.put("text", text); m.put("extra", "");
        getWritableDatabase().insert("msgs", null, m);
        return id;
    }

    synchronized void endSegment() { lastAt = 0; }

    synchronized long current() { return current; }

    /** v4.9.30: the most recently updated chat conversation, or -1. */
    synchronized long latestChat() {
        try (Cursor q = getReadableDatabase().rawQuery("SELECT id FROM convs WHERE kind='chat' ORDER BY updated DESC LIMIT 1", null)) {
            if (q.moveToFirst()) return q.getLong(0);
        } catch (Exception ignored) { }
        return -1;
    }

    /** Continue an old conversation: new lines are added to it. */
    synchronized void resume(long id) { current = id; lastAt = System.currentTimeMillis(); }

    private String kindOf(long id) {
        try (Cursor q = getReadableDatabase().rawQuery("SELECT kind FROM convs WHERE id=?", new String[]{String.valueOf(id)})) {
            return q.moveToFirst() && q.getString(0) != null ? q.getString(0) : "";
        }
    }

    String tagsOf(long id) {
        try (Cursor q = getReadableDatabase().rawQuery("SELECT tags FROM convs WHERE id=?", new String[]{String.valueOf(id)})) {
            String k = q.moveToFirst() ? q.getString(0) : "";
            return k == null ? "" : k;
        }
    }

    static String merge(String a, String b) {
        Set<String> s = new LinkedHashSet<>();
        for (String x : (a + "," + b).split(",")) if (!x.trim().isEmpty()) s.add(x.trim());
        return String.join(",", s);
    }

    static String autoTags(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (t.matches("(?s).*\\b(idea|what if|we could|concept)\\b.*")) out.add("Idea");
        if (t.matches("(?s).*\\b(brainstorm|brain storm|let'?s think|bounce ideas)\\b.*")) out.add("Brainstorm");
        if (t.matches("(?s).*\\b(store|shopify|etsy|ebay|amazon|orders?|inventory|product)\\b.*")) out.add("Store");
        if (t.matches("(?s).*\\b(movie|film|scene|trailer|storyboard|script|shot)\\b.*")) out.add("Movie");
        if (t.matches("(?s).*\\b(code|github|bug|function|app)\\b.*")) out.add("Code");
        return String.join(",", out);
    }

    // ---------- Reading ----------

    static final class Conv {
        long id, started, updated;
        String title, kind, tags, summary;
        boolean pinned, favorite;
        int count;
    }

    List<Conv> list(String search, String tag, boolean pinnedOnly, boolean favOnly, long from, long to, int max) {
        StringBuilder where = new StringBuilder("1=1");
        List<String> args = new ArrayList<>();
        if (search != null && !search.trim().isEmpty()) {
            where.append(" AND (c.title LIKE ? OR c.summary LIKE ? OR c.tags LIKE ? OR EXISTS(SELECT 1 FROM msgs m WHERE m.conv=c.id AND m.text LIKE ?))");
            String s = "%" + search.trim() + "%";
            args.add(s); args.add(s); args.add(s); args.add(s);
        }
        if (tag != null && !tag.isEmpty()) { where.append(" AND (','||c.tags||',') LIKE ?"); args.add("%," + tag + ",%"); }
        if (pinnedOnly) where.append(" AND c.pinned=1");
        if (favOnly) where.append(" AND c.favorite=1");
        if (from > 0) { where.append(" AND c.updated>=?"); args.add(String.valueOf(from)); }
        if (to > 0) { where.append(" AND c.started<?"); args.add(String.valueOf(to)); }
        List<Conv> out = new ArrayList<>();
        try (Cursor q = getReadableDatabase().rawQuery("SELECT c.id,c.title,c.kind,c.started,c.updated,c.pinned,c.favorite,c.tags,c.summary,"
                + "(SELECT COUNT(*) FROM msgs m WHERE m.conv=c.id) FROM convs c WHERE " + where + " ORDER BY c.pinned DESC, c.updated DESC LIMIT " + max,
                args.toArray(new String[0]))) {
            while (q.moveToNext()) {
                Conv c = new Conv();
                c.id = q.getLong(0); c.title = q.getString(1); c.kind = q.getString(2); c.started = q.getLong(3); c.updated = q.getLong(4);
                c.pinned = q.getInt(5) == 1; c.favorite = q.getInt(6) == 1; c.tags = q.getString(7); c.summary = q.getString(8); c.count = q.getInt(9);
                if (c.count > 0 || c.id == current) out.add(c);
            }
        }
        return out;
    }

    /** who, kind, text, extra for each line. */
    List<String[]> messages(long conv) {
        List<String[]> out = new ArrayList<>();
        try (Cursor q = getReadableDatabase().rawQuery("SELECT who,kind,text,extra,at FROM msgs WHERE conv=? ORDER BY id", new String[]{String.valueOf(conv)})) {
            while (q.moveToNext()) out.add(new String[]{q.getString(0), q.getString(1), q.getString(2), q.getString(3), String.valueOf(q.getLong(4))});
        }
        return out;
    }

    String text(long conv) {
        StringBuilder sb = new StringBuilder();
        for (String[] m : messages(conv)) sb.append(m[0]).append(": ").append("image".equals(m[1]) ? "[picture] " : "").append(m[2]).append("\n\n");
        return sb.toString().trim();
    }

    Conv conv(long id) {
        for (Conv c : list(null, null, false, false, 0, 0, 100000)) if (c.id == id) return c;
        return null;
    }

    void set(long id, String col, Object value) {
        ContentValues v = new ContentValues();
        if (value instanceof Integer) v.put(col, (Integer) value); else v.put(col, String.valueOf(value));
        getWritableDatabase().update("convs", v, "id=?", new String[]{String.valueOf(id)});
    }

    void delete(long id) {
        getWritableDatabase().delete("msgs", "conv=?", new String[]{String.valueOf(id)});
        getWritableDatabase().delete("convs", "id=?", new String[]{String.valueOf(id)});
        synchronized (this) { if (current == id) current = -1; }
    }

    // ---------- Ideas & Brainstorms notebook ----------

    long saveIdea(String title, String body, String tags, long conv) {
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        v.put("at", now); v.put("updated", now); v.put("title", title); v.put("body", body);
        v.put("tags", merge(tags == null || tags.isEmpty() ? "Idea" : tags, "")); v.put("conv", conv);
        return getWritableDatabase().insert("ideas", null, v);
    }

    void updateIdea(long id, String title, String body, String tags) {
        ContentValues v = new ContentValues();
        v.put("title", title); v.put("body", body); v.put("tags", tags); v.put("updated", System.currentTimeMillis());
        getWritableDatabase().update("ideas", v, "id=?", new String[]{String.valueOf(id)});
    }

    void deleteIdea(long id) { getWritableDatabase().delete("ideas", "id=?", new String[]{String.valueOf(id)}); }

    void pinIdea(long id, boolean pin) {
        ContentValues v = new ContentValues();
        v.put("pinned", pin ? 1 : 0);
        getWritableDatabase().update("ideas", v, "id=?", new String[]{String.valueOf(id)});
    }

    /** id, at, title, body, tags, conv, pinned */
    List<String[]> ideas(String search, long from, long to, int max) {
        List<String> args = new ArrayList<>();
        StringBuilder where = new StringBuilder("1=1");
        if (search != null && !search.trim().isEmpty()) {
            where.append(" AND (title LIKE ? OR body LIKE ? OR tags LIKE ?)");
            String s = "%" + search.trim() + "%";
            args.add(s); args.add(s); args.add(s);
        }
        if (from > 0) { where.append(" AND updated>=?"); args.add(String.valueOf(from)); }
        if (to > 0) { where.append(" AND at<?"); args.add(String.valueOf(to)); }
        List<String[]> out = new ArrayList<>();
        try (Cursor q = getReadableDatabase().rawQuery("SELECT id,at,title,body,tags,conv,pinned FROM ideas WHERE " + where + " ORDER BY pinned DESC, updated DESC LIMIT " + max,
                args.toArray(new String[0]))) {
            while (q.moveToNext()) out.add(new String[]{String.valueOf(q.getLong(0)), String.valueOf(q.getLong(1)), q.getString(2), q.getString(3), q.getString(4),
                    String.valueOf(q.getLong(5)), String.valueOf(q.getInt(6))});
        }
        return out;
    }

    // ---------- Migration ----------

    /** Once: brain.json facts (the only thing saved before 4.0) become a read-only "Before 4.0" entry. */
    void migrate(Context c, Brain brain) {
        android.content.SharedPreferences p = c.getSharedPreferences("callvars", Context.MODE_PRIVATE);
        if (p.getBoolean("history_migrated", false)) return;
        p.edit().putBoolean("history_migrated", true).apply();
        if (brain == null) return;
        List<String> facts = brain.facts();
        if (facts.isEmpty()) return;
        StringBuilder sb = new StringBuilder("Before version 4.0 the app didn't keep past conversations; it only saved what it learned about you. Here's that:\n");
        for (String f : facts) sb.append("\u2022 ").append(f).append('\n');
        session("memory", "What I remembered before 4.0", sb.toString().trim(), "Personal");
    }

    /** Markdown export of everything (for sharing or keeping). */
    String exportAll() {
        StringBuilder sb = new StringBuilder("# " + BuildConfig.DISPLAY_NAME + " history\n\n## Ideas & Brainstorms\n\n");
        java.text.DateFormat f = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
        for (String[] i : ideas(null, 0, 0, 100000)) sb.append("### ").append(i[2]).append("\n_").append(f.format(new java.util.Date(Long.parseLong(i[1]))))
                .append(" \u00B7 ").append(i[4]).append("_\n\n").append(i[3]).append("\n\n");
        sb.append("## Conversations\n\n");
        for (Conv c : list(null, null, false, false, 0, 0, 100000)) sb.append("### ").append(c.title).append("\n_").append(f.format(new java.util.Date(c.started)))
                .append(" \u00B7 ").append(c.kind).append(c.tags.isEmpty() ? "" : " \u00B7 " + c.tags).append("_\n\n").append(text(c.id)).append("\n\n");
        return sb.toString();
    }
}
