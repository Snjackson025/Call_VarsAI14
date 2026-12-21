package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 4.0 Creative Studio: a template library (starter presets + AI-generated templates), Dimension modes (3D scenes, 4D physics =
 * 3D + time, 5D-7D projected geometry), layered VFX, and Movie production: script -> scene breakdown and storyboard -> shot list
 * -> generated shots -> assembled cinematic cut with music, voiceover and titles. Assembly and on-device renders are free; cloud
 * generation uses the owner's Replicate credits and asks first with an estimated cost. Exports to the gallery and App links.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class CreativeStudio {
    static final String HONEST = "About dimensions: video is always 2D pictures over time. Here \u201C3D\u201D means real 3D scenes (x, y, z) with camera moves; "
            + "\u201C4D\u201D means 3D plus time with real physics (gravity, collisions, particles, cloth, fluid, motion blur, a physical camera); "
            + "\u201C5D\u20137D\u201D are visualizations of extra spatial dimensions: exact 5-, 6- and 7-dimensional shapes rotated in their own space and "
            + "projected down to 3D and then to the screen, as physics and geometry describe them. There's no \u201C4D\u20137D\u201D render format.";
    static final String COST_NOTE = "On-device renders and assembly are free. Pictures, video shots, depth maps, 3D models and music are made in the cloud on your "
            + "own Replicate account and cost your credits; you approve each one with an estimated cost first.";
    static final String[] KINDS = {"ai_video", "ai_image", "my_photo", "my_clip", "scene3d", "physics", "ndim", "ai_3d", "title_card"};
    static final String[] KIND_LABELS = {"AI video shot (cloud, paid)", "AI picture + camera move (cloud, paid)", "My photo + camera move", "My video clip",
            "3D scene (on device, free)", "4D physics: 3D + time (on device, free)", "5D\u20137D projection (on device, free)", "AI 3D model turntable (cloud, paid)", "Title card"};

    private final Activity a;
    private final Features.Host host;
    private final StudioGen gen;
    private final AppLinks links;
    CreateGallery create;   // v4.9.19
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private SpokenGuide guide;
    private JSONObject project;
    private File projectDir;
    private Dialog projectDialog;
    private java.util.function.Consumer<Uri> pickSink;
    static final int REQ_PICK = 7402;
    private androidx.media3.transformer.Transformer running;

    CreativeStudio(Activity a, Features.Host host, MediaGen media, AppLinks links) {
        this.a = a;
        this.host = host;
        this.gen = new StudioGen(a, media, host.prefs());
        this.links = links;
        create = new CreateGallery(a, this, host);
    }

    private void toast(String s) { a.runOnUiThread(() -> android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show()); }
    private void work(Runnable r) { bg.execute(() -> { try { r.run(); } catch (Exception e) { toast("Error: " + e.getMessage()); } }); }
    private File root() { File d = new File(host.tools().workspace(), "studio"); d.mkdirs(); return d; }

    // =========================================================================== Home

    void page() {
        create.show();   // v4.9.19: Creative Studio opens on the visual CREATE gallery
    }

    void classicPage() {
        Dialog[] d = new Dialog[1];
        LinearLayout form = Ui.page(a, "Creative Studio", d);
        Ui.note(form, HONEST);
        Ui.note(form, COST_NOTE);
        form.addView(Ui.buttonRow(a, Ui.pill(a, "\uD83C\uDF99 Guide me", StoreHub.BLUE, v -> guideMe(null)), Ui.pill(a, "\uD83C\uDFAC New movie", StoreHub.GREEN, v -> newMovie(null, null, null))));
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Template library", StoreHub.BLUE, v -> library()), Ui.pill(a, "Dimension lab", StoreHub.ORANGE, v -> dimensionLab())));
        Ui.header(form, "My projects");
        File[] dirs = root().listFiles(f -> new File(f, "project.json").isFile());
        if (dirs == null || dirs.length == 0) Ui.note(form, "No projects yet. Start a New movie or pick a template.");
        else {
            Arrays.sort(dirs, (x, y) -> Long.compare(new File(y, "project.json").lastModified(), new File(x, "project.json").lastModified()));
            for (File f : dirs) {
                JSONObject p = load(f);
                if (p == null) continue;
                TextView t = Ui.label(a, "\uD83C\uDF9E " + p.optString("title") + "\n" + p.optString("aspect") + " \u00B7 " + p.optJSONArray("shots").length() + " shots"
                        + (new File(f, "final.mp4").isFile() ? " \u00B7 \u2705 assembled" : ""), 15, 0xFF111111);
                t.setPadding(0, Ui.dp(a, 9), 0, Ui.dp(a, 9));
                t.setOnClickListener(v -> { d[0].dismiss(); open(f); });
                form.addView(t);
            }
        }
        Ui.header(form, "Cloud models (your Replicate account)");
        SharedPrefsFields.add(form, host.prefs(), new String[][]{{"studio_image_model", "Picture model", StudioGen.IMAGE},
                {"studio_depth_model", "Depth model (parallax)", StudioGen.DEPTH}, {"studio_3d_model", "Image-to-3D model", StudioGen.MODEL3D}});
        Ui.note(form, "Video and music models and the Replicate token are in Settings, AI video and music.");
    }

    /** Tiny helper for editable model-name fields saved on change. */
    static final class SharedPrefsFields {
        static void add(LinearLayout form, android.content.SharedPreferences prefs, String[][] rows) {
            for (String[] r : rows) {
                EditText e = Ui.field(form, r[1], prefs.getString(r[0], r[2]), false);
                e.setOnFocusChangeListener((v, has) -> { if (!has) prefs.edit().putString(r[0], e.getText().toString().trim()).apply(); });
            }
        }
    }

    // =========================================================================== Projects

    static JSONObject load(File dir) {
        try (InputStream in = new FileInputStream(new File(dir, "project.json"))) {
            byte[] b = new byte[(int) new File(dir, "project.json").length()];
            int n = 0;
            while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
            JSONObject p = new JSONObject(new String(b, 0, n, "UTF-8"));
            if (p.optJSONArray("shots") == null) p.put("shots", new JSONArray());
            return p;
        } catch (Exception e) { return null; }
    }

    private void save() {
        if (project == null || projectDir == null) return;
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(projectDir, "project.json"))) {
            o.write(project.toString(2).getBytes("UTF-8"));
        } catch (Exception e) { toast("Couldn't save: " + e.getMessage()); }
    }

    void openProjectDir(File dir) { a.runOnUiThread(() -> open(dir)); }

    private void open(File dir) {
        projectDir = dir;
        project = load(dir);
        if (project == null) { toast("That project can't be read."); return; }
        projectPage();
    }

    /** New movie from a premise (and optional template). */
    void newMovie(String premise, String aspect, JSONObject template) {
        if (premise == null) {
            LinearLayout f = new LinearLayout(a);
            f.setOrientation(LinearLayout.VERTICAL);
            f.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), 0);
            EditText t = Ui.field(f, "Title", template == null ? "" : template.optString("name"), false);
            EditText pr = Ui.field(f, "What's it about? (premise, product, mood)", "", false);
            pr.setSingleLine(false);
            pr.setMinLines(3);
            String[] aspects = {"9:16 (TikTok, Reels, Shorts)", "16:9 (YouTube, TV)", "1:1 (feed)"};
            int[] pick = {template != null && "16:9".equals(template.optString("aspect")) ? 1 : template != null && "1:1".equals(template.optString("aspect")) ? 2 : 0};
            new AlertDialog.Builder(a).setTitle(template == null ? "New movie" : "New from \u201C" + template.optString("name") + "\u201D").setView(f)
                    .setSingleChoiceItems(aspects, pick[0], (d, w) -> pick[0] = w)
                    .setPositiveButton("Create", (d, w) -> create(t.getText().toString().trim(), pr.getText().toString().trim(), new String[]{"9:16", "16:9", "1:1"}[pick[0]], template))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        create("", premise, aspect == null ? "9:16" : aspect, template);
    }

    private void create(String title, String premise, String aspect, JSONObject template) {
        try {
            String id = "movie-" + System.currentTimeMillis();
            projectDir = new File(root(), id);
            projectDir.mkdirs();
            project = new JSONObject().put("id", id).put("title", title.isEmpty() ? (premise.isEmpty() ? "Untitled movie" : Ui.clip(premise, 40).replace("\n[truncated]", "")) : title)
                    .put("aspect", aspect).put("premise", premise).put("script", "").put("created", System.currentTimeMillis())
                    .put("shots", new JSONArray()).put("music", new JSONObject().put("prompt", "cinematic, emotional, modern"));
            if (template != null) {
                JSONArray ts = template.optJSONArray("shots");
                String product = premise.isEmpty() ? "your product" : premise;
                if (ts != null) for (int i = 0; i < ts.length(); i++) project.getJSONArray("shots").put(new JSONObject(ts.getJSONObject(i).toString().replace("{product}", jsonSafe(product))));
                if (template.has("music")) project.getJSONObject("music").put("prompt", template.optString("music"));
                project.put("template", template.optString("name"));
            }
            save();
            HistoryDb.get(a).session("studio", "Studio: new movie \u201C" + project.optString("title") + "\u201D", "Premise: " + premise + "\nAspect " + aspect
                    + (template == null ? "" : "\nTemplate: " + template.optString("name")), "Movie");
            projectPage();
        } catch (Exception e) { toast(e.getMessage()); }
    }

    private static String jsonSafe(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " "); }

    // =========================================================================== Movie production page

    void projectPage() {
        if (projectDialog != null) projectDialog.dismiss();
        Dialog[] d = new Dialog[1];
        LinearLayout form = Ui.page(a, project.optString("title"), d);
        projectDialog = d[0];
        JSONArray shots = project.optJSONArray("shots");
        double secs = 0, cost = 0;
        for (int i = 0; i < shots.length(); i++) { JSONObject s = shots.optJSONObject(i); secs += s.optDouble("duration", 4); cost += shotCost(s); }
        Ui.note(form, project.optString("aspect") + " \u00B7 " + shots.length() + " shots \u00B7 " + Math.round(secs) + " s \u00B7 cloud generation still to do: "
                + StudioGen.money(cost));
        form.addView(Ui.buttonRow(a, Ui.pill(a, "\uD83C\uDF99 Guide me", StoreHub.BLUE, v -> guideMe(project)), Ui.pill(a, "Delete project", StoreHub.RED, v -> deleteProject(d[0]))));
        // 4.4.3: report AI-written script, shots or generated media in this project (Google Play AI-content policy).
        form.addView(Ui.buttonRow(a, Ui.pill(a, "\u2691 Report AI content", StoreHub.GRAY, v -> AiReport.show(a, "Creative Studio",
                "Project: " + project.optString("title") + "\nScript: " + Ui.clip(project.optString("script"), 2500), null))));
        Ui.header(form, "1 \u00B7 Script");
        EditText premise = Ui.field(form, "Premise", project.optString("premise"), false);
        EditText script = Ui.field(form, "Script", project.optString("script"), false);
        script.setSingleLine(false);
        script.setMinLines(4);
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Write it with AI", StoreHub.BLUE, v -> { keep(premise, script); writeScript(); }),
                Ui.pill(a, "Save", StoreHub.GRAY, v -> { keep(premise, script); save(); toast("Saved."); })));
        Ui.header(form, "2 \u00B7 Scene breakdown & storyboard");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Break into scenes & shots", StoreHub.BLUE, v -> { keep(premise, script); breakdown(); }),
                Ui.pill(a, "+ Add shot", StoreHub.GREEN, v -> editShot(-1))));
        Ui.header(form, "3 \u00B7 Shot list");
        if (shots.length() == 0) Ui.note(form, "No shots yet. Break the script down, add shots, or start from a template.");
        for (int i = 0; i < shots.length(); i++) shotRow(form, i, shots.optJSONObject(i));
        Ui.header(form, "4 \u00B7 Generate shots");
        Ui.note(form, "Cloud shots ask your approval one by one with an estimated cost. On-device 3D, 4D and 5D\u20137D shots need nothing.");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Generate what's missing", StoreHub.ORANGE, v -> generateAll())));
        Ui.header(form, "5 \u00B7 Sound");
        JSONObject music = project.optJSONObject("music");
        Ui.note(form, "Music: " + (music != null && new File(music.optString("file")).isFile() ? "\u2705 " + new File(music.optString("file")).getName() : "none yet")
                + " \u00B7 Voiceover lines: " + voCount());
        form.addView(Ui.buttonRow(a, Ui.pill(a, "AI music (paid)", StoreHub.BLUE, v -> makeMusic()), Ui.pill(a, "My audio file", StoreHub.GRAY, v -> pickAudio()),
                Ui.pill(a, "Make voiceover", StoreHub.GRAY, v -> makeVoiceover())));
        Ui.header(form, "6 \u00B7 Assemble");
        File fin = new File(projectDir, "final.mp4");
        if (fin.isFile()) Ui.note(form, "\u2705 Assembled: " + fin.getName() + " (" + fin.length() / 1024 + " KB)");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Assemble the cut", StoreHub.GREEN, v -> assemble()), Ui.pill(a, "Play", StoreHub.GRAY, v -> play(fin))));
        Ui.header(form, "7 \u00B7 Export");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Save to gallery", StoreHub.BLUE, v -> work(() -> toast(toGallery(fin)))),
                Ui.pill(a, "Send to CapCut", StoreHub.GREEN, v -> work(() -> toast(toCapCut(fin)))), Ui.pill(a, "Share\u2026", StoreHub.GRAY, v -> share(fin))));
    }

    private void keep(EditText premise, EditText script) {
        try { project.put("premise", premise.getText().toString()).put("script", script.getText().toString()); } catch (Exception ignored) { }
    }

    private int voCount() {
        int n = 0;
        JSONArray s = project.optJSONArray("shots");
        for (int i = 0; i < s.length(); i++) if (!s.optJSONObject(i).optString("vo").isEmpty()) n++;
        return n;
    }

    private double shotCost(JSONObject s) {
        String k = s.optString("kind");
        boolean has = new File(s.optString("file")).isFile();
        if ("ai_video".equals(k) && !has) return gen.estimate("video", 6);
        if ("ai_image".equals(k) && !has) return gen.estimate("image", 0) + ("parallax".equals(s.optString("move")) ? gen.estimate("depth", 0) : 0);
        if ("ai_3d".equals(k) && !has) return gen.estimate("image", 0) + gen.estimate("3d", 0);
        return 0;
    }

    private void shotRow(LinearLayout form, int i, JSONObject s) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
        ImageView iv = new ImageView(a);
        iv.setBackgroundColor(0xFF000000);
        row.addView(iv, new LinearLayout.LayoutParams(Ui.dp(a, 72), Ui.dp(a, 72)));
        TextView t = Ui.label(a, "  " + (i + 1) + ". " + label(s) + "\n  " + Ui.clip(s.optString("prompt", s.optJSONObject("title") == null ? "" : s.optJSONObject("title").optString("text")), 90)
                + "\n  " + s.optDouble("duration", 4) + " s" + (s.optString("vo").isEmpty() ? "" : " \u00B7 \uD83C\uDF99") + status(s), 13, 0xFF111111);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setOnClickListener(v -> editShot(i));
        form.addView(row);
        work(() -> {
            Bitmap b = StudioAssembler.preview(s, project.optString("aspect"), Math.min(1.2, s.optDouble("duration", 4) / 2), 160);
            a.runOnUiThread(() -> { if (b != null) iv.setImageBitmap(b); });
        });
    }

    private static String label(JSONObject s) {
        String k = s.optString("kind");
        switch (k) {
            case "scene3d": return "3D \u00B7 " + s.optString("scene", "city") + " \u00B7 " + s.optString("camera", "orbit");
            case "physics": return "4D physics \u00B7 " + s.optString("sim", "rigid");
            case "ndim": return s.optInt("dims", 4) + "D \u00B7 " + s.optString("shape", "cube") + " (projection)";
            case "ai_video": return "AI video";
            case "ai_image": return "AI picture \u00B7 " + s.optString("move", "ken_burns");
            case "ai_3d": return "AI 3D turntable";
            case "my_photo": return "My photo \u00B7 " + s.optString("move", "ken_burns");
            case "my_clip": return "My clip";
            default: return "Title card";
        }
    }

    private static String status(JSONObject s) {
        String k = s.optString("kind");
        if (k.startsWith("ai_") || k.startsWith("my_")) return new File(s.optString("file")).isFile() ? " \u00B7 \u2705 ready" : " \u00B7 \u23F3 to make";
        return " \u00B7 \u2705 renders on device";
    }

    // ---------------------------------------------------------------- Shot editor

    void editShot(int index) {
        try {
            JSONArray shots = project.getJSONArray("shots");
            JSONObject s = index >= 0 ? shots.getJSONObject(index) : new JSONObject().put("kind", "ai_image").put("duration", 4).put("move", "push_in");
            List<String> items = new ArrayList<>(Arrays.asList("Type: " + label(s), "Prompt / description", "Duration (" + s.optDouble("duration", 4) + " s)",
                    "Camera move", "Dimension / scene", "VFX layers", "Color grade (" + s.optString("grade", "none") + ")", "Transition (" + s.optString("transition", "fade") + ")",
                    "Title text", "Voiceover line", "Preview frame", "Make this shot now"));
            if (index >= 0) { items.add("Move up"); items.add("Delete shot"); }
            new AlertDialog.Builder(a).setTitle(index >= 0 ? "Shot " + (index + 1) : "New shot").setItems(items.toArray(new String[0]), (d, w) -> {
                try { shotAction(index, s, items.get(w)); } catch (Exception e) { toast(e.getMessage()); }
            }).setNegativeButton("Done", (d, w) -> {
                try { if (index < 0) shots.put(s); save(); projectPage(); } catch (Exception ignored) { }
            }).show();
        } catch (Exception e) { toast(e.getMessage()); }
    }

    private void shotAction(int index, JSONObject s, String what) throws Exception {
        Runnable back = () -> editShot(index >= 0 ? index : addAndIndex(s));
        if (what.startsWith("Type")) new AlertDialog.Builder(a).setTitle("Shot type").setItems(KIND_LABELS, (d, w) -> { put(s, "kind", KINDS[w]); if (KINDS[w].startsWith("my_")) pickMedia(s, back); else back.run(); }).show();
        else if (what.startsWith("Prompt")) text("Prompt or description", s.optString("prompt"), v -> { put(s, "prompt", v); back.run(); });
        else if (what.startsWith("Duration")) text("Seconds", String.valueOf(s.optDouble("duration", 4)), v -> { put(s, "duration", Math.max(0.5, Math.min(30, StoreHub.parse(v)))); back.run(); });
        else if (what.startsWith("Camera")) choose("Camera move", new String[]{"orbit", "dolly", "push_in", "crane", "handheld", "static", "ken_burns", "pan", "parallax (3D photo)"},
                v -> { if (v.startsWith("parallax")) put(s, "move", "parallax"); else if (v.equals("ken_burns") || v.equals("pan")) put(s, "move", v); else { put(s, "camera", v); if (v.equals("push_in")) put(s, "move", "push_in"); } back.run(); });
        else if (what.startsWith("Dimension")) dimensionPicker(s, back);
        else if (what.startsWith("VFX")) vfxPicker(s, back);
        else if (what.startsWith("Color")) choose("Color grade", new String[]{"none", "teal_orange", "warm", "cool", "noir", "vivid"}, v -> { put(s, "grade", v); back.run(); });
        else if (what.startsWith("Transition")) choose("Transition in", new String[]{"fade", "flash", "hypercube", "none"}, v -> { put(s, "transition", v); back.run(); });
        else if (what.startsWith("Title")) text("Title on screen (empty for none)", s.optJSONObject("title") == null ? "" : s.optJSONObject("title").optString("text"), v -> {
            try { s.put("title", v.isEmpty() ? JSONObject.NULL : new JSONObject().put("text", v).put("style", "cinematic")); } catch (Exception ignored) { }
            back.run();
        });
        else if (what.startsWith("Voiceover")) text("Voiceover line", s.optString("vo"), v -> { put(s, "vo", v); back.run(); });
        else if (what.startsWith("Preview")) work(() -> {
            Bitmap b = StudioAssembler.preview(s, project.optString("aspect"), Math.min(2, s.optDouble("duration", 4) * 0.6), 540);
            a.runOnUiThread(() -> { ImageView iv = new ImageView(a); iv.setAdjustViewBounds(true); iv.setImageBitmap(b);
                new AlertDialog.Builder(a).setTitle(label(s)).setView(iv).setPositiveButton("OK", (x, y) -> back.run()).show(); });
        });
        else if (what.startsWith("Make")) { if (index < 0) addAndIndex(s); work(() -> { String r = makeShot(s); save(); toast(r); a.runOnUiThread(this::projectPage); }); }
        else if (what.equals("Move up") && index > 0) {
            JSONArray sh = project.getJSONArray("shots");
            JSONObject prev = sh.getJSONObject(index - 1);
            sh.put(index - 1, s); sh.put(index, prev);
            save(); projectPage();
        } else if (what.startsWith("Delete")) { project.getJSONArray("shots").remove(index); save(); projectPage(); }
    }

    private int addAndIndex(JSONObject s) {
        JSONArray sh = project.optJSONArray("shots");
        for (int i = 0; i < sh.length(); i++) if (sh.optJSONObject(i) == s) return i;
        sh.put(s);
        save();
        return sh.length() - 1;
    }

    private static void put(JSONObject o, String k, Object v) { try { o.put(k, v); } catch (Exception ignored) { } }

    private void text(String title, String value, java.util.function.Consumer<String> then) {
        EditText e = new EditText(a);
        e.setText(value);
        new AlertDialog.Builder(a).setTitle(title).setView(e).setPositiveButton("OK", (d, w) -> then.accept(e.getText().toString().trim())).setNegativeButton("Cancel", null).show();
    }

    private void choose(String title, String[] options, java.util.function.Consumer<String> then) {
        new AlertDialog.Builder(a).setTitle(title).setItems(options, (d, w) -> then.accept(options[w])).show();
    }

    private void dimensionPicker(JSONObject s, Runnable back) {
        String[] modes = {"3D city (orbit)", "3D product turntable", "3D neon tunnel", "3D planets", "3D terrain flyover",
                "4D: rigid bodies + collisions", "4D: fire", "4D: smoke", "4D: sparks", "4D: cloth in wind", "4D: fluid",
                "5D: 5-cube", "6D: 6-cube", "7D: 7-cube", "4D: tesseract (4-cube)", "5D: 5-simplex", "6D: 6-orthoplex", "7D: 7-orthoplex"};
        new AlertDialog.Builder(a).setTitle("Dimension mode").setItems(modes, (d, w) -> {
            String m = modes[w];
            if (m.startsWith("3D")) {
                put(s, "kind", "scene3d");
                put(s, "scene", m.contains("turntable") ? "turntable" : m.contains("tunnel") ? "tunnel" : m.contains("planets") ? "planets" : m.contains("terrain") ? "terrain" : "city");
            } else if (m.contains("cube") || m.contains("simplex") || m.contains("orthoplex") || m.contains("tesseract")) {
                put(s, "kind", "ndim");
                put(s, "dims", m.contains("tesseract") ? 4 : Integer.parseInt(m.substring(0, 1)));
                put(s, "shape", m.contains("simplex") ? "simplex" : m.contains("orthoplex") ? "orthoplex" : "cube");
            } else {
                put(s, "kind", "physics");
                put(s, "sim", m.contains("rigid") ? "rigid" : m.contains("fire") ? "fire" : m.contains("smoke") ? "smoke" : m.contains("sparks") ? "sparks" : m.contains("cloth") ? "cloth" : "fluid");
                put(s, "motion_blur", true);
            }
            back.run();
        }).show();
    }

    private void vfxPicker(JSONObject s, Runnable back) {
        String[] fx = {"fire", "sparks", "smoke", "ndim (hypercube element)", "light_leak", "grain", "vignette", "letterbox"};
        JSONArray cur = s.optJSONArray("vfx");
        boolean[] on = new boolean[fx.length];
        for (int i = 0; i < fx.length; i++) if (cur != null) for (int k = 0; k < cur.length(); k++) if (fx[i].startsWith(cur.optString(k))) on[i] = true;
        new AlertDialog.Builder(a).setTitle("VFX layers").setMultiChoiceItems(fx, on, (d, w, c) -> on[w] = c).setPositiveButton("OK", (d, w) -> {
            JSONArray out = new JSONArray();
            for (int i = 0; i < fx.length; i++) if (on[i]) out.put(fx[i].split(" ")[0]);
            put(s, "vfx", out);
            back.run();
        }).show();
    }

    private void pickMedia(JSONObject s, Runnable back) {
        boolean clip = "my_clip".equals(s.optString("kind"));
        pickSink = u -> work(() -> {
            try {
                File f = new File(projectDir, "media/" + (clip ? "clip-" : "photo-") + System.currentTimeMillis() + (clip ? ".mp4" : ".jpg"));
                f.getParentFile().mkdirs();
                try (InputStream in = a.getContentResolver().openInputStream(u); OutputStream o = new java.io.FileOutputStream(f)) {
                    byte[] b = new byte[65536]; int n;
                    while ((n = in.read(b)) > 0) o.write(b, 0, n);
                }
                put(s, "file", f.getPath());
                save();
                a.runOnUiThread(back);
            } catch (Exception e) { toast(e.getMessage()); }
        });
        a.startActivityForResult(PhotoPicker.intent(a, clip ? PhotoPicker.VIDEOS : PhotoPicker.IMAGES, 1), REQ_PICK);   // 4.4.3: system photo picker
    }

    private void pickAudio() {
        pickSink = u -> work(() -> {
            try {
                File f = new File(projectDir, "media/music-" + System.currentTimeMillis() + ".m4a");
                f.getParentFile().mkdirs();
                try (InputStream in = a.getContentResolver().openInputStream(u); OutputStream o = new java.io.FileOutputStream(f)) {
                    byte[] b = new byte[65536]; int n;
                    while ((n = in.read(b)) > 0) o.write(b, 0, n);
                }
                project.getJSONObject("music").put("file", f.getPath());
                save();
                a.runOnUiThread(this::projectPage);
            } catch (Exception e) { toast(e.getMessage()); }
        });
        a.startActivityForResult(Intent.createChooser(new Intent(Intent.ACTION_GET_CONTENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE), "Music"), REQ_PICK);
    }

    boolean onResult(int req, int res, Intent data) {
        if (create.onResult(req, res, data)) return true;
        if (req != REQ_PICK) return false;
        java.util.function.Consumer<Uri> s = pickSink;
        pickSink = null;
        if (res == Activity.RESULT_OK && data != null && data.getData() != null && s != null) s.accept(data.getData());
        return true;
    }

    // ---------------------------------------------------------------- AI steps

    void writeScript() {
        toast("Writing the script\u2026");
        work(() -> {
            String premise = project.optString("premise");
            String text;
            try {
                text = StoreAgent.complete(a, "You are a screenwriter for short films and ads. Write a tight script for a " + target() + " video: numbered scenes, "
                        + "each with a one-line visual description and any voiceover or on-screen text. Cinematic, honest, no copyrighted characters.", premise);
            } catch (Exception e) { toast("Script needs the AI key in Settings (or write it yourself): " + e.getMessage()); return; }
            put(project, "script", text);
            save();
            a.runOnUiThread(this::projectPage);
        });
    }

    private String target() {
        String asp = project.optString("aspect");
        return ("16:9".equals(asp) ? "widescreen" : "1:1".equals(asp) ? "square" : "vertical") + " ";
    }

    /** Script -> scenes -> shots with types, prompts, cameras, VFX and voiceover. */
    void breakdown() {
        toast("Breaking it into shots\u2026");
        work(() -> {
            String script = project.optString("script").isEmpty() ? project.optString("premise") : project.optString("script");
            JSONArray shots = null;
            try {
                if (StoreAgent.aiReady(a)) {
                    String r = StoreAgent.complete(a, "Turn this script into a shot list for a " + target() + "video. Return ONLY JSON {\"shots\":[...]}. Each shot: "
                            + "{\"scene\":1,\"kind\":one of ai_video|ai_image|scene3d|physics|ndim|title_card, \"prompt\":detailed visual prompt for an image/video model, "
                            + "\"duration\":2-6, \"camera\":orbit|dolly|push_in|crane|handheld|static, \"move\":ken_burns|push_in|pan|parallax (for ai_image), "
                            + "\"vfx\":[any of fire,sparks,smoke,ndim,light_leak,grain,vignette,letterbox], \"grade\":none|teal_orange|warm|cool|noir|vivid, "
                            + "\"transition\":fade|flash|hypercube, \"vo\":voiceover line or \"\", \"title\":{\"text\":on-screen text} or null, "
                            + "and for scene3d \"scene\":city|turntable|tunnel|planets|terrain, for physics \"sim\":rigid|fire|smoke|sparks|cloth|fluid, "
                            + "for ndim \"dims\":4-7 and \"shape\":cube|simplex|orthoplex}. Prefer ai_image for most shots (cheap), ai_video for 1-3 key moments, "
                            + "and on-device kinds (scene3d, physics, ndim, title_card) for VFX moments, intros and titles. 6 to 12 shots.", script);
                    shots = new JSONObject(r.substring(r.indexOf('{'), r.lastIndexOf('}') + 1)).getJSONArray("shots");
                }
            } catch (Exception e) { toast("AI breakdown failed (" + e.getMessage() + "); using a simple one."); }
            if (shots == null) {
                shots = new JSONArray();
                int n = 0;
                for (String para : script.split("\\n\\s*\\n|\\n(?=\\d+[.)])")) {
                    String p = para.trim();
                    if (p.isEmpty()) continue;
                    try { shots.put(new JSONObject().put("scene", ++n).put("kind", "ai_image").put("prompt", Ui.clip(p, 300)).put("duration", 4).put("move", n % 2 == 0 ? "pan" : "push_in").put("vo", "")); }
                    catch (Exception ignored) { }
                    if (n >= 12) break;
                }
                try { shots.put(0, new JSONObject().put("kind", "title_card").put("duration", 3).put("title", new JSONObject().put("text", project.optString("title")).put("style", "cinematic"))
                        .put("vfx", new JSONArray().put("ndim").put("letterbox")).put("dims", 5)); } catch (Exception ignored) { }
            }
            put(project, "shots", shots);
            save();
            HistoryDb.get(a).session("studio", "Studio: shot list for \u201C" + project.optString("title") + "\u201D", shots.length() + " shots\n" + Ui.clip(script, 3000), "Movie");
            a.runOnUiThread(this::projectPage);
        });
    }

    /** Makes one shot's cloud media (with approval) or confirms it renders on the phone. */
    String makeShot(JSONObject s) {
        String k = s.optString("kind");
        File media = new File(projectDir, "media");
        media.mkdirs();
        try {
            if (!(k.startsWith("ai_"))) return "This shot " + (k.startsWith("my_") ? "uses your own media." : "renders on the phone; nothing to generate.");
            if (new File(s.optString("file")).isFile() && !("ai_image".equals(k) && "parallax".equals(s.optString("move")) && s.optString("depth_file").isEmpty()))
                return "Already made.";
            if (!gen.ready()) return "Add your Replicate token in Settings, AI video and music, first.";
            String asp = project.optString("aspect");
            String prompt = s.optString("prompt", project.optString("premise"));
            if ("ai_image".equals(k)) {
                if (!new File(s.optString("file")).isFile()) {
                    String[] r = gen.image(prompt + ", cinematic lighting, high detail", asp, new File(media, "shot-" + System.currentTimeMillis() + ".png"));
                    s.put("file", r[0]).put("image_url", r[1]).put("image_url_at", System.currentTimeMillis());
                }
                if ("parallax".equals(s.optString("move")) && s.optString("depth_file").isEmpty()) {
                    String ref = fresh(s) ? s.optString("image_url") : StudioGen.dataUrl(new File(s.optString("file")));
                    s.put("depth_file", gen.depth(ref, new File(media, "depth-" + System.currentTimeMillis() + ".png")).getPath());
                }
                return "Picture ready.";
            }
            if ("ai_video".equals(k)) {
                File v = gen.video(prompt + ", cinematic", fresh(s) ? s.optString("image_url") : null, new File(media, "shot-" + System.currentTimeMillis() + ".mp4"));
                s.put("file", v.getPath());
                return "Video shot ready.";
            }
            if ("ai_3d".equals(k)) {
                String ref;
                if (fresh(s)) ref = s.optString("image_url");
                else {
                    String[] r = gen.image(prompt + ", single object centered, plain background", "1:1", new File(media, "obj-" + System.currentTimeMillis() + ".png"));
                    ref = r[1];
                }
                s.put("file", gen.model3d(ref, new File(media, "turntable-" + System.currentTimeMillis() + ".mp4")).getPath());
                return "3D turntable ready.";
            }
        } catch (Exception e) { return "Shot not made: " + e.getMessage(); }
        return "Nothing to do.";
    }

    private static boolean fresh(JSONObject s) {
        return !s.optString("image_url").isEmpty() && System.currentTimeMillis() - s.optLong("image_url_at") < 50 * 60000L;
    }

    void generateAll() {
        work(() -> {
            JSONArray shots = project.optJSONArray("shots");
            int made = 0, skipped = 0;
            for (int i = 0; i < shots.length(); i++) {
                JSONObject s = shots.optJSONObject(i);
                if (!s.optString("kind").startsWith("ai_")) continue;
                String r = makeShot(s);
                save();
                if (r.contains("ready")) made++; else if (!r.startsWith("Already")) skipped++;
                if (r.startsWith("Add your Replicate")) { toast(r); break; }
            }
            toast(made + " shot(s) made" + (skipped > 0 ? ", " + skipped + " not made (not approved or failed)" : "") + ".");
            a.runOnUiThread(this::projectPage);
        });
    }

    void makeMusic() {
        work(() -> {
            if (!gen.ready()) { toast("Add your Replicate token in Settings, AI video and music, first."); return; }
            double secs = 0;
            JSONArray sh = project.optJSONArray("shots");
            for (int i = 0; i < sh.length(); i++) secs += sh.optJSONObject(i).optDouble("duration", 4);
            try {
                JSONObject m = project.getJSONObject("music");
                File f = gen.music(m.optString("prompt", "cinematic score"), (int) Math.min(30, Math.max(8, secs)), new File(projectDir, "media/music-" + System.currentTimeMillis() + ".mp3"));
                m.put("file", f.getPath());
                save();
                toast("Music ready" + (secs > 30 ? " (30 s, it loops under longer cuts)." : "."));
            } catch (Exception e) { toast(e.getMessage()); }
            a.runOnUiThread(this::projectPage);
        });
    }

    void makeVoiceover() {
        toast("Recording the voiceover on the phone\u2026");
        work(() -> {
            try {
                JSONArray sh = project.optJSONArray("shots"), files = new JSONArray();
                long at = 0;
                for (int i = 0; i < sh.length(); i++) {
                    JSONObject s = sh.optJSONObject(i);
                    String vo = s.optString("vo");
                    if (!vo.isEmpty()) {
                        File f = StudioGen.speakToFile(a, vo, new File(projectDir, "media/vo-" + i + ".wav"));
                        files.put(new JSONObject().put("file", f.getPath()).put("at_ms", at + 250));
                    }
                    at += Math.round(s.optDouble("duration", 4) * 1000);
                }
                project.put("voiceover_files", files);
                save();
                toast(files.length() == 0 ? "No voiceover lines yet: add them to shots." : files.length() + " voiceover line(s) ready.");
            } catch (Exception e) { toast(e.getMessage()); }
            a.runOnUiThread(this::projectPage);
        });
    }

    // ---------------------------------------------------------------- Assemble, play, export

    void assemble() {
        File out = new File(projectDir, "final.mp4");
        AlertDialog prog = new AlertDialog.Builder(a).setTitle("Assembling on the phone").setMessage("Starting\u2026")
                .setNegativeButton("Cancel", (d, w) -> { if (running != null) running.cancel(); }).show();
        File tmp = new File(projectDir, "final-tmp.mp4");
        VideoFix.ensureMusicBed(project, projectDir);   // v4.9.24: free ambient bed when no music was added
        running = StudioAssembler.assemble(a, project, tmp, pct -> prog.setMessage(pct + "% \u00B7 drawing VFX and encoding 720p H.264"), (f, err) -> {
            prog.dismiss();
            running = null;
            if (err != null) { toast("Assembly failed: " + err); return; }
            out.delete();
            tmp.renameTo(out);
            HistoryDb.get(a).session("studio", "Studio: assembled \u201C" + project.optString("title") + "\u201D", out.getPath(), "Movie");
            toast("Assembled: " + out.getName());
            projectPage();
            play(out);
        });
    }

    void play(File f) {
        if (f == null || !f.isFile()) { toast("Assemble the cut first."); return; }
        Ui.playVideo(a, Uri.fromFile(f));
    }

    /** Saves to the gallery (Movies/CallVars) without any storage permission (Android 10+). */
    String toGallery(File f) {
        if (f == null || !f.isFile()) return "Assemble the cut first.";
        if (Build.VERSION.SDK_INT < 29) return "Saving straight to the gallery needs Android 10 or newer; use Share and pick your gallery or Files.";
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, project.optString("title").replaceAll("[^A-Za-z0-9 _-]", "") + "-" + System.currentTimeMillis() + ".mp4");
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/CallVars");
            v.put(MediaStore.Video.Media.IS_PENDING, 1);
            Uri u = a.getContentResolver().insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            try (OutputStream o = a.getContentResolver().openOutputStream(u); InputStream in = new FileInputStream(f)) {
                byte[] b = new byte[65536]; int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
            v.clear();
            v.put(MediaStore.Video.Media.IS_PENDING, 0);
            a.getContentResolver().update(u, v, null, null);
            return "Saved to your gallery in Movies/CallVars.";
        } catch (Exception e) { return "Couldn't save to the gallery: " + e.getMessage(); }
    }

    String toCapCut(File f) {
        if (f == null || !f.isFile()) return "Assemble the cut first.";
        String pkg = links.resolve("capcut");
        if (pkg == null) pkg = links.forRole("Ads & video");
        return links.share(pkg, project.optString("title"), java.util.Collections.singletonList(f));
    }

    private void share(File f) {
        if (f == null || !f.isFile()) { toast("Assemble the cut first."); return; }
        links.share(null, project.optString("title"), java.util.Collections.singletonList(f));
    }

    private void deleteProject(Dialog d) {
        new AlertDialog.Builder(a).setTitle("Delete \u201C" + project.optString("title") + "\u201D?").setMessage("Its shots and renders on this phone are deleted.")
                .setPositiveButton("Delete", (x, y) -> { deleteTree(projectDir); d.dismiss(); project = null; page(); }).setNegativeButton("Cancel", null).show();
    }

    private static void deleteTree(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File c : k) deleteTree(c);
        f.delete();
    }

    // =========================================================================== Template library

    static JSONArray starterTemplates() {
        try {
            return new JSONArray("[" +
                    "{\"name\":\"15-second product ad\",\"category\":\"Ad templates\",\"aspect\":\"9:16\",\"music\":\"upbeat modern pop, punchy\",\"shots\":[" +
                    "{\"kind\":\"title_card\",\"duration\":2,\"title\":{\"text\":\"Wait for it\",\"style\":\"neon\"},\"vfx\":[\"sparks\"],\"transition\":\"flash\"}," +
                    "{\"kind\":\"ai_image\",\"duration\":3,\"move\":\"push_in\",\"prompt\":\"hero shot of {product}, studio lighting, glossy reflections\",\"vfx\":[\"light_leak\"],\"vo\":\"Meet {product}.\"}," +
                    "{\"kind\":\"scene3d\",\"scene\":\"turntable\",\"camera\":\"orbit\",\"duration\":4,\"title\":{\"text\":\"Made to last\",\"style\":\"bold\",\"position\":\"lower\"}}," +
                    "{\"kind\":\"ai_image\",\"duration\":3,\"move\":\"pan\",\"prompt\":\"{product} in everyday use, happy customer, natural light\",\"vo\":\"Everyday, made easy.\"}," +
                    "{\"kind\":\"title_card\",\"duration\":3,\"title\":{\"text\":\"Shop now\",\"sub\":\"Link in bio\",\"style\":\"bold\"},\"vfx\":[\"vignette\"]}]}," +
                    "{\"name\":\"Sale announcement\",\"category\":\"Social posts\",\"aspect\":\"1:1\",\"music\":\"energetic electronic\",\"shots\":[" +
                    "{\"kind\":\"physics\",\"sim\":\"sparks\",\"duration\":3,\"title\":{\"text\":\"SALE\",\"style\":\"neon\"},\"transition\":\"flash\"}," +
                    "{\"kind\":\"ai_image\",\"duration\":3,\"move\":\"push_in\",\"prompt\":\"{product} on a colorful backdrop, flat lay\",\"title\":{\"text\":\"Up to 20% off\",\"style\":\"bold\",\"position\":\"lower\"}}," +
                    "{\"kind\":\"title_card\",\"duration\":2,\"title\":{\"text\":\"This week only\",\"style\":\"bold\"}}]}," +
                    "{\"name\":\"UGC-style promo\",\"category\":\"Product promos\",\"aspect\":\"9:16\",\"music\":\"chill lo-fi\",\"shots\":[" +
                    "{\"kind\":\"my_photo\",\"duration\":3,\"move\":\"ken_burns\",\"title\":{\"text\":\"POV: you found it\",\"style\":\"bold\",\"position\":\"lower\"},\"vo\":\"Okay, I have to show you this.\"}," +
                    "{\"kind\":\"ai_image\",\"duration\":3,\"move\":\"parallax\",\"prompt\":\"{product} close-up on a desk, shallow depth of field\",\"vo\":\"It just works.\"}," +
                    "{\"kind\":\"my_clip\",\"duration\":4}," +
                    "{\"kind\":\"title_card\",\"duration\":2,\"title\":{\"text\":\"Get yours\",\"style\":\"bold\"}}]}," +
                    "{\"name\":\"Cinematic intro\",\"category\":\"Intros & titles\",\"aspect\":\"16:9\",\"music\":\"epic orchestral swell\",\"shots\":[" +
                    "{\"kind\":\"ndim\",\"dims\":4,\"shape\":\"cube\",\"duration\":4,\"grade\":\"teal_orange\",\"vfx\":[\"letterbox\",\"grain\"],\"transition\":\"fade\"}," +
                    "{\"kind\":\"title_card\",\"duration\":4,\"title\":{\"text\":\"{product}\",\"sub\":\"A new chapter\",\"style\":\"cinematic\"},\"vfx\":[\"light_leak\",\"letterbox\"]}]}," +
                    "{\"name\":\"Hypercube logo reveal\",\"category\":\"Intros & titles\",\"aspect\":\"16:9\",\"music\":\"deep cinematic hit\",\"shots\":[" +
                    "{\"kind\":\"ndim\",\"dims\":5,\"shape\":\"cube\",\"speed\":0.9,\"duration\":3,\"transition\":\"hypercube\"}," +
                    "{\"kind\":\"title_card\",\"duration\":3,\"title\":{\"text\":\"{product}\",\"style\":\"cinematic\"},\"vfx\":[\"ndim\",\"vignette\"],\"dims\":7}]}," +
                    "{\"name\":\"Movie trailer\",\"category\":\"Trailers\",\"aspect\":\"16:9\",\"music\":\"dark cinematic trailer, rising tension, big drums\",\"shots\":[" +
                    "{\"kind\":\"title_card\",\"duration\":2.5,\"title\":{\"text\":\"This winter\",\"style\":\"cinematic\"},\"vfx\":[\"letterbox\"]}," +
                    "{\"kind\":\"ai_video\",\"duration\":5,\"prompt\":\"wide establishing shot, {product}, moody dusk, cinematic\",\"grade\":\"teal_orange\",\"vfx\":[\"letterbox\",\"grain\"],\"vo\":\"Some stories change everything.\"}," +
                    "{\"kind\":\"ai_image\",\"duration\":3,\"move\":\"parallax\",\"prompt\":\"close-up of the hero's face, rim light, rain\",\"grade\":\"teal_orange\",\"vfx\":[\"letterbox\"]}," +
                    "{\"kind\":\"physics\",\"sim\":\"fire\",\"duration\":3,\"vfx\":[\"letterbox\"],\"transition\":\"flash\"}," +
                    "{\"kind\":\"ai_video\",\"duration\":5,\"prompt\":\"dramatic action moment, {product}, slow motion\",\"grade\":\"teal_orange\",\"vfx\":[\"letterbox\"],\"vo\":\"Nothing will be the same.\"}," +
                    "{\"kind\":\"title_card\",\"duration\":3,\"title\":{\"text\":\"{product}\",\"sub\":\"Coming soon\",\"style\":\"cinematic\"},\"vfx\":[\"letterbox\",\"light_leak\"]}]}," +
                    "{\"name\":\"Fire and embers\",\"category\":\"Scene presets\",\"aspect\":\"9:16\",\"shots\":[{\"kind\":\"physics\",\"sim\":\"fire\",\"duration\":5,\"motion_blur\":true,\"camera\":\"handheld\"}]}," +
                    "{\"name\":\"Tumbling objects\",\"category\":\"Scene presets\",\"aspect\":\"16:9\",\"shots\":[{\"kind\":\"physics\",\"sim\":\"rigid\",\"duration\":6,\"motion_blur\":true,\"camera\":\"orbit\"}]}," +
                    "{\"name\":\"Cloth in the wind\",\"category\":\"Scene presets\",\"aspect\":\"16:9\",\"shots\":[{\"kind\":\"physics\",\"sim\":\"cloth\",\"duration\":6,\"camera\":\"orbit\"}]}," +
                    "{\"name\":\"Fluid pool\",\"category\":\"Scene presets\",\"aspect\":\"16:9\",\"shots\":[{\"kind\":\"physics\",\"sim\":\"fluid\",\"duration\":6,\"camera\":\"crane\"}]}," +
                    "{\"name\":\"Neon tunnel\",\"category\":\"Scene presets\",\"aspect\":\"9:16\",\"shots\":[{\"kind\":\"scene3d\",\"scene\":\"tunnel\",\"duration\":5,\"vfx\":[\"grain\"]}]}," +
                    "{\"name\":\"Planets\",\"category\":\"Scene presets\",\"aspect\":\"16:9\",\"shots\":[{\"kind\":\"scene3d\",\"scene\":\"planets\",\"camera\":\"orbit\",\"duration\":6}]}," +
                    "{\"name\":\"Terrain flyover\",\"category\":\"Scene presets\",\"aspect\":\"16:9\",\"shots\":[{\"kind\":\"scene3d\",\"scene\":\"terrain\",\"duration\":6,\"grade\":\"warm\"}]}," +
                    "{\"name\":\"5D \\u2192 7D sequence\",\"category\":\"Dimensions\",\"aspect\":\"16:9\",\"shots\":[" +
                    "{\"kind\":\"ndim\",\"dims\":5,\"shape\":\"cube\",\"duration\":4,\"transition\":\"hypercube\"},{\"kind\":\"ndim\",\"dims\":6,\"shape\":\"orthoplex\",\"duration\":4},{\"kind\":\"ndim\",\"dims\":7,\"shape\":\"cube\",\"duration\":5}]}" +
                    "]");
        } catch (Exception e) { return new JSONArray(); }
    }

    private File templatesDir() { File d = new File(root(), "templates"); d.mkdirs(); return d; }

    List<JSONObject> templates() {
        List<JSONObject> out = new ArrayList<>();
        JSONArray s = starterTemplates();
        for (int i = 0; i < s.length(); i++) { JSONObject t = s.optJSONObject(i); put(t, "source", "Starter preset"); out.add(t); }
        File[] fs = templatesDir().listFiles();
        if (fs != null) for (File f : fs) {
            try (InputStream in = new FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                int n = in.read(b);
                JSONObject t = new JSONObject(new String(b, 0, Math.max(0, n), "UTF-8"));
                put(t, "source", "AI-generated");
                out.add(t);
            } catch (Exception ignored) { }
        }
        return out;
    }

    void library() {
        Dialog[] d = new Dialog[1];
        LinearLayout form = Ui.page(a, "Template library", d);
        Ui.note(form, "Starter presets plus templates your AI writes for you. Picking one starts a movie with its shots; you change anything after.");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "\u2728 Generate a template", StoreHub.GREEN, v -> generateTemplate(d[0]))));
        String cat = "";
        for (JSONObject t : templates()) {
            if (!t.optString("category").equals(cat)) { cat = t.optString("category"); Ui.header(form, cat); }
            TextView tv = Ui.label(a, t.optString("name") + "  \u00B7  " + t.optString("aspect") + "  \u00B7  " + t.optJSONArray("shots").length() + " shots  \u00B7  " + t.optString("source"), 15, 0xFF111111);
            tv.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
            tv.setOnClickListener(v -> { d[0].dismiss(); newMovie(null, null, t); });
            form.addView(tv);
        }
    }

    private void generateTemplate(Dialog page) {
        text("What should the template be for? (e.g. a 20 s Etsy jewelry ad, a gaming channel intro)", "", want -> work(() -> {
            try {
                String r = StoreAgent.complete(a, "Design a reusable video template. Return ONLY JSON {\"name\",\"category\" (Ad templates|Product promos|Social posts|"
                        + "Intros & titles|Trailers|Scene presets), \"aspect\" (9:16|16:9|1:1), \"music\" (mood prompt), \"shots\":[ shot objects with kind "
                        + "(ai_image|ai_video|scene3d|physics|ndim|title_card|my_photo|my_clip), duration, prompt (use {product} as the placeholder), camera, move, vfx, grade, "
                        + "transition, title {text, sub, style: cinematic|bold|neon, position}, vo; scene3d needs scene, physics needs sim, ndim needs dims 4-7 and shape ]}. "
                        + "Use cheap ai_image shots mostly and free on-device kinds for effects.", want);
                JSONObject t = new JSONObject(r.substring(r.indexOf('{'), r.lastIndexOf('}') + 1));
                if (t.optJSONArray("shots") == null || t.optJSONArray("shots").length() == 0) throw new Exception("The AI returned no shots.");
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(templatesDir(), "t-" + System.currentTimeMillis() + ".json"))) { o.write(t.toString(2).getBytes("UTF-8")); }
                toast("Added \u201C" + t.optString("name") + "\u201D to your library.");
                a.runOnUiThread(() -> { page.dismiss(); library(); });
            } catch (Exception e) { toast("Template not made: " + e.getMessage() + (StoreAgent.aiReady(a) ? "" : " (add your AI key in Settings)")); }
        }));
    }

    // =========================================================================== Dimension lab

    void dimensionLab() {
        Dialog[] d = new Dialog[1];
        LinearLayout form = Ui.page(a, "Dimension lab", d);
        Ui.note(form, HONEST);
        String[][] items = {
                {"3D", "Real 3D scenes (x, y, z): a city, a product turntable, a neon tunnel, planets, a terrain flyover, with orbit, dolly, crane, push-in and handheld camera moves."},
                {"4D", "3D + time with real physics at 240 steps a second: gravity, rigid bodies that collide and bounce, fire, smoke and sparks particles, cloth in the wind, a fluid pool, true motion blur and a camera with mass and spring."},
                {"5D", "The 5-cube (32 corners, 80 edges), 5-simplex and 5-orthoplex, turning in 10 planes of 5D space and projected 5D \u2192 4D \u2192 3D \u2192 screen."},
                {"6D", "The 6-cube (64 corners, 192 edges) and friends, turning in 15 planes, projected down to 3D."},
                {"7D", "The 7-cube (128 corners, 448 edges), turning in 21 planes of 7D space. Colors show where each edge sits in the extra dimensions."}};
        for (String[] it : items) {
            Ui.header(form, it[0]);
            Ui.note(form, it[1]);
            ImageView iv = new ImageView(a);
            iv.setAdjustViewBounds(true);
            form.addView(iv, new LinearLayout.LayoutParams(-1, Ui.dp(a, 180)));
            JSONObject shot = labShot(it[0]);
            work(() -> { Bitmap b = StudioAssembler.preview(shot, "16:9", 1.5, 480); a.runOnUiThread(() -> iv.setImageBitmap(b)); });
            form.addView(Ui.buttonRow(a, Ui.pill(a, "Render " + it[0] + " clip (free)", StoreHub.GREEN, v -> renderClip(shot, "16:9")),
                    Ui.pill(a, "Use in a movie", StoreHub.BLUE, v -> {
                        try { d[0].dismiss(); newMovie(null, null, new JSONObject().put("name", it[0] + " shot").put("aspect", "16:9").put("shots", new JSONArray().put(shot))); }
                        catch (Exception ignored) { }
                    })));
        }
    }

    static JSONObject labShot(String mode) {
        try {
            switch (mode) {
                case "3D": return new JSONObject().put("kind", "scene3d").put("scene", "city").put("camera", "orbit").put("duration", 6);
                case "4D": return new JSONObject().put("kind", "physics").put("sim", "rigid").put("motion_blur", true).put("duration", 6);
                default: return new JSONObject().put("kind", "ndim").put("dims", Integer.parseInt(mode.substring(0, 1))).put("shape", "cube").put("duration", 6);
            }
        } catch (Exception e) { return new JSONObject(); }
    }

    /** Renders one on-device shot to an MP4 (free) and plays it. */
    void renderClip(JSONObject shot, String aspect) {
        File out = new File(root(), "renders/" + shot.optString("kind") + "-" + System.currentTimeMillis() + ".mp4");
        AlertDialog prog = new AlertDialog.Builder(a).setTitle("Rendering on the phone").setMessage("Starting\u2026")
                .setNegativeButton("Cancel", (d, w) -> { if (running != null) running.cancel(); }).show();
        a.runOnUiThread(() -> running = StudioAssembler.renderShot(a, shot, aspect, out, p -> prog.setMessage(p + "%"), (f, err) -> {
            prog.dismiss();
            running = null;
            if (err != null) { toast("Render failed: " + err); return; }
            toast("Saved " + out.getName() + " in your workspace (studio/renders).");
            play(out);
        }));
    }

    // =========================================================================== Voice

    void guideMe(JSONObject p) {
        List<SpokenGuide.Step> steps = new ArrayList<>();
        if (p == null) {
            steps.add(new SpokenGuide.Step("Creative Studio", "Make ads, promos, social posts, intros, trailers and short movies. Pick a template, or start a new movie."));
            steps.add(new SpokenGuide.Step("Dimensions", "Three D means real 3D scenes. Four D means 3D plus time with real physics. Five to seven D are exact shapes from extra "
                    + "spatial dimensions, rotated and projected down so you can see them. They're visualizations, not a special video format.", "Open the Dimension lab", this::dimensionLab));
            steps.add(new SpokenGuide.Step("Costs", COST_NOTE));
            steps.add(new SpokenGuide.Step("Templates", "The library has starter presets, and I can write new templates for you.", "Open the library", this::library));
            steps.add(new SpokenGuide.Step("Start", "Say do it to start a new movie.", "New movie", () -> newMovie(null, null, null)));
        } else {
            steps.add(new SpokenGuide.Step("Script", "Step one, the script. Type a premise, and say do it for me to write the script with AI, or write it yourself.", "Write the script", this::writeScript));
            steps.add(new SpokenGuide.Step("Breakdown", "Step two, I break the script into scenes and shots, with a storyboard frame for each.", "Break it down", this::breakdown));
            steps.add(new SpokenGuide.Step("Shot list", "Step three, check the shot list. Tap any shot to change its type, camera, dimension, effects, title or voiceover."));
            steps.add(new SpokenGuide.Step("Generate", "Step four, I make the cloud shots. Each one asks you first with its estimated cost. Three D, four D and higher-dimension shots are free on the phone.",
                    "Generate shots", this::generateAll));
            steps.add(new SpokenGuide.Step("Sound", "Step five, sound. I can record the voiceover on the phone for free, and make music on Replicate if you approve.", "Make voiceover", this::makeVoiceover));
            steps.add(new SpokenGuide.Step("Assemble", "Step six, I assemble the cut on your phone with titles, effects, music and voiceover.", "Assemble", this::assemble));
            steps.add(new SpokenGuide.Step("Export", "Last, save it to your gallery or send it to CapCut.", "Send to CapCut", () -> work(() -> toast(toCapCut(new File(projectDir, "final.mp4"))))));
        }
        if (guide != null) guide.finish();
        guide = new SpokenGuide(a, p == null ? "Studio guide" : "Movie production", steps, (heard, g) -> {
            if (project != null) {
                if (heard.contains("assemble")) { a.runOnUiThread(this::assemble); return "Assembling now."; }
                if (heard.contains("generate")) { generateAll(); return "Generating the missing shots. Each one will ask you first."; }
                if (heard.contains("capcut")) { work(() -> toast(toCapCut(new File(projectDir, "final.mp4")))); return "Sending it to CapCut."; }
                if (heard.contains("gallery")) { work(() -> toast(toGallery(new File(projectDir, "final.mp4")))); return "Saving to your gallery."; }
            }
            if (heard.contains("cost") || heard.contains("price")) return COST_NOTE;
            if (heard.contains("dimension") || heard.contains("4d") || heard.contains("7d")) return HONEST;
            return null;
        });
        guide.start();
    }

    String intercept(String h) {
        if (h.matches(".*\\b(open|show)\\b.*\\b(creative )?studio\\b.*")) { a.runOnUiThread(this::page); return "Here's Creative Studio."; }
        if (h.matches(".*\\b(make|start|create)\\b.*\\b(a )?(movie|film|trailer)\\b.*") && h.split(" ").length <= 6) { a.runOnUiThread(() -> newMovie(null, null, null)); return "Let's make a movie. What's it about?"; }
        return null;
    }

    // =========================================================================== AI tools

    void schema(JSONArray t) throws Exception {
        t.put(Tools.fn("studio_open", "Creative Studio CREATE gallery: visual templates, animation styles (Chinese donghua, yin/yang ink, Black comics/Afrofuturism, anime, 3D stylized, "
                        + "cyberpunk and more), AI characters, Watch & Remake, studio voiceovers. When the user describes a video or character by chat or voice, or shares a video link to watch/remake, "
                        + "pass their words as request and it carries it out (plans shots, draws each scene with text-to-image in the matching style, adds a voiceover, renders the MP4). "
                        + "Styles: " + AnimationStyles.catalogForPrompt(),
                Tools.props("page", Tools.str("create, library, dimensions, project, classic, characters or watch"),
                        "request", Tools.str("The user's video/character/remake request in their own words, when they want it made"),
                        "style", Tools.str("Animation style if named"), "link", Tools.str("Video link to watch")), (String[]) null));
        t.put(Tools.fn("studio_new_movie", "Start a movie project in Creative Studio from a premise (it writes the script and shot list when the AI key is set). "
                        + "Cloud generation still asks the user with an estimated cost.", Tools.props("premise", Tools.str("What the movie or ad is about"),
                        "aspect", Tools.str("9:16, 16:9 or 1:1"), "template", Tools.str("Template name, optional")), "premise"));
        t.put(Tools.fn("studio_render_dimension", "Render a free on-device clip: 3D scene, 4D physics (3D + time), or a 5D-7D projected shape. Explain that 5D-7D are "
                        + "visualizations of extra spatial dimensions (projections).", Tools.props("mode", Tools.str("3d, 4d, 5d, 6d or 7d"),
                        "variant", Tools.str("3d: city|turntable|tunnel|planets|terrain; 4d: rigid|fire|smoke|sparks|cloth|fluid; 5d-7d: cube|simplex|orthoplex"),
                        "seconds", Tools.num("Length, 2-15")), "mode"));
    }

    String run(String name, JSONObject in) throws Exception {
        switch (name) {
            case "studio_open": {
                String p = in.optString("page", "home");
                String req = in.optString("request", "").trim();
                if (!req.isEmpty()) return create.fromChat(req, in.optString("style", ""));
                a.runOnUiThread(() -> { if (p.contains("lib")) library(); else if (p.contains("dim")) dimensionLab(); else if (p.contains("proj") && project != null) projectPage(); else if (p.contains("classic")) classicPage(); else if (p.contains("char")) create.show("AI Characters"); else if (p.contains("watch")) create.openWatch(in.optString("link", null), null); else create.show(); });
                return "Opened.";
            }
            case "studio_new_movie": {
                JSONObject tpl = null;
                String tn = in.optString("template").toLowerCase(Locale.ROOT);
                if (!tn.isEmpty()) for (JSONObject t : templates()) if (t.optString("name").toLowerCase(Locale.ROOT).contains(tn)) { tpl = t; break; }
                JSONObject ft = tpl;
                String premise = in.getString("premise");
                a.runOnUiThread(() -> {
                    newMovie(premise, in.optString("aspect", "9:16"), ft);
                    if (ft == null && StoreAgent.aiReady(a)) { writeScriptThenBreakdown(); }
                });
                return "Started the movie project" + (ft == null ? "; writing the script and shot list now." : " from the \u201C" + ft.optString("name") + "\u201D template.")
                        + " Nothing paid runs without the user's approval.";
            }
            case "studio_render_dimension": {
                String mode = in.optString("mode", "4d").toLowerCase(Locale.ROOT);
                String v = in.optString("variant", "");
                double secs = Math.max(2, Math.min(15, in.optDouble("seconds", 6)));
                JSONObject shot;
                if (mode.startsWith("3")) shot = new JSONObject().put("kind", "scene3d").put("scene", v.isEmpty() ? "city" : v).put("camera", "orbit");
                else if (mode.startsWith("4")) shot = v.matches("cube|simplex|orthoplex|tesseract") ? new JSONObject().put("kind", "ndim").put("dims", 4).put("shape", v.replace("tesseract", "cube"))
                        : new JSONObject().put("kind", "physics").put("sim", v.isEmpty() ? "rigid" : v).put("motion_blur", true);
                else shot = new JSONObject().put("kind", "ndim").put("dims", Math.max(5, Math.min(7, Integer.parseInt(mode.replaceAll("\\D", "").isEmpty() ? "5" : mode.replaceAll("\\D", ""))))).put("shape", v.isEmpty() ? "cube" : v);
                shot.put("duration", secs);
                a.runOnUiThread(() -> renderClip(shot, "16:9"));
                return "Rendering it on the phone now (free); it plays when done." + ("ndim".equals(shot.optString("kind"))
                        ? " " + NDGeometry.of(shot.optString("shape"), shot.optInt("dims")).describe() + "." : "");
            }
            default: return null;
        }
    }

    private void writeScriptThenBreakdown() {
        work(() -> {
            try {
                String text = StoreAgent.complete(a, "You are a screenwriter for short films and ads. Write a tight script for a " + target() + "video: numbered scenes with a visual line "
                        + "and voiceover/on-screen text each.", project.optString("premise"));
                put(project, "script", text);
                save();
            } catch (Exception e) { return; }
            breakdown();
        });
    }

    String promptNote() {
        return " Creative Studio makes ads, promos, intros, trailers and short movies (script, shot list, generated shots, assembled cut). "
                + "Its 3D, 4D (3D + time with real physics) and 5D-7D (projections of higher-dimensional shapes, a visualization, not a video format) renders are free on the phone; "
                + "cloud shots use the user's Replicate credits and always ask with an estimated cost." + "The CREATE gallery shows visual templates. When the user describes a video or AI character, or wants a shared video/link watched and remade similarly, use studio_open with request set to their words; it knows the animation styles ("
                + AnimationStyles.catalogForPrompt() + ") and studio voiceovers. ";
    }

    void release() { if (guide != null) guide.finish(); if (running != null) running.cancel(); bg.shutdownNow(); }
}
