package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v4.9.30: persistent memory that survives app restarts.
 * - image index: every picture Call-Vars sees or shows, with its exact workspace path and a short description,
 *   so "skip the one with the woman in white" maps to the right file on the next turn.
 * - learned notes: corrections and teachings the user states ("no, I meant...", "remember...", "from now on...").
 * Pure JVM so unit tests can cover it.
 */
final class MemoryIndex {
    private MemoryIndex() {}

    static final int MAX_IMAGES = 200;
    static final int MAX_NOTES = 200;

    static final class Img {
        final String path, desc; final long at, size;
        Img(String path, String desc, long at, long size) { this.path = path; this.desc = desc; this.at = at; this.size = size; }
    }

    static synchronized void noteImage(File store, String path, String desc, long size) {
        try {
            JSONArray a = read(store);
            JSONArray out = new JSONArray();
            String old = "";
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (path.equals(o.optString("path"))) { old = o.optString("desc"); continue; }
                out.put(o);
            }
            String d = desc == null ? "" : desc.trim();
            if (d.isEmpty()) d = old;
            out.put(new JSONObject().put("path", path).put("desc", d).put("at", System.currentTimeMillis()).put("size", size));
            while (out.length() > MAX_IMAGES) out.remove(0);
            write(store, out);
        } catch (Exception ignored) { }
    }

    static synchronized String imageDesc(File store, String path) {
        try {
            JSONArray a = read(store);
            for (int i = 0; i < a.length(); i++) if (path.equals(a.getJSONObject(i).optString("path"))) return a.getJSONObject(i).optString("desc");
        } catch (Exception ignored) { }
        return "";
    }

    static synchronized List<Img> images(File store) {
        List<Img> out = new ArrayList<>();
        try {
            JSONArray a = read(store);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Img(o.optString("path"), o.optString("desc"), o.optLong("at"), o.optLong("size")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Newest image path in the index whose file still exists, or null. */
    static synchronized String latestImage(File store, File workspace) {
        List<Img> l = images(store);
        for (int i = l.size() - 1; i >= 0; i--) {
            File f = new File(workspace, l.get(i).path);
            if (f.isFile()) return l.get(i).path;
        }
        return null;
    }

    static synchronized void addNote(File store, String note) {
        note = note == null ? "" : note.trim();
        if (note.isEmpty()) return;
        try {
            JSONArray a = read(store);
            for (int i = 0; i < a.length(); i++) if (note.equalsIgnoreCase(a.optString(i))) return;
            a.put(note);
            while (a.length() > MAX_NOTES) a.remove(0);
            write(store, a);
        } catch (Exception ignored) { }
    }

    static synchronized List<String> notes(File store) {
        List<String> out = new ArrayList<>();
        try { JSONArray a = read(store); for (int i = 0; i < a.length(); i++) out.add(a.optString(i)); } catch (Exception ignored) { }
        return out;
    }

    static JSONArray read(File f) {
        try {
            if (f.isFile()) return new JSONArray(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
        return new JSONArray();
    }

    static void write(File f, JSONArray a) throws Exception {
        File p = f.getParentFile();
        if (p != null) p.mkdirs();
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(a.toString().getBytes(StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(f)) { try (FileOutputStream o = new FileOutputStream(f)) { o.write(a.toString().getBytes(StandardCharsets.UTF_8)); } tmp.delete(); }
    }

    // ---------------- Detecting what the user teaches or corrects ----------------

    static final Pattern TEACH = Pattern.compile(
            "(?i)\\b(remember|don'?t forget|do not forget|from now on|always|never|i prefer|i like it when|i don'?t like|i hate when|"
            + "call me|my name is|no,? i meant|no,? i said|that'?s (wrong|not right|not what)|that is (wrong|not right)|not what i (meant|asked|said)|"
            + "you got (it|that) wrong|wrong (one|person|picture|image|photo)|actually,? i|correction|learn this|keep in mind|note that)\\b");

    /** Returns the user's sentence to save when it teaches or corrects Call-Vars, otherwise null. */
    static String taughtFact(String userText) {
        if (userText == null) return null;
        String t = userText.trim();
        if (t.length() < 6) return null;
        Matcher m = TEACH.matcher(t);
        if (!m.find()) return null;
        // Questions like "do you remember" are not teachings.
        if (t.endsWith("?") && !t.toLowerCase(Locale.ROOT).startsWith("remember")) return null;
        if (t.length() > 600) t = t.substring(0, 600);
        return "User said: " + t;
    }

    // ---------------- Prompt block ----------------

    static String promptBlock(File imageStore, File notesStore, File workspace, String skillsSummary, String recentTurns) {
        StringBuilder sb = new StringBuilder();
        List<Img> imgs = images(imageStore);
        if (!imgs.isEmpty()) {
            sb.append("\n\nPictures you have seen or shown (newest last; use the exact path with show_image, read_file or create_image source_path):\n");
            int from = Math.max(0, imgs.size() - 25);
            for (int i = from; i < imgs.size(); i++) {
                Img im = imgs.get(i);
                boolean exists = workspace == null || new File(workspace, im.path).isFile();
                sb.append("- ").append(im.path).append(exists ? "" : " (no longer in Workspace)");
                if (!im.desc.isEmpty()) sb.append(": ").append(im.desc.length() > 300 ? im.desc.substring(0, 300) : im.desc);
                sb.append('\n');
            }
        }
        List<String> notes = notes(notesStore);
        if (!notes.isEmpty()) {
            sb.append("\nWhat the user taught or corrected (follow these):\n");
            for (int i = Math.max(0, notes.size() - 40); i < notes.size(); i++) sb.append("- ").append(notes.get(i)).append('\n');
        }
        if (skillsSummary != null && !skillsSummary.isEmpty()) sb.append("\nSaved Teachable Skills: ").append(skillsSummary).append('\n');
        if (recentTurns != null && !recentTurns.isEmpty()) sb.append("\nEarlier conversation (saved on this phone, including before the app was closed):\n").append(recentTurns);
        return sb.toString();
    }
}
