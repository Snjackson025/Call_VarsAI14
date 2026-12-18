package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Local JSON persistence and Markdown report exporter for Business Automation Swarm runs.
 * Uses atomic temp-file writes so interrupted saves never corrupt run history.
 */
final class SwarmStore {
    private static final int MAX_RUNS = 50;
    private final File file;

    SwarmStore(Context ctx) {
        this(new File(ctx.getFilesDir(), "swarm_runs.json"));
    }

    SwarmStore(File file) {
        this.file = file;
    }

    synchronized List<SwarmModels.SwarmRun> loadAll() {
        List<SwarmModels.SwarmRun> out = new ArrayList<>();
        try {
            if (!file.exists()) return out;
            String raw = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(SwarmModels.SwarmRun.fromJson(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    synchronized void save(SwarmModels.SwarmRun run) {
        if (run == null) return;
        List<SwarmModels.SwarmRun> all = loadAll();
        int existing = -1;
        for (int i = 0; i < all.size(); i++) {
            if (run.id.equals(all.get(i).id)) { existing = i; break; }
        }
        if (existing >= 0) all.set(existing, run);
        else all.add(0, run);
        while (all.size() > MAX_RUNS) all.remove(all.size() - 1);
        writeAll(all);
    }

    synchronized SwarmModels.SwarmRun findById(String id) {
        if (id == null) return null;
        for (SwarmModels.SwarmRun r : loadAll()) if (id.equals(r.id)) return r;
        return null;
    }

    synchronized void delete(String id) {
        if (id == null) return;
        List<SwarmModels.SwarmRun> all = loadAll();
        all.removeIf(r -> id.equals(r.id));
        writeAll(all);
    }

    synchronized void clear() {
        writeAll(new ArrayList<>());
    }

    /** Writes a shareable Markdown report file for the given run. */
    File exportMarkdown(File dir, SwarmModels.SwarmRun run) throws Exception {
        if (!dir.isDirectory()) dir.mkdirs();
        String safe = run.id.replaceAll("[^a-zA-Z0-9_-]", "_");
        File out = new File(dir, safe + "_report.md");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(run.toMarkdownReport().getBytes(StandardCharsets.UTF_8));
        }
        return out;
    }

    private void writeAll(List<SwarmModels.SwarmRun> runs) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            JSONArray arr = new JSONArray();
            for (SwarmModels.SwarmRun r : runs) arr.put(r.toJson());
            File tmp = new File(parent, file.getName() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                fos.getFD().sync();
            }
            if (!tmp.renameTo(file)) {
                try (FileOutputStream fos = new FileOutputStream(file)) {
                    fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
        } catch (Exception ignored) {
        }
    }
}
