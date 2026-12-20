package com.snjackson.callvars;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** v4.9.11: classifies workspace files for the interactive Workspace browser. Pure JVM-testable. */
final class WorkspaceFiles {
    private WorkspaceFiles() {}

    enum Kind { VIDEO, AUDIO, IMAGE, TEXT, PROJECT, OTHER }

    static final class Item {
        final File file;
        final String rel;
        final Kind kind;
        Item(File file, String rel, Kind kind) { this.file = file; this.rel = rel; this.kind = kind; }
    }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static Kind kind(String rel) {
        String name = rel.substring(rel.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.equals("project.json")) return Kind.PROJECT;
        switch (ext(name)) {
            case "mp4": case "mov": case "webm": case "mkv": case "3gp": return Kind.VIDEO;
            case "wav": case "mp3": case "m4a": case "aac": case "ogg": return Kind.AUDIO;
            case "png": case "jpg": case "jpeg": case "webp": case "gif": return Kind.IMAGE;
            case "txt": case "json": case "md": case "csv": case "srt": case "html": case "htm": case "js": case "css": case "xml": return Kind.TEXT;
            default: return Kind.OTHER;
        }
    }

    static String badge(Kind k) {
        switch (k) {
            case VIDEO: return "VIDEO";
            case AUDIO: return "AUDIO";
            case IMAGE: return "IMAGE";
            case PROJECT: return "VIDEO PROJECT";
            case TEXT: return "SCRIPT / TEXT";
            default: return "FILE";
        }
    }

    static String mime(String name) {
        switch (ext(name)) {
            case "mp4": return "video/mp4";
            case "mov": return "video/quicktime";
            case "webm": return "video/webm";
            case "mkv": return "video/x-matroska";
            case "3gp": return "video/3gpp";
            case "wav": return "audio/wav";
            case "mp3": return "audio/mpeg";
            case "m4a": return "audio/mp4";
            case "aac": return "audio/aac";
            case "ogg": return "audio/ogg";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "webp": return "image/webp";
            case "gif": return "image/gif";
            case "json": return "application/json";
            case "html": case "htm": return "text/html";
            case "csv": return "text/csv";
            default: return kind(name) == Kind.TEXT ? "text/plain" : "application/octet-stream";
        }
    }

    static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    static int rank(Kind k) {
        switch (k) {
            case VIDEO: return 0;
            case PROJECT: return 1;
            case AUDIO: return 2;
            case IMAGE: return 3;
            case TEXT: return 4;
            default: return 5;
        }
    }

    static void sort(List<Item> items) {
        items.sort((x, y) -> {
            int r = Integer.compare(rank(x.kind), rank(y.kind));
            if (r != 0) return r;
            return Long.compare(y.file.lastModified(), x.file.lastModified());
        });
    }

    static List<Item> list(File root) {
        List<Item> out = new ArrayList<>();
        walk(root, "", out, 0);
        sort(out);
        return out;
    }

    private static void walk(File dir, String prefix, List<Item> out, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth > 8) return;
        for (File k : kids) {
            String rel = prefix + k.getName();
            if (k.isDirectory()) walk(k, rel + "/", out, depth + 1);
            else out.add(new Item(k, rel, kind(rel)));
        }
    }

    static String folder(String rel) {
        int i = rel.lastIndexOf('/');
        return i < 0 ? "" : rel.substring(0, i);
    }

    static File projectFor(File f) {
        File dir = f.isDirectory() ? f : f.getParentFile();
        if (dir == null) return null;
        File p = new File(dir, "project.json");
        return p.isFile() ? p : null;
    }

    static String readText(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    static void writeText(File f, String text) throws Exception {
        Files.write(f.toPath(), (text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
    }
}
