package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** v4.9.19: the visual CREATE gallery (2-column template cards), AI Character studio, Watch & Remake, studio voiceovers. */
final class CreateGallery {
    static final int REQ_VOICE = 7411, REQ_VIDEO = 7412;
    static final String[] TABS = {"For You", "Viral", "Animation Styles", "AI Characters", "Watch & Remake", "Screenplay", "Commercial", "Music Video"};

    static final class Template {
        final String title, tab, style, badge, aspect; final int clips, seconds;
        Template(String title, String tab, String style, int clips, int seconds, String aspect) {
            this.title = title; this.tab = tab; this.style = style; this.clips = clips; this.seconds = seconds; this.aspect = aspect;
            this.badge = clips + (clips == 1 ? " clip" : " clips") + " \u00B7 " + seconds + "s";
        }
    }

    static final Template[] TEMPLATES = {
        new Template("Dynamic Transition", "Viral", "darkluxury", 8, 24, "9:16"),
        new Template("8-Clip Viral Montage", "Viral", "photoreal", 8, 30, "9:16"),
        new Template("Donghua Xianxia Epic", "Animation Styles", "donghua", 6, 30, "9:16"),
        new Template("Black Comics Hero", "Animation Styles", "blackcomics", 6, 24, "9:16"),
        new Template("Yin / Yang Ink Martial Arts", "Animation Styles", "yinyang", 6, 24, "9:16"),
        new Template("Cinematic Anime Story", "Animation Styles", "anime", 6, 30, "9:16"),
        new Template("Cyberpunk Neon Anime", "Animation Styles", "cyberpunk", 5, 20, "9:16"),
        new Template("Claymation Short", "Animation Styles", "claymation", 5, 20, "9:16"),
        new Template("Watercolor Storybook", "Animation Styles", "watercolor", 5, 25, "16:9"),
        new Template("Synthwave Retro Pixel", "Animation Styles", "synthwave", 5, 20, "9:16"),
        new Template("3D Streetwear Character", "AI Characters", "stylized3d", 4, 16, "9:16"),
        new Template("Comic Noir Detective", "For You", "noir", 5, 20, "9:16"),
        new Template("Dark Luxury Cinema", "For You", "darkluxury", 6, 24, "9:16"),
        new Template("Fantasy Oil Painting Tale", "For You", "oilpaint", 5, 25, "16:9"),
        new Template("90s Cartoon Adventure", "For You", "cartoon90s", 6, 24, "16:9"),
        new Template("Commercial Voiceover", "Commercial", "photoreal", 5, 30, "9:16"),
        new Template("Product Luxury Ad", "Commercial", "darkluxury", 4, 15, "9:16"),
        new Template("Music Video Visualizer", "Music Video", "cyberpunk", 8, 30, "9:16"),
        new Template("IMAX Travel Film", "Music Video", "photoreal", 8, 32, "16:9"),
    };

    final Activity a;
    final CreativeStudio studio;
    final Features.Host host;
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    Dialog dialog;
    LinearLayout grid;
    String tab = TABS[0];
    String pendingScreenplay = "";
    ScreenplayStudio.Script script;
    java.util.Map<String, ScreenplayStudio.Cast> castMap;
    java.util.function.Consumer<String> voiceSink;
    java.util.function.Consumer<Uri> videoSink;
    EditText watchLink;
    TextView status;

    CreateGallery(Activity a, CreativeStudio studio, Features.Host host) { this.a = a; this.studio = studio; this.host = host; }

    int dp(int v) { return Ui.dp(a, v); }
    File root() { File d = new File(host.tools().workspace(), "studio"); d.mkdirs(); return d; }
    void toast(String s) { a.runOnUiThread(() -> android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show()); }
    void say(String s) { a.runOnUiThread(() -> { if (status != null) status.setText(s); }); }

    boolean onResult(int req, int res, Intent data) {
        if (req == REQ_VOICE) {
            java.util.function.Consumer<String> s = voiceSink; voiceSink = null;
            if (res == Activity.RESULT_OK && data != null) {
                ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (r != null && !r.isEmpty() && s != null) s.accept(r.get(0));
            }
            return true;
        }
        if (req == REQ_VIDEO) {
            java.util.function.Consumer<Uri> s = videoSink; videoSink = null;
            if (res == Activity.RESULT_OK && data != null && data.getData() != null && s != null) s.accept(data.getData());
            return true;
        }
        return false;
    }

    void speak(java.util.function.Consumer<String> sink) {
        voiceSink = sink;
        try {
            a.startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe what you envision"), REQ_VOICE);
        } catch (Exception e) { toast("Speech input isn't available on this phone."); }
    }

    // ------------------------------------------------------------------ look

    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView pill(String s, int bg, int fg, View.OnClickListener l) {
        TextView t = tv(s, 15, fg, true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg); g.setCornerRadius(dp(22));
        t.setBackground(g);
        t.setPadding(dp(16), dp(9), dp(16), dp(9));
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        return t;
    }

    EditText field(String hint, String value) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0x88FFFFFF);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF1C1C1E); g.setCornerRadius(dp(12));
        e.setBackground(g);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    /** Procedural rich preview artwork for a style, cached on disk. */
    Bitmap art(String styleId, String seed, int w, int h) {
        File dir = new File(root(), "thumbs"); dir.mkdirs();
        File f = new File(dir, styleId + "-" + Math.abs(seed.hashCode()) + "-" + w + "x" + h + ".png");
        if (f.isFile()) { Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath()); if (b != null) return b; }
        AnimationStyles.Style s = AnimationStyles.byId(styleId);
        int c1 = s == null ? 0xFF222244 : s.colors[0], c2 = s == null ? 0xFF8844AA : s.colors[1];
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h, c1, c2, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        java.util.Random rnd = new java.util.Random(seed.hashCode());
        String id = s == null ? "" : s.id;
        if (id.equals("yinyang")) {
            float r = w * 0.32f, cx = w / 2f, cy = h * 0.45f;
            p.setColor(0xFFF5F2EA); c.drawCircle(cx, cy, r, p);
            p.setColor(0xFF101010); c.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), 90, 180, true, p);
            c.drawCircle(cx, cy - r / 2, r / 2, p);
            p.setColor(0xFFF5F2EA); c.drawCircle(cx, cy + r / 2, r / 2, p);
            p.setColor(0xFF101010); c.drawCircle(cx, cy - r / 2, r / 9, p);
            p.setColor(0xFFF5F2EA); c.drawCircle(cx, cy + r / 2, r / 9, p);
            p.setColor(0x66FFFFFF); p.setStrokeWidth(w * 0.02f); p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 5; i++) c.drawLine(0, h * (0.75f + i * 0.04f), w, h * (0.7f + i * 0.05f), p);
            p.setStyle(Paint.Style.FILL);
        } else if (id.equals("donghua") || id.equals("oilpaint") || id.equals("watercolor")) {
            for (int layer = 0; layer < 4; layer++) {
                android.graphics.Path path = new android.graphics.Path();
                float base = h * (0.45f + layer * 0.13f);
                path.moveTo(0, h); path.lineTo(0, base);
                for (int x = 0; x <= w; x += w / 6) path.lineTo(x, base - rnd.nextInt(Math.max(1, h / 6)));
                path.lineTo(w, h); path.close();
                int shade = Color.argb(120 + layer * 35, Color.red(c1) / (layer + 1), Color.green(c1) / (layer + 1) + 10, Color.blue(c1) / (layer + 1) + 10);
                p.setColor(shade); c.drawPath(path, p);
            }
            p.setColor(0xCCFFE9A8); c.drawCircle(w * 0.72f, h * 0.22f, w * 0.12f, p);
            p.setColor(0x55FFFFFF);
            for (int i = 0; i < 6; i++) c.drawOval(new android.graphics.RectF(rnd.nextInt(w), h * 0.35f + rnd.nextInt(h / 4), rnd.nextInt(w) + w / 3f, h * 0.42f + rnd.nextInt(h / 4)), p);
        } else if (id.equals("synthwave") || id.equals("cyberpunk")) {
            p.setColor(0xFFFF4FD8); c.drawCircle(w / 2f, h * 0.42f, w * 0.25f, p);
            p.setColor(c1); for (int i = 0; i < 6; i++) c.drawRect(0, h * 0.42f + i * h * 0.025f, w, h * 0.43f + i * h * 0.025f, p);
            p.setColor(0xFF38F6FF); p.setStrokeWidth(2);
            for (int i = 0; i <= 10; i++) c.drawLine(w / 2f, h * 0.6f, i * w / 10f, h, p);
            for (int i = 1; i < 7; i++) { float y = h * 0.6f + (h * 0.4f) * (i * i) / 49f; c.drawLine(0, y, w, y, p); }
            if (id.equals("cyberpunk")) for (int i = 0; i < 9; i++) { p.setColor(i % 2 == 0 ? 0xCCFF2BD6 : 0xCC2BF6FF); float x = i * w / 9f; c.drawRect(x, h * (0.2f + rnd.nextFloat() * 0.25f), x + w / 12f, h * 0.62f, p); }
        } else if (id.equals("blackcomics") || id.equals("noir") || id.equals("cartoon90s")) {
            p.setColor(0x33FFFFFF); p.setStrokeWidth(3);
            for (int i = 0; i < 36; i++) { double an = i * Math.PI / 18; c.drawLine(w / 2f, h * 0.45f, w / 2f + (float) Math.cos(an) * w, h * 0.45f + (float) Math.sin(an) * w, p); }
            for (int y = 0; y < h; y += 14) for (int x = (y / 14) % 2 * 7; x < w; x += 14) { p.setColor(0x44000000); c.drawCircle(x, y, 3, p); }
            // hero silhouette
            p.setColor(0xEE0B0B0F);
            c.drawCircle(w / 2f, h * 0.36f, w * 0.11f, p);
            android.graphics.Path body = new android.graphics.Path();
            body.moveTo(w * 0.32f, h * 0.95f); body.lineTo(w * 0.38f, h * 0.52f); body.lineTo(w * 0.62f, h * 0.52f); body.lineTo(w * 0.68f, h * 0.95f); body.close();
            c.drawPath(body, p);
            p.setColor(c2); android.graphics.Path cape = new android.graphics.Path();
            cape.moveTo(w * 0.38f, h * 0.53f); cape.lineTo(w * 0.12f, h * 0.9f); cape.lineTo(w * 0.4f, h * 0.8f); cape.close(); c.drawPath(cape, p);
        } else {
            // character / cinema: bokeh lights + figure
            for (int i = 0; i < 18; i++) { p.setColor(Color.argb(40 + rnd.nextInt(70), 255, 200 + rnd.nextInt(55), 120 + rnd.nextInt(100))); c.drawCircle(rnd.nextInt(w), rnd.nextInt(h), w * (0.02f + rnd.nextFloat() * 0.08f), p); }
            p.setColor(0xDD15151A);
            c.drawCircle(w / 2f, h * 0.34f, w * 0.14f, p);
            c.drawRoundRect(new android.graphics.RectF(w * 0.28f, h * 0.5f, w * 0.72f, h * 1.05f), w * 0.15f, w * 0.15f, p);
            p.setColor(c2); c.drawRoundRect(new android.graphics.RectF(w * 0.36f, h * 0.58f, w * 0.64f, h * 0.64f), 8, 8, p);
            p.setColor(0xFF202020); c.drawRoundRect(new android.graphics.RectF(w * 0.38f, h * 0.31f, w * 0.62f, h * 0.37f), 10, 10, p);
        }
        p.setShader(new LinearGradient(0, h * 0.6f, 0, h, 0x00000000, 0xCC000000, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.6f, w, h, p);
        try (FileOutputStream o = new FileOutputStream(f)) { bmp.compress(Bitmap.CompressFormat.PNG, 100, o); } catch (Exception ignored) { }
        return bmp;
    }

    // ------------------------------------------------------------------ CREATE screen

    void show() { show(TABS[0]); }

    void show(String startTab) {
        if (dialog != null) dialog.dismiss();
        tab = startTab;
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog = d;
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF000000);
        page.setPadding(dp(12), dp(10), dp(12), 0);

        FrameLayout top = new FrameLayout(a);
        TextView close = tv("\u2715", 22, Color.WHITE, true);
        GradientDrawable cg = new GradientDrawable(); cg.setColor(0xFF3A3A3C); cg.setShape(GradientDrawable.OVAL);
        close.setBackground(cg); close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> d.dismiss());
        top.addView(close, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
        TextView title = tv("CREATE", 22, Color.WHITE, true);
        top.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        top.addView(pill("\uFF0B New video", Color.WHITE, Color.BLACK, v -> builder(null, "", null)), new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
        page.addView(top, new LinearLayout.LayoutParams(-1, dp(56)));

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(a);
        hs.addView(tabs);
        page.addView(hs, new LinearLayout.LayoutParams(-1, -2));

        status = tv("", 13, 0xFFBBBBBB, false);
        status.setPadding(dp(4), dp(4), dp(4), dp(4));
        page.addView(status);

        ScrollView sv = new ScrollView(a);
        grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(grid);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            tabs.removeAllViews();
            for (String t : TABS) {
                TextView x = tv(t, 17, t.equals(tab) ? Color.WHITE : 0xFF8E8E93, t.equals(tab));
                x.setPadding(dp(12), dp(10), dp(12), dp(10));
                if (t.equals(tab)) {
                    GradientDrawable u = new GradientDrawable(); u.setColor(Color.WHITE); u.setSize(dp(24), dp(3));
                    x.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{underline()}) );
                } else x.setBackground(null);
                x.setOnClickListener(v -> { tab = t; rebuild[0].run(); });
                tabs.addView(x);
            }
            fillGrid();
        };
        rebuild[0].run();
        d.setContentView(Ui.safe(page));
        ElevenKeyUi.keyboardFriendly(d.getWindow());   // v4.9.21: the keyboard always opens for text lines
        d.show();
    }

    android.graphics.drawable.Drawable underline() {
        GradientDrawable line = new GradientDrawable();
        line.setColor(Color.WHITE);
        line.setSize(dp(28), dp(3));
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{line});
        ld.setLayerGravity(0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        ld.setLayerHeight(0, dp(3));
        ld.setLayerWidth(0, dp(28));
        return ld;
    }

    void fillGrid() {
        grid.removeAllViews();
        if ("AI Characters".equals(tab)) { charactersTab(); return; }
        if ("Watch & Remake".equals(tab)) { watchTab(); return; }
        if ("Screenplay".equals(tab)) { screenplayTab(pendingScreenplay); return; }
        List<Template> list = new ArrayList<>();
        for (Template t : TEMPLATES) if ("For You".equals(tab) || t.tab.equals(tab) || ("For You".equals(tab))) list.add(t);
        if ("For You".equals(tab)) { /* all templates, featured order */ }
        LinearLayout row = null;
        int w = (a.getResources().getDisplayMetrics().widthPixels - dp(36)) / 2;
        for (int i = 0; i < list.size(); i++) {
            if (i % 2 == 0) { row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); grid.addView(row); }
            row.addView(card(list.get(i), w), new LinearLayout.LayoutParams(0, -2, 1f));
        }
        if (list.size() % 2 == 1 && row != null) row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView more = tv("Classic Creative Studio (projects, dimension lab) \u203A", 14, 0xFF9CC3FF, false);
        more.setPadding(dp(6), dp(16), dp(6), dp(24));
        more.setOnClickListener(v -> studio.page());
        grid.addView(more);
    }

    View card(Template t, int w) {
        FrameLayout card = new FrameLayout(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(5), dp(6), dp(5), dp(6));
        ImageView iv = new ImageView(a);
        int h = (int) (w * 1.25f);
        iv.setImageBitmap(art(t.style, t.title, w, h));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable mask = new GradientDrawable(); mask.setCornerRadius(dp(14)); mask.setColor(Color.BLACK);
        card.setBackground(mask);
        card.setClipToOutline(true);
        card.addView(iv, new FrameLayout.LayoutParams(-1, h));
        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(10), dp(6), dp(10), dp(10));
        info.addView(tv(t.title, 17, Color.WHITE, true));
        AnimationStyles.Style s = AnimationStyles.byId(t.style);
        info.addView(tv(t.badge + "  \u00B7  " + (s == null ? "" : s.name.split(" \\(")[0]), 12, 0xFFBDBDBD, false));
        TextView use = pill("Use template", 0xE6FFFFFF, Color.BLACK, v -> builder(t, "", null));
        use.setTextSize(13);
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-2, -2); up.topMargin = dp(6);
        info.addView(use, up);
        card.addView(info, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        card.setOnClickListener(v -> builder(t, "", null));
        FrameLayout wrap = new FrameLayout(a);
        wrap.addView(card, new FrameLayout.LayoutParams(-1, -2));
        wrap.setPadding(dp(5), dp(6), dp(5), dp(6));
        return wrap;
    }

    // ------------------------------------------------------------------ Builder sheet

    void builder(Template t, String vision, JSONObject remake) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(16));
        box.setBackgroundColor(0xFF0E0E10);
        box.addView(tv(t == null ? (remake == null ? "New video" : "Remake similar video") : t.title, 20, Color.WHITE, true));
        final EditText desc = field("Describe what you envision\u2026", vision);
        desc.setMinLines(3);
        box.addView(desc, new LinearLayout.LayoutParams(-1, -2));
        box.addView(pill("\uD83C\uDF99 Speak your vision", 0xFF2D7FF9, Color.WHITE, v -> speak(s -> desc.append((desc.getText().length() > 0 ? " " : "") + s))), lpTop());

        final AnimationStyles.Style[] style = {t != null ? AnimationStyles.byId(t.style) : AnimationStyles.match(vision)};
        if (style[0] == null && remake != null) style[0] = AnimationStyles.match(remake.optString("style"));
        final TextView styleBtn = pill("Style: " + (style[0] == null ? "Auto (from your description)" : style[0].name), 0xFF1C1C1E, Color.WHITE, null);
        styleBtn.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Animation style").setItems(AnimationStyles.names(), (dd, w) -> {
            style[0] = AnimationStyles.ALL[w]; styleBtn.setText("Style: " + style[0].name); }).show());
        box.addView(styleBtn, lpTop());

        final JSONObject[] character = {null};
        final TextView charBtn = pill("AI Character: none", 0xFF1C1C1E, Color.WHITE, null);
        charBtn.setOnClickListener(v -> {
            List<JSONObject> chars = characters();
            String[] names = new String[chars.size() + 1];
            names[0] = "None";
            for (int i = 0; i < chars.size(); i++) names[i + 1] = chars.get(i).optString("name");
            new AlertDialog.Builder(a).setTitle("Saved AI characters").setItems(names, (dd, w) -> {
                character[0] = w == 0 ? null : chars.get(w - 1);
                charBtn.setText("AI Character: " + (w == 0 ? "none" : names[w]));
            }).setNeutralButton("Create new", (dd, w) -> characterDialog()).show();
        });
        box.addView(charBtn, lpTop());

        final VoiceoverEngine.Preset[] voice = {VoiceoverEngine.preset(vision)};
        final TextView voiceBtn = pill("Voiceover: " + voice[0].name, 0xFF1C1C1E, Color.WHITE, null);
        voiceBtn.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Studio voiceover").setItems(VoiceoverEngine.names(), (dd, w) -> {
            voice[0] = VoiceoverEngine.PRESETS[w]; voiceBtn.setText("Voiceover: " + voice[0].name); }).show());
        box.addView(voiceBtn, lpTop());
        String engine = VoiceoverEngine.route(VoiceoverEngine.elevenKey(a), true);
        box.addView(tv(VoiceoverEngine.ELEVENLABS.equals(engine) ? "Voice engine: ElevenLabs (your key is saved)"
                : "Voice engine: OpenAI HD onyx fallback (no ElevenLabs key saved; add one in the API Hub for ElevenLabs)", 12, 0xFFAAAAAA, false), lpTop());

        final TextView prog = tv("", 13, 0xFFBBBBBB, false);
        box.addView(pill(remake == null ? "\uD83C\uDFAC Generate Video" : "\uD83C\uDFAC Remake Similar Video with Text-to-Image", 0xFFE0245E, Color.WHITE, v -> {
            String text = desc.getText().toString().trim();
            AnimationStyles.Style st = style[0] != null ? style[0] : AnimationStyles.match(text);
            prog.setText("Starting\u2026");
            status = prog;
            generate(text, st, character[0], voice[0], t, remake, prog);
        }), lpTop());
        box.addView(prog, lpTop());
        ScrollView sv = new ScrollView(a); sv.addView(box);
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(sv);
        if (d.getWindow() != null) d.getWindow().setLayout(-1, -2);
        d.show();
    }

    LinearLayout.LayoutParams lpTop() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(8); return p; }

    // ------------------------------------------------------------------ Generation pipeline

    final java.util.concurrent.atomic.AtomicBoolean generating = new java.util.concurrent.atomic.AtomicBoolean(false);

    void generate(String vision, AnimationStyles.Style style, JSONObject character, VoiceoverEngine.Preset voice, Template t, JSONObject remake, TextView prog) {
        if (!generating.compareAndSet(false, true)) { say("A video is already being made. Please wait for it to finish."); return; }
        bg.execute(() -> {
          try {
            try {
                if (vision.isEmpty() && remake == null && t == null) { say("Describe your video first."); return; }
                say("Planning the shots\u2026");
                JSONObject plan;
                if (remake != null) plan = remake;
                else {
                    int clips = t == null ? 5 : t.clips;
                    String sys = "You are a creative director. Plan a short video of about " + clips + " shots from the user's idea. Return ONLY JSON "
                            + "{\"title\",\"narration\",\"shots\":[{\"prompt\" (vivid detailed image prompt),\"duration\" (3-5),\"camera\" (push_in|pan|ken_burns|static),\"vo\" (voiceover line),\"title\" (on-screen text or empty)}]}.";
                    String idea = vision.isEmpty() ? t.title : vision;
                    String r = host.ai().complete(sys, "Template: " + (t == null ? "none" : t.title) + "\nIdea: " + idea);
                    plan = VideoWatcher.parseBreakdown(r);
                }
                String title = plan.optString("title", t == null ? "My video" : t.title);
                String aspect = plan.optString("aspect", t == null ? "9:16" : t.aspect);
                if (!aspect.matches("9:16|16:9|1:1")) aspect = "9:16";
                String id = "movie-" + System.currentTimeMillis();
                File dir = new File(root(), id); new File(dir, "media").mkdirs();
                JSONArray shots = VideoWatcher.toStudioShots(plan, "");
                String size = "9:16".equals(aspect) ? "1024x1536" : "16:9".equals(aspect) ? "1536x1024" : "1024x1024";
                String charDesc = character == null ? "" : " Recurring character \"" + character.optString("name") + "\": " + character.optString("description") + ". Keep this character consistent.";
                JSONArray voFiles = new JSONArray();
                long at = 0;
                String engineUsed = "";
                for (int i = 0; i < shots.length(); i++) {
                    JSONObject s = shots.getJSONObject(i);
                    say("Drawing scene " + (i + 1) + " of " + shots.length() + "\u2026");
                    String prompt = AnimationStyles.apply(s.optString("prompt") + charDesc, style) + ". No text, no watermark.";
                    byte[] png = host.ai().image(prompt, size);
                    File f = new File(dir, "media/scene-" + i + ".png");
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(png); }
                    s.put("file", f.getPath());
                    String line = s.optString("vo");
                    if (!line.isEmpty()) {
                        say("Recording voiceover " + (i + 1) + "\u2026");
                        try {
                            VoiceoverEngine.Result vr = VoiceoverEngine.render(a, host.ai(), line, voice, new File(dir, "media/vo-" + i));
                            engineUsed = vr.engine;
                            voFiles.put(new JSONObject().put("file", vr.file.getPath()).put("at_ms", at + 200));
                        } catch (Exception e) { say("Voiceover failed: " + e.getMessage()); }
                    }
                    at += Math.round(s.optDouble("duration", 4) * 1000);
                }
                JSONObject project = new JSONObject().put("id", id).put("title", title).put("aspect", aspect).put("premise", vision)
                        .put("script", plan.optString("narration")).put("created", System.currentTimeMillis()).put("shots", shots)
                        .put("music", new JSONObject().put("prompt", "")).put("voiceover_files", voFiles)
                        .put("style", style == null ? "" : style.id).put("voice_engine", engineUsed);
                VideoFix.ensureMusicBed(project, dir);
                try (FileOutputStream o = new FileOutputStream(new File(dir, "project.json"))) { o.write(project.toString(2).getBytes("UTF-8")); }
                say("Assembling the video on the phone\u2026");
                String eng = engineUsed;
                a.runOnUiThread(() -> {
                    File out = new File(dir, "final.mp4");
                    StudioAssembler.assemble(a, project, out, pct -> say("Assembling " + pct + "%"), (f, err) -> {
                        if (err != null) { say("Assembly failed: " + err); return; }
                        say("Done: " + title + (eng.isEmpty() ? "" : " \u00B7 voiceover: " + eng));
                        toast("Video ready" + (eng.isEmpty() ? "" : " (voiceover: " + eng + ")"));
                        studio.play(f);
                    });
                });
            } catch (Exception e) { say("Couldn't make the video: " + e.getMessage()); }
          } finally { generating.set(false); }
        });
    }

    // ------------------------------------------------------------------ AI Characters

    File charDir() { File d = new File(root(), "characters"); d.mkdirs(); return d; }

    List<JSONObject> characters() {
        List<JSONObject> out = new ArrayList<>();
        File[] fs = charDir().listFiles((d, n) -> n.endsWith(".json"));
        if (fs != null) for (File f : fs) try { out.add(new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"))); } catch (Exception ignored) { }
        return out;
    }

    void charactersTab() {
        grid.addView(pill("\u2728 Create an AI Character", 0xFFE0245E, Color.WHITE, v -> characterDialog()), lpTop());
        List<JSONObject> chars = characters();
        if (chars.isEmpty()) grid.addView(tv("No characters yet. Describe one by typing or voice; it is saved so every scene keeps the same look.", 14, 0xFFBBBBBB, false), lpTop());
        LinearLayout row = null;
        int w = (a.getResources().getDisplayMetrics().widthPixels - dp(36)) / 2;
        for (int i = 0; i < chars.size(); i++) {
            JSONObject ch = chars.get(i);
            if (i % 2 == 0) { row = new LinearLayout(a); grid.addView(row); }
            LinearLayout c = new LinearLayout(a);
            c.setOrientation(LinearLayout.VERTICAL);
            ImageView iv = new ImageView(a);
            Bitmap b = android.graphics.BitmapFactory.decodeFile(ch.optString("portrait"));
            iv.setImageBitmap(b != null ? b : art(ch.optString("style", "stylized3d"), ch.optString("name"), w, w));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            c.addView(iv, new LinearLayout.LayoutParams(-1, w));
            c.addView(tv(ch.optString("name"), 16, Color.WHITE, true));
            AnimationStyles.Style st = AnimationStyles.byId(ch.optString("style"));
            c.addView(tv(st == null ? "" : st.name, 12, 0xFFBBBBBB, false));
            c.setPadding(dp(5), dp(6), dp(5), dp(6));
            c.setOnClickListener(v -> builder(null, "A video starring " + ch.optString("name") + ": ", null));
            row.addView(c, new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }

    void characterDialog() {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(16));
        box.setBackgroundColor(0xFF0E0E10);
        box.addView(tv("AI Character Generator", 20, Color.WHITE, true));
        EditText name = field("Name", "");
        EditText desc = field("Appearance, outfit, vibe\u2026", "");
        desc.setMinLines(3);
        box.addView(name, lpTop()); box.addView(desc, lpTop());
        box.addView(pill("\uD83C\uDF99 Speak", 0xFF2D7FF9, Color.WHITE, v -> speak(s -> desc.append((desc.getText().length() > 0 ? " " : "") + s))), lpTop());
        final AnimationStyles.Style[] st = {AnimationStyles.byId("stylized3d")};
        TextView sb = pill("Style: " + st[0].name, 0xFF1C1C1E, Color.WHITE, null);
        sb.setOnClickListener(v -> new AlertDialog.Builder(a).setItems(AnimationStyles.names(), (dd, w) -> { st[0] = AnimationStyles.ALL[w]; sb.setText("Style: " + st[0].name); }).show());
        box.addView(sb, lpTop());
        TextView prog = tv("", 13, 0xFFBBBBBB, false);
        ImageView preview = new ImageView(a);
        preview.setAdjustViewBounds(true);
        box.addView(pill("\u2728 Generate Character", 0xFFE0245E, Color.WHITE, v -> {
            String d = desc.getText().toString().trim();
            if (d.isEmpty()) { prog.setText("Describe the character first."); return; }
            String n = name.getText().toString().trim();
            prog.setText("Designing the character\u2026");
            makeCharacter(n, d, st[0], prog, preview);
        }), lpTop());
        box.addView(prog, lpTop());
        box.addView(preview, lpTop());
        ScrollView sv = new ScrollView(a); sv.addView(box);
        new AlertDialog.Builder(a).setView(sv).setNegativeButton("Close", null).show();
    }

    void makeCharacter(String name, String desc, AnimationStyles.Style st, TextView prog, ImageView preview) {
        bg.execute(() -> {
            try {
                String canon = host.ai().complete("Write a canonical character design description for consistent image generation: face, hair, skin tone, build, outfit, accessories, signature colors. 2-3 sentences, no preamble.",
                        "Name: " + name + "\nDescription: " + desc + "\nStyle: " + st.name);
                String prompt = AnimationStyles.apply("Full-body character design sheet portrait, front view, plain studio background. " + (name.isEmpty() ? "" : name + ": ") + canon, st);
                byte[] png = host.ai().image(prompt, "1024x1024");
                String id = "char-" + System.currentTimeMillis();
                File img = new File(charDir(), id + ".png");
                try (FileOutputStream o = new FileOutputStream(img)) { o.write(png); }
                JSONObject ch = new JSONObject().put("id", id).put("name", name.isEmpty() ? "Character" : name).put("style", st.id)
                        .put("description", canon.trim()).put("portrait", img.getPath()).put("created", System.currentTimeMillis());
                try (FileOutputStream o = new FileOutputStream(new File(charDir(), id + ".json"))) { o.write(ch.toString(2).getBytes("UTF-8")); }
                a.runOnUiThread(() -> {
                    prog.setText("Saved \u201C" + ch.optString("name") + "\u201D to AI Characters.");
                    if (preview != null) preview.setImageBitmap(android.graphics.BitmapFactory.decodeFile(img.getPath()));
                    if ("AI Characters".equals(tab) && grid != null) fillGrid();
                });
            } catch (Exception e) { a.runOnUiThread(() -> prog.setText("Character not made: " + e.getMessage())); }
        });
    }

    // ------------------------------------------------------------------ Watch & Remake

    void watchTab() { watchTab(null, null); }

    void watchTab(String link, Uri local) {
        if (link != null && !tab.equals("Watch & Remake")) { tab = "Watch & Remake"; }
        grid.removeAllViews();
        grid.addView(tv("Watch & Remake", 20, Color.WHITE, true), lpTop());
        grid.addView(tv("Paste any video link (TikTok, YouTube, Instagram, Vimeo, direct MP4), or pick a video. You can also Share \u2192 CallVars from any app.", 13, 0xFFBBBBBB, false), lpTop());
        watchLink = field("Paste a video link", link == null ? "" : link);
        grid.addView(watchLink, lpTop());
        TextView prog = tv("", 13, 0xFFBBBBBB, false);
        LinearLayout thumbs = new LinearLayout(a);
        thumbs.setOrientation(LinearLayout.HORIZONTAL);
        grid.addView(pill("\uD83D\uDC41 Watch this link", 0xFF2D7FF9, Color.WHITE, v -> watch(watchLink.getText().toString().trim(), null, prog, thumbs)), lpTop());
        grid.addView(pill("\uD83D\uDCF9 Pick a video from my phone", 0xFF1C1C1E, Color.WHITE, v -> {
            videoSink = u -> watch(null, u, prog, thumbs);
            try { a.startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("video/*"), REQ_VIDEO); } catch (Exception e) { toast("No video picker."); }
        }), lpTop());
        grid.addView(prog, lpTop());
        HorizontalScrollView hs = new HorizontalScrollView(a); hs.addView(thumbs);
        grid.addView(hs, lpTop());
        if (local != null) watch(null, local, prog, thumbs);
        else if (link != null && !link.isEmpty()) watch(link, null, prog, thumbs);
    }

    /** Opens CREATE on Watch & Remake for a shared link or video. */
    void openWatch(String link, Uri local) {
        show("Watch & Remake");
        a.getWindow().getDecorView().post(() -> watchTab(link, local));
    }

    void watch(String link, Uri local, TextView prog, LinearLayout thumbs) {
        if ((link == null || link.isEmpty()) && local == null) { prog.setText("Paste a link or pick a video first."); return; }
        String url = link == null ? null : (VideoWatcher.firstUrl(link) != null ? VideoWatcher.firstUrl(link) : link);
        prog.setText("Watching\u2026");
        thumbs.removeAllViews();
        bg.execute(() -> {
            try {
                File dir = new File(root(), "watch/" + System.currentTimeMillis());
                VideoWatcher.Watched w = VideoWatcher.collect(a, url, local, dir);
                a.runOnUiThread(() -> {
                    prog.setText("Watched: " + w.kind + ". " + w.notes + "Analyzing the shots with vision AI\u2026");
                    for (File f : w.frameFiles) { ImageView iv = new ImageView(a); iv.setImageBitmap(android.graphics.BitmapFactory.decodeFile(f.getPath())); iv.setAdjustViewBounds(true); thumbs.addView(iv, new LinearLayout.LayoutParams(dp(110), dp(160))); }
                });
                String r = VideoWatcher.analyze(host.ai(), w);
                JSONObject bd = VideoWatcher.parseBreakdown(r);
                StringBuilder sb = new StringBuilder();
                sb.append("Watched (").append(w.kind).append(", ").append(w.frames.size()).append(" frames). ").append(w.notes).append("\n");
                sb.append("Style: ").append(bd.optString("style")).append("\nShots: ").append(bd.getJSONArray("shots").length());
                a.runOnUiThread(() -> {
                    prog.setText(sb.toString());
                    JSONArray shots = bd.optJSONArray("shots");
                    for (int i = 0; i < shots.length(); i++) {
                        JSONObject s = shots.optJSONObject(i);
                        grid.addView(tv((i + 1) + ". " + s.optString("prompt"), 13, 0xFFDDDDDD, false), lpTop());
                    }
                    grid.addView(pill("\uD83C\uDFAC Remake Similar Video with Text-to-Image", 0xFFE0245E, Color.WHITE, v -> builder(null, bd.optString("title"), bd)), lpTop());
                });
            } catch (Exception e) { a.runOnUiThread(() -> prog.setText("Couldn't watch that: " + e.getMessage())); }
        });
    }

    // ------------------------------------------------------------------ chat / voice entry

    /** Runs a request from chat or voice: character creation or video generation. */
    String fromChat(String request, String styleHint) {
        String q = request == null ? "" : request;
        AnimationStyles.Style st = AnimationStyles.match(styleHint == null || styleHint.isEmpty() ? q : styleHint + " " + q);
        if (ScreenplayStudio.HEADING.matcher("").matches() || q.matches("(?s).*(?m)^\\s*(INT\\.|EXT\\.).*") || (q.toLowerCase(java.util.Locale.ROOT).contains("screenplay") && q.length() > 200)) {
            pendingScreenplay = q;
            a.runOnUiThread(() -> show("Screenplay"));
            return "Opened the Screenplay tab with your script. Check the cast voices, pick a style, and tap Produce Film from Screenplay.";
        }
        String url = VideoWatcher.firstUrl(q);
        if (url != null) { a.runOnUiThread(() -> openWatch(url, null)); return "Opening Watch & Remake for that link; it watches the video and shows the shot breakdown with a Remake button."; }
        if (q.toLowerCase(Locale.ROOT).matches(".*\\bcharacter\\b.*") && !q.toLowerCase(Locale.ROOT).matches(".*\\b(video|movie|film|clip)\\b.*")) {
            a.runOnUiThread(() -> show("AI Characters"));
            makeCharacter("", q, st == null ? AnimationStyles.byId("stylized3d") : st, null, null);
            return "Designing the AI character now with the real image model" + (st == null ? "" : " in " + st.name) + "; it is saved in AI Characters.";
        }
        a.runOnUiThread(() -> show());
        generate(q, st, null, VoiceoverEngine.preset(q), null, null, null);
        return "Making the video now: planning shots, drawing each scene with text-to-image" + (st == null ? "" : " in " + st.name)
                + ", recording the " + VoiceoverEngine.preset(q).name + " voiceover, then assembling the MP4. It plays when done.";
    }

    // ------------------------------------------------------------------ Screenplay-to-Film (v4.9.20)

    void screenplayTab(String initial) {
        grid.removeAllViews();
        grid.addView(tv("Screenplay to Film", 20, Color.WHITE, true), lpTop());
        grid.addView(ElevenKeyUi.card(a, null), lpTop());   // v4.9.21: key line right on the page
        grid.addView(tv("Paste a screenplay (INT./EXT. scenes, character names, dialogue) or a simple script. Each character gets its own ElevenLabs voice.", 13, 0xFFBBBBBB, false), lpTop());
        final EditText box = field("Paste your screenplay here\u2026", initial == null ? "" : initial);
        box.setMinLines(6);
        box.setGravity(Gravity.TOP);
        grid.addView(box, lpTop());
        final LinearLayout castBox = new LinearLayout(a);
        castBox.setOrientation(LinearLayout.VERTICAL);
        final AnimationStyles.Style[] style = {AnimationStyles.byId("photoreal")};
        final TextView styleBtn = pill("Style: " + style[0].name, 0xFF1C1C1E, Color.WHITE, null);
        styleBtn.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Animation / cinema style").setItems(AnimationStyles.names(), (dd, w) -> {
            style[0] = AnimationStyles.ALL[w]; styleBtn.setText("Style: " + style[0].name); }).show());
        final TextView prog = tv("", 13, 0xFFBBBBBB, false);
        grid.addView(pill("\uD83C\uDFAD Read screenplay & cast voices", 0xFF2D7FF9, Color.WHITE, v -> {
            String t = box.getText().toString();
            script = ScreenplayStudio.parseScreenplay(t);
            castMap = ScreenplayStudio.cast(script.characters);
            showCast(castBox);
            prog.setText(script.allLines().isEmpty() ? "No dialogue found. Paste the screenplay first." : "Found " + script.scenes.size() + " scene(s), "
                    + script.characters.size() + " character(s), " + script.allLines().size() + " spoken line(s).");
        }), lpTop());
        grid.addView(castBox, lpTop());
        grid.addView(styleBtn, lpTop());
        grid.addView(pill("\uD83C\uDFAC Produce Film from Screenplay", 0xFFE0245E, Color.WHITE, v -> {
            String t = box.getText().toString();
            if (t.trim().isEmpty()) { prog.setText("Paste the screenplay first."); return; }
            if (script == null || !t.equals(lastParsed)) { script = ScreenplayStudio.parseScreenplay(t); castMap = ScreenplayStudio.cast(script.characters); lastParsed = t; showCast(castBox); }
            produceFilm(script, castMap, style[0], prog);
        }), lpTop());
        grid.addView(prog, lpTop());
        if (script != null) showCast(castBox);
    }

    String lastParsed = "";

    void showCast(LinearLayout castBox) {
        castBox.removeAllViews();
        if (script == null || castMap == null) return;
        castBox.addView(tv("Cast (tap a character to change the voice)", 15, Color.WHITE, true));
        for (final String ch : script.characters) {
            final TextView row = pill(ch + "  \u2192  " + castMap.get(ch).label, 0xFF1C1C1E, Color.WHITE, null);
            row.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Voice for " + ch).setItems(ScreenplayStudio.castLabels(), (dd, w) -> {
                castMap.put(ch, ScreenplayStudio.ALL_CAST[w]);
                row.setText(ch + "  \u2192  " + castMap.get(ch).label);
            }).show());
            castBox.addView(row, lpTop());
        }
    }

    void addElevenKeyDialog() {
        ElevenKeyUi.dialog(a, () -> { if ("Screenplay".equals(tab)) screenplayTab(pendingScreenplay); });
    }

    static long audioMs(File f) {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try { r.setDataSource(f.getPath()); String d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION); return d == null ? 0 : Long.parseLong(d); }
        catch (Exception e) { return 0; }
        finally { try { r.release(); } catch (Exception ignored) { } }
    }

    void produceFilm(final ScreenplayStudio.Script sc, final java.util.Map<String, ScreenplayStudio.Cast> cast, final AnimationStyles.Style style, final TextView prog) {
        if (!generating.compareAndSet(false, true)) { prog.setText("A film is already being made. Please wait for it to finish."); return; }
        bg.execute(() -> {
          try {
            try {
                if (sc.scenes.isEmpty()) { a.runOnUiThread(() -> prog.setText("Nothing to film: paste a screenplay.")); return; }
                String id = "movie-" + System.currentTimeMillis();
                File dir = new File(root(), id); new File(dir, "media").mkdirs();
                JSONArray shots = new JSONArray(), vo = new JSONArray();
                java.util.Map<String, Integer> engines = new java.util.LinkedHashMap<>();
                long at = 0; int n = 0;
                for (int si = 0; si < sc.scenes.size(); si++) {
                    ScreenplayStudio.Scene scene = sc.scenes.get(si);
                    a.runOnUiThread(() -> prog.setText("Drawing scene art\u2026"));
                    StringBuilder act = new StringBuilder(scene.heading.replaceAll("(?i)^(INT\\.|EXT\\.|INT/EXT\\.?)\\s*", ""));
                    for (String x : scene.action) act.append(". ").append(x);
                    if (act.toString().trim().isEmpty()) for (ScreenplayStudio.Line l : scene.lines) act.append(l.text).append(' ');
                    String prompt = AnimationStyles.apply("Cinematic film still. " + act.toString().trim(), style) + ". No text, no watermark.";
                    File img = new File(dir, "media/scene-" + si + ".png");
                    byte[] png = host.ai().image(prompt, "1536x1024");
                    try (FileOutputStream o = new FileOutputStream(img)) { o.write(png); }
                    List<ScreenplayStudio.Line> lines = new ArrayList<>(scene.lines);
                    if (lines.isEmpty()) {
                        shots.put(new JSONObject().put("kind", "ai_image").put("file", img.getPath()).put("duration", 4).put("move", "ken_burns").put("transition", "fade"));
                        at += 4000;
                        continue;
                    }
                    for (ScreenplayStudio.Line l : lines) {
                        n++;
                        final int nn = n;
                        a.runOnUiThread(() -> prog.setText("Recording line " + nn + " (" + l.speaker + ")\u2026"));
                        ScreenplayStudio.Cast c = cast.get(l.speaker);
                        if (c == null) c = ScreenplayStudio.NARRATOR;
                        double dur = 4;
                        try {
                            VoiceoverEngine.Result vr = VoiceoverEngine.renderLine(a, host.ai(), l.text, c, l.delivery, new File(dir, "media/line-" + n));
                            engines.put(vr.engine, engines.containsKey(vr.engine) ? engines.get(vr.engine) + 1 : 1);
                            long ms = audioMs(vr.file);
                            dur = Math.max(3, ms / 1000.0 + 0.8);
                            vo.put(new JSONObject().put("file", vr.file.getPath()).put("at_ms", at + 300));
                        } catch (Exception e) { /* keep the picture even if a line fails */ }
                        String sub = ScreenplayStudio.subtitle(l);
                        shots.put(new JSONObject().put("kind", "ai_image").put("file", img.getPath()).put("duration", dur).put("move", "ken_burns").put("transition", "none")
                                .put("title", new JSONObject().put("text", sub).put("style", "bold").put("position", "lower")));
                        at += Math.round(dur * 1000);
                    }
                }
                String card = sc.titleCard.isEmpty() ? sc.title : sc.titleCard;
                shots.put(new JSONObject().put("kind", "title_card").put("duration", 4).put("transition", "fade")
                        .put("title", new JSONObject().put("text", card).put("style", "cinematic")));
                JSONObject project = new JSONObject().put("id", id).put("title", sc.title).put("aspect", "16:9").put("premise", sc.title)
                        .put("script", "").put("created", System.currentTimeMillis()).put("shots", shots).put("music", new JSONObject().put("prompt", ""))
                        .put("voiceover_files", vo);
                VideoFix.ensureMusicBed(project, dir);
                try (FileOutputStream o = new FileOutputStream(new File(dir, "project.json"))) { o.write(project.toString(2).getBytes("UTF-8")); }
                StringBuilder eng = new StringBuilder();
                for (java.util.Map.Entry<String, Integer> en : engines.entrySet()) eng.append(eng.length() > 0 ? ", " : "").append(en.getKey()).append(" \u00D7 ").append(en.getValue());
                final String summary = eng.toString();
                a.runOnUiThread(() -> {
                    prog.setText("Assembling the film\u2026");
                    File out = new File(dir, "final.mp4");
                    StudioAssembler.assemble(a, project, out, pct -> prog.setText("Assembling " + pct + "%"), (f, err) -> {
                        if (err != null) { prog.setText("Assembly failed: " + err); return; }
                        prog.setText("Film ready: " + sc.title + (summary.isEmpty() ? "" : "\nVoices: " + summary));
                        studio.play(f);
                    });
                });
            } catch (Exception e) { a.runOnUiThread(() -> prog.setText("Couldn't make the film: " + e.getMessage())); }
          } finally { generating.set(false); }
        });
    }
}
