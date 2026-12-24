package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * v4.9.28 Pack 2: "Media Machine & Meme Studio" screen - Creditless Local Video Maker, Meme Maker,
 * Media Machine with Deploy Buttons. High-contrast, low-vision-friendly.
 */
final class MediaMachineUi {
    static final int REQ_VIDEO_PHOTOS = 9281, REQ_MEME_IMAGE = 9282;

    final Activity a;
    final File ws;
    Dialog dialog;
    LinearLayout body;
    String tab = "video";

    // creditless video state
    final List<String> photos = new ArrayList<>();
    String script = "", aspect = "16:9", theme = "obsidian_gold", secs = "4";
    boolean music = true, voice = false;
    File lastVideo;
    TextView videoStatus;
    volatile boolean rendering;

    // meme state
    String memeImage = "";
    MemeMaker.Spec meme = new MemeMaker.Spec();
    ImageView memePreview;
    Bitmap memeBitmap;
    File lastMeme;

    // media machine state
    final Set<String> selected = new LinkedHashSet<>();
    File pendingDeploy;

    MediaMachineUi(Activity a, File workspace) { this.a = a; this.ws = workspace; }

    int dp(int v) { return Ui.dp(a, v); }
    void ui(Runnable r) { a.runOnUiThread(r); }
    void toast(String s) { android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show(); }
    static String stamp() { return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()); }

    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextIsSelectable(true);
        return t;
    }
    TextView button(String s, int color, View.OnClickListener l) {
        TextView b = ElevenKeyUi.bigButton(a, s, color, l);
        b.setMinHeight(dp(56));
        return b;
    }
    LinearLayout.LayoutParams top() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(8); return p; }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0F172A); g.setCornerRadius(dp(14)); g.setStroke(dp(2), 0xFF38BDF8);
        c.setBackground(g);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        return c;
    }
    EditText input(String hint, boolean multi) {
        EditText e = ElevenKeyUi.keyField(a);
        e.setHint(hint);
        e.setTextSize(18);
        e.setHintTextColor(0xFF9CA3AF);
        if (multi) { e.setSingleLine(false); e.setMinLines(3); e.setGravity(Gravity.TOP | Gravity.START); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); }
        return e;
    }
    LinearLayout labeled(String label, View v) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(tv(label, 17, Color.WHITE, true));
        wrap.addView(v, top());
        return wrap;
    }
    CheckBox check(String label, boolean on) {
        CheckBox c = new CheckBox(a);
        c.setText(label); c.setTextSize(18); c.setTextColor(Color.WHITE); c.setChecked(on);
        c.setMinHeight(dp(52));
        c.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFF22D3EE));
        return c;
    }
    Spinner spinner(String[] items, int sel) {
        Spinner s = new Spinner(a);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(a, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int pos, View cv, android.view.ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent);
                t.setTextColor(Color.WHITE); t.setTextSize(18); t.setBackgroundColor(0xFF000000); t.setPadding(dp(10), dp(12), dp(10), dp(12));
                return t;
            }
            @Override public View getDropDownView(int pos, View cv, android.view.ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(pos, cv, parent);
                t.setTextColor(Color.WHITE); t.setTextSize(18); t.setBackgroundColor(0xFF0F172A); t.setPadding(dp(12), dp(14), dp(12), dp(14));
                return t;
            }
        };
        s.setAdapter(ad);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF000000); g.setStroke(dp(2), 0xFF22D3EE); g.setCornerRadius(dp(8));
        s.setBackground(g);
        s.setSelection(Math.max(0, sel));
        return s;
    }
    TextView output() {
        TextView t = tv("", 16, Color.WHITE, false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF000000); g.setCornerRadius(dp(10)); g.setStroke(dp(1), 0xFF38BDF8);
        t.setBackground(g); t.setPadding(dp(10), dp(10), dp(10), dp(10));
        t.setVisibility(View.GONE);
        return t;
    }
    void setOut(TextView t, String s) { ui(() -> { if (t == null) return; t.setText(s); t.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE); }); }

    void copy(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            toast(label + " copied.");
        } catch (Exception e) { toast("Copy failed: " + e.getMessage()); }
    }
    void share(File f) {
        try { Backup.shareFile(a, f, MediaMachine.mimeOf(f.getName()), "Share " + f.getName()); } catch (Exception e) { toast("Share failed: " + e.getMessage()); }
    }
    void openUrl(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("Could not open " + url); }
    }

    // ---------------- screen ----------------
    void show() { show("video"); }

    void show(String which) {
        if (dialog == null || !dialog.isShowing()) {
            Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            dialog = d;
            LinearLayout page = new LinearLayout(a);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setBackgroundColor(0xFF000000);
            page.setPadding(dp(10), dp(8), dp(10), 0);
            LinearLayout topBar = new LinearLayout(a);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.addView(button("\u2715 Close", 0xFF3A3A3C, v -> d.dismiss()));
            TextView title = tv("\uD83C\uDFAC Media Machine & Meme Studio", 20, Color.WHITE, true);
            title.setPadding(dp(12), 0, 0, 0);
            topBar.addView(title);
            page.addView(topBar);
            LinearLayout tabs = new LinearLayout(a);
            String[][] ts = {{"video", "\uD83C\uDFA5 Free Video"}, {"meme", "\uD83D\uDE02 Meme Maker"}, {"shelf", "\uD83D\uDE80 Media Machine"}};
            for (String[] t : ts) {
                final String id = t[0];
                TextView b = button(t[1], 0xFF1E3A8A, v -> render(id));
                b.setTextSize(15);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.setMargins(dp(3), dp(6), dp(3), 0);
                tabs.addView(b, lp);
            }
            page.addView(tabs);
            ScrollView sv = new ScrollView(a);
            body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(0, dp(6), 0, dp(30));
            sv.addView(body);
            page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
            d.setContentView(Ui.safe(page));
            ElevenKeyUi.keyboardFriendly(d.getWindow());
            d.show();
        }
        render(which);
    }

    void render(String which) {
        tab = which;
        body.removeAllViews();
        switch (which) {
            case "meme": renderMeme(); break;
            case "shelf": renderShelf(); break;
            default: renderVideo();
        }
    }

    // ---------------- photo picking ----------------
    void pickPhotos(int req, boolean multi) {
        try { a.startActivityForResult(PhotoPicker.intent(a, PhotoPicker.IMAGES, multi ? 20 : 1), req); }
        catch (Exception e) { toast("Could not open the photo picker: " + e.getMessage()); }
    }

    boolean onResult(int request, int result, Intent data) {
        if (request != REQ_VIDEO_PHOTOS && request != REQ_MEME_IMAGE) return false;
        if (result != Activity.RESULT_OK) return true;
        List<Uri> uris = PhotoPicker.uris(data);
        if (uris.isEmpty()) return true;
        try {
            File dir = new File(ws, request == REQ_VIDEO_PHOTOS ? "media/creditless-photos" : "memes/sources");
            dir.mkdirs();
            int i = 0;
            for (Uri u : uris) {
                File f = new File(dir, "photo-" + stamp() + "-" + (i++) + ".img");
                try (InputStream in = a.getContentResolver().openInputStream(u); FileOutputStream o = new FileOutputStream(f)) {
                    byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                }
                if (request == REQ_VIDEO_PHOTOS) photos.add(f.getAbsolutePath());
                else { memeImage = f.getAbsolutePath(); break; }
            }
            toast(request == REQ_VIDEO_PHOTOS ? photos.size() + " photo(s) ready." : "Photo ready for your meme.");
        } catch (Exception e) { toast("Could not read that photo: " + e.getMessage()); }
        if (dialog != null && dialog.isShowing()) render(tab);
        return true;
    }

    List<File> workspaceImages() {
        List<File> out = new ArrayList<>();
        for (MediaMachine.Item it : MediaMachine.index(ws)) if ("image".equals(it.kind)) out.add(it.file);
        // also pictures saved elsewhere in Workspace
        for (WorkspaceFiles.Item it : WorkspaceFiles.list(ws)) {
            File f = new File(ws, it.rel);
            if ("image".equals(MediaMachine.kindOf(f.getName())) && !out.contains(f)) out.add(f);
        }
        return out;
    }

    void chooseWorkspaceImages(boolean multi, java.util.function.Consumer<List<File>> done) {
        List<File> imgs = workspaceImages();
        if (imgs.isEmpty()) { toast("No pictures in Workspace yet."); return; }
        String[] names = new String[imgs.size()];
        for (int i = 0; i < imgs.size(); i++) names[i] = ws.toURI().relativize(imgs.get(i).toURI()).getPath();
        if (!multi) {
            new AlertDialog.Builder(a).setTitle("Pick a Workspace picture").setItems(names, (d, w) -> { List<File> l = new ArrayList<>(); l.add(imgs.get(w)); done.accept(l); }).setNegativeButton("Cancel", null).show();
            return;
        }
        boolean[] checked = new boolean[imgs.size()];
        new AlertDialog.Builder(a).setTitle("Pick Workspace pictures").setMultiChoiceItems(names, checked, (d, w, c) -> checked[w] = c)
                .setPositiveButton("Add", (d, w) -> { List<File> l = new ArrayList<>(); for (int i = 0; i < imgs.size(); i++) if (checked[i]) l.add(imgs.get(i)); done.accept(l); })
                .setNegativeButton("Cancel", null).show();
    }

    // ---------------- Creditless Local Video Maker ----------------
    EditText scriptField, secsField;

    void saveVideoFields() {
        if (scriptField != null) script = scriptField.getText().toString();
        if (secsField != null) secs = secsField.getText().toString();
    }

    void renderVideo() {
        body.addView(tv("\uD83C\uDFA5 Creditless Local Video Maker", 21, Color.WHITE, true), top());
        body.addView(tv("Makes a real MP4 on this phone. 100% free: no API keys, no credits, works offline. Photos and scene cards get smooth Ken Burns motion and cinema titles.", 16, 0xFFD1D5DB, false));
        LinearLayout c = card();
        c.addView(tv("Photos: " + photos.size(), 18, 0xFF7DD3FC, true));
        for (int i = 0; i < photos.size(); i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL);
            TextView n = tv((i + 1) + ". " + new File(photos.get(i)).getName(), 15, Color.WHITE, false);
            row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(button("\u2715", 0xFFB91C1C, v -> { saveVideoFields(); photos.remove(idx); renderVideo(); }));
            c.addView(row, top());
        }
        c.addView(button("\uD83D\uDCF7 Add Photos from Phone", 0xFF2563EB, v -> { saveVideoFields(); pickPhotos(REQ_VIDEO_PHOTOS, true); }), top());
        c.addView(button("\uD83D\uDCC2 Add Photos from Workspace", 0xFF2563EB, v -> { saveVideoFields(); chooseWorkspaceImages(true, l -> { for (File f : l) photos.add(f.getAbsolutePath()); renderVideo(); }); }), top());
        if (!photos.isEmpty()) c.addView(button("\uD83D\uDDD1\uFE0F Clear Photos", 0xFF3A3A3C, v -> { saveVideoFields(); photos.clear(); renderVideo(); }), top());
        body.addView(c, top());

        scriptField = input("Scene 1 text\n\nScene 2 text\n\nScene 3 text", true); scriptField.setMinLines(5); scriptField.setText(script);
        body.addView(labeled(photos.isEmpty() ? "Scene / storyboard text (blank line between scenes)" : "Captions (one per photo, in order; extra scenes become text cards)", scriptField), top());

        String[] aspects = {"16:9", "9:16", "1:1"};
        Spinner asp = spinner(aspects, java.util.Arrays.asList(aspects).indexOf(aspect));
        asp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) { aspect = aspects[pos]; }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        body.addView(labeled("Aspect ratio", asp), top());
        String[] themes = new String[CreditlessVideo.THEMES.length];
        int tsel = 0;
        for (int i = 0; i < themes.length; i++) { themes[i] = CreditlessVideo.THEMES[i].label; if (CreditlessVideo.THEMES[i].id.equals(theme)) tsel = i; }
        Spinner th = spinner(themes, tsel);
        th.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) { theme = CreditlessVideo.THEMES[pos].id; }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        body.addView(labeled("Visual theme (text scene cards)", th), top());
        secsField = input("4", false); secsField.setText(secs);
        secsField.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        body.addView(labeled("Seconds per scene (1 to 30)", secsField), top());
        CheckBox m = check("\uD83C\uDFB5 Ambient music bed (made on the phone)", music);
        m.setOnCheckedChangeListener((b, on) -> music = on);
        CheckBox vo = check("\uD83D\uDDE3\uFE0F Male voiceover reads each scene / caption", voice);
        vo.setOnCheckedChangeListener((b, on) -> voice = on);
        body.addView(m, top());
        body.addView(vo, top());

        videoStatus = output();
        body.addView(button("\uD83C\uDFAC Make Free Video", 0xFF15803D, v -> makeVideo()), top());
        body.addView(videoStatus, top());
        if (lastVideo != null && lastVideo.isFile()) videoActions(body, lastVideo);
    }

    void videoActions(LinearLayout parent, File f) {
        parent.addView(tv("Saved: Workspace/media/" + f.getName() + " (" + WorkspaceFiles.humanSize(f.length()) + ")", 16, 0xFF86EFAC, true), top());
        parent.addView(button("\u25B6\uFE0F Play", 0xFF2563EB, v -> playVideo(f)), top());
        parent.addView(button("\uD83D\uDCE4 Share", 0xFF7C3AED, v -> share(f)), top());
        parent.addView(button("\uD83D\uDE80 Send to Deploy", 0xFFB45309, v -> { pendingDeploy = f; selected.clear(); selected.add(f.getAbsolutePath()); render("shelf"); }), top());
    }

    void makeVideo() {
        if (rendering) { toast("A video is already being made."); return; }
        saveVideoFields();
        double s;
        try { s = Double.parseDouble(secs.trim()); } catch (Exception e) { s = 4; }
        List<CreditlessVideo.Scene> scenes = CreditlessVideo.buildScenes(script, new ArrayList<>(photos), s);
        if (scenes.isEmpty()) { toast("Add at least one photo or type scene text first."); return; }
        final boolean wantMusic = music, wantVoice = voice;
        final String asp = aspect, th = theme;
        rendering = true;
        setOut(videoStatus, "Preparing " + scenes.size() + " scene(s)\u2026");
        new Thread(() -> {
            try {
                List<short[]> narration = null;
                if (wantVoice) {
                    setOut(videoStatus, "Recording male voiceover on the phone\u2026");
                    narration = CreditlessVideo.narrate(a, scenes, new File(a.getCacheDir(), "creditless-tts"));
                    // stretch scenes so narration is never cut off
                    for (int i = 0; i < scenes.size(); i++) {
                        short[] n = narration.get(i);
                        if (n != null) scenes.get(i).seconds = Math.max(scenes.get(i).seconds, n.length / (double) CreditlessVideo.RATE + 0.6);
                    }
                }
                double total = CreditlessVideo.totalSeconds(scenes);
                short[] audio = null;
                if (wantMusic || wantVoice) audio = CreditlessVideo.mixAudio(total, wantMusic, narration, CreditlessVideo.starts(scenes));
                File out = new File(new File(ws, "media"), "creditless-" + stamp() + ".mp4");
                CreditlessVideo.render(a, scenes, asp, th, audio, out, (p, stage) -> setOut(videoStatus, stage + " \u2014 " + p + "%"));
                boolean sound = VideoFix.hasAudioTrack(out);
                lastVideo = out;
                String msg = "Done! " + String.format(Locale.US, "%.1f", total) + " s, " + asp + ", " + (sound ? "with sound." : (wantMusic || wantVoice) ? "but no sound track was found." : "silent (music and voice were off).");
                setOut(videoStatus, msg);
                ui(() -> render("video"));
            } catch (Throwable e) {
                setOut(videoStatus, "Video failed: " + e.getMessage());
            } finally { rendering = false; }
        }, "creditless-video").start();
    }

    void playVideo(File f) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(Color.BLACK);
        l.addView(button("\u2715 Close", 0xFF3A3A3C, v -> d.dismiss()), top());
        VideoView vv = new VideoView(a);
        l.addView(vv, new LinearLayout.LayoutParams(-1, 0, 1f));
        l.addView(button("\uD83D\uDCE4 Share", 0xFF7C3AED, v -> share(f)), top());
        d.setContentView(Ui.safe(l));
        vv.setVideoPath(f.getAbsolutePath());
        vv.setMediaController(new android.widget.MediaController(a));
        vv.setOnPreparedListener(mp -> vv.start());
        vv.setOnErrorListener((mp, what, extra) -> { toast("Could not play this video here."); return true; });
        d.setOnDismissListener(x -> vv.stopPlayback());
        d.show();
    }

    void viewImage(File f) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(Color.BLACK);
        l.addView(button("\u2715 Close", 0xFF3A3A3C, v -> d.dismiss()), top());
        ImageView iv = new ImageView(a);
        Bitmap b = CreditlessVideo.loadPhoto(f.getAbsolutePath(), 2048);
        if (b != null) iv.setImageBitmap(b);
        iv.setAdjustViewBounds(true);
        l.addView(iv, new LinearLayout.LayoutParams(-1, 0, 1f));
        l.addView(button("\uD83D\uDCE4 Share", 0xFF7C3AED, v -> share(f)), top());
        d.setContentView(Ui.safe(l));
        d.show();
    }

    void playAudio(File f) {
        try {
            android.media.MediaPlayer mp = new android.media.MediaPlayer();
            mp.setDataSource(f.getAbsolutePath());
            mp.setOnCompletionListener(android.media.MediaPlayer::release);
            mp.prepare();
            mp.start();
            toast("Playing " + f.getName());
        } catch (Exception e) { toast("Could not play: " + e.getMessage()); }
    }

    // ---------------- Meme Maker ----------------
    EditText topField, botField, tagField;

    void saveMemeFields() {
        if (topField != null) meme.top = topField.getText().toString();
        if (botField != null) meme.bottom = botField.getText().toString();
        if (tagField != null) meme.watermark = tagField.getText().toString();
    }

    void renderMeme() {
        body.addView(tv("\uD83D\uDE02 Meme Maker", 21, Color.WHITE, true), top());
        body.addView(tv("Free, on this phone, no credits. Pick a photo or a bold backdrop, add top and bottom text, preview, then save a full-resolution PNG.", 16, 0xFFD1D5DB, false));
        meme.image = memeImage;
        LinearLayout c = card();
        c.addView(tv(memeImage.isEmpty() ? "Backdrop: " + MemeMaker.BACKDROPS[meme.backdrop] : "Photo: " + new File(memeImage).getName(), 18, 0xFF7DD3FC, true));
        c.addView(button("\uD83D\uDCF7 Pick Photo from Phone", 0xFF2563EB, v -> { saveMemeFields(); pickPhotos(REQ_MEME_IMAGE, false); }), top());
        c.addView(button("\uD83D\uDCC2 Pick Picture from Workspace", 0xFF2563EB, v -> { saveMemeFields(); chooseWorkspaceImages(false, l -> { memeImage = l.get(0).getAbsolutePath(); renderMeme(); }); }), top());
        if (!memeImage.isEmpty()) c.addView(button("\uD83C\uDFA8 Use a Built-in Backdrop Instead", 0xFF3A3A3C, v -> { saveMemeFields(); memeImage = ""; renderMeme(); }), top());
        Spinner bd = spinner(MemeMaker.BACKDROPS, meme.backdrop);
        bd.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) { if (meme.backdrop != pos) { meme.backdrop = pos; if (memeImage.isEmpty()) updateMemePreview(); } }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        c.addView(labeled("Built-in backdrop style", bd), top());
        body.addView(c, top());

        topField = input("TOP TEXT", true); topField.setMinLines(1); topField.setText(meme.top);
        botField = input("BOTTOM TEXT", true); botField.setMinLines(1); botField.setText(meme.bottom);
        tagField = input("@yourtag", false); tagField.setText(meme.watermark);
        body.addView(labeled("Top text", topField), top());
        body.addView(labeled("Bottom text", botField), top());
        body.addView(labeled("Watermark / tag (optional)", tagField), top());

        Spinner st = spinner(MemeMaker.STYLES, meme.style);
        st.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) { meme.style = pos; }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        body.addView(labeled("Text style", st), top());
        Spinner sz = spinner(MemeMaker.SIZES, meme.size);
        sz.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) { meme.size = pos; }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        body.addView(labeled("Text size", sz), top());
        CheckBox sq = check("Square 1080x1080 (otherwise keep the photo's shape)", meme.square || memeImage.isEmpty());
        sq.setOnCheckedChangeListener((b, on) -> meme.square = on);
        meme.square = meme.square || memeImage.isEmpty();
        body.addView(sq, top());

        memePreview = new ImageView(a);
        memePreview.setAdjustViewBounds(true);
        memePreview.setBackgroundColor(Color.BLACK);
        body.addView(button("\uD83D\uDC40 Update Preview", 0xFF2563EB, v -> updateMemePreview()), top());
        body.addView(memePreview, top());
        body.addView(button("\uD83D\uDCBE Save Meme PNG", 0xFF15803D, v -> saveMeme()), top());
        if (lastMeme != null && lastMeme.isFile()) {
            body.addView(tv("Saved: Workspace/memes/" + lastMeme.getName(), 16, 0xFF86EFAC, true), top());
            body.addView(button("\uD83D\uDCE4 Share", 0xFF7C3AED, v -> share(lastMeme)), top());
            final File lm = lastMeme;
            body.addView(button("\uD83D\uDE80 Deploy", 0xFFB45309, v -> { pendingDeploy = lm; selected.clear(); selected.add(lm.getAbsolutePath()); render("shelf"); }), top());
        }
        updateMemePreview();
    }

    void updateMemePreview() {
        saveMemeFields();
        meme.image = memeImage;
        try {
            Bitmap b = MemeMaker.render(meme);
            memeBitmap = b;
            if (memePreview != null) memePreview.setImageBitmap(b);
        } catch (Throwable e) { toast("Preview failed: " + e.getMessage()); }
    }

    void saveMeme() {
        updateMemePreview();
        try {
            if (memeBitmap == null) throw new Exception("Nothing to save.");
            File f = new File(new File(ws, "memes"), "meme-" + stamp() + ".png");
            MemeMaker.savePng(memeBitmap, f);
            lastMeme = f;
            toast("Meme saved to Workspace/memes/" + f.getName());
            renderMeme();
        } catch (Exception e) { toast("Save failed: " + e.getMessage()); }
    }

    // ---------------- Media Machine ----------------
    void renderShelf() {
        body.addView(tv("\uD83D\uDE80 Media Machine", 21, Color.WHITE, true), top());
        body.addView(tv("All your videos, memes, images and audio from Workspace (media, memes, studio, interviews, images). Tick items, then deploy.", 16, 0xFFD1D5DB, false));
        if (pendingDeploy != null) { body.addView(tv("Ready to deploy: " + pendingDeploy.getName(), 17, 0xFFFDE68A, true), top()); pendingDeploy = null; }
        List<MediaMachine.Item> items = MediaMachine.index(ws);
        body.addView(tv(items.size() + " item(s), " + selected.size() + " selected", 17, 0xFF7DD3FC, true), top());

        LinearLayout dep = card();
        dep.addView(tv("Deploy Selected", 20, Color.WHITE, true));
        EditText title = input("CallVars Media Showcase", false); title.setText("CallVars Media Showcase");
        EditText repo = input("callvars-media-showcase", false); repo.setText("callvars-media-showcase");
        dep.addView(labeled("Showcase page title", title), top());
        dep.addView(labeled("GitHub Pages repository name", repo), top());
        TextView depOut = output();
        ImageView qr = new ImageView(a);
        dep.addView(button("\uD83D\uDE80 Deploy to GitHub Pages", 0xFF15803D, v -> deployPages(title.getText().toString(), repo.getText().toString(), depOut, qr)), top());
        dep.addView(button("\u2601\uFE0F Deploy to Cloudinary", 0xFF2563EB, v -> deployCloudinary(depOut)), top());
        dep.addView(button("\uD83D\uDCE4 Share Everywhere", 0xFF7C3AED, v -> shareSelected()), top());
        dep.addView(depOut, top());
        dep.addView(qr, top());
        body.addView(dep, top());

        if (items.isEmpty()) body.addView(tv("Nothing here yet. Make a free video or a meme first.", 17, Color.WHITE, false), top());
        for (MediaMachine.Item it : items) {
            LinearLayout c = card();
            CheckBox cb = check(("video".equals(it.kind) ? "\uD83C\uDFA5 " : "audio".equals(it.kind) ? "\uD83D\uDD0A " : "\uD83D\uDDBC\uFE0F ") + it.rel, selected.contains(it.file.getAbsolutePath()));
            cb.setOnCheckedChangeListener((b, on) -> { if (on) selected.add(it.file.getAbsolutePath()); else selected.remove(it.file.getAbsolutePath()); });
            c.addView(cb);
            c.addView(tv(WorkspaceFiles.humanSize(it.size) + " \u00B7 " + new SimpleDateFormat("MMM d, h:mm a", Locale.US).format(new Date(it.modified)), 14, 0xFF9CA3AF, false));
            if ("image".equals(it.kind)) {
                ImageView iv = new ImageView(a);
                Bitmap b = CreditlessVideo.loadPhoto(it.file.getAbsolutePath(), 480);
                if (b != null) iv.setImageBitmap(b);
                iv.setAdjustViewBounds(true);
                iv.setMaxHeight(dp(220));
                c.addView(iv, top());
            }
            c.addView(button("video".equals(it.kind) ? "\u25B6\uFE0F Play" : "audio".equals(it.kind) ? "\u25B6\uFE0F Play" : "\uD83D\uDC41\uFE0F View", 0xFF2563EB, v -> {
                if ("video".equals(it.kind)) playVideo(it.file); else if ("audio".equals(it.kind)) playAudio(it.file); else viewImage(it.file);
            }), top());
            c.addView(button("\uD83D\uDCE4 Share", 0xFF7C3AED, v -> share(it.file)), top());
            body.addView(c, top());
        }
    }

    List<File> selectedFiles() {
        List<File> out = new ArrayList<>();
        for (String p : selected) { File f = new File(p); if (f.isFile()) out.add(f); }
        return out;
    }

    void deployPages(String title, String repo, TextView out, ImageView qr) {
        List<File> files = selectedFiles();
        if (files.isEmpty()) { toast("Tick at least one media item first."); return; }
        if (UaiEosHub.ghToken(a).isEmpty()) { setOut(out, "No GitHub token saved. Add one in Settings or My Keys & Health (a token with repo permissions)."); return; }
        setOut(out, "Publishing " + files.size() + " item(s) to GitHub Pages\u2026");
        new Thread(() -> {
            try {
                File site = MediaMachine.buildShowcaseSite(ws, files, title);
                UaiEosHub.DeployResult r = MediaMachine.deployShowcase(a, site, repo);
                setOut(out, "Published " + r.files + " file(s) to " + r.repo + ".\n" + r.pagesNote + "\nLive URL: " + r.url + "\n(A new site can take a minute to go live.)");
                ui(() -> {
                    try { qr.setImageBitmap(UaiEosHub.qr(r.url, dp(300))); } catch (Exception ignored) { }
                    qr.setOnClickListener(v -> openUrl(r.url));
                    LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.VERTICAL);
                    body.addView(button("\uD83D\uDD17 Open Live Showcase", 0xFF2563EB, v -> openUrl(r.url)), body.indexOfChild(qr) + 1);
                    body.addView(button("\uD83D\uDCCB Copy Live URL", 0xFF3A3A3C, v -> copy("Live URL", r.url)), body.indexOfChild(qr) + 2);
                });
            } catch (Exception e) { setOut(out, "GitHub Pages deploy failed: " + e.getMessage()); }
        }, "media-pages").start();
    }

    void deployCloudinary(TextView out) {
        List<File> files = selectedFiles();
        if (files.isEmpty()) { toast("Tick at least one media item first."); return; }
        String cloud = MediaMachine.cloudName(a), preset = MediaMachine.uploadPreset(a);
        try { MediaMachine.validateCloudinary(cloud, preset); }
        catch (Exception e) { setOut(out, e.getMessage()); return; }
        setOut(out, "Uploading " + files.size() + " item(s) to Cloudinary\u2026");
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            List<String> urls = new ArrayList<>();
            for (File f : files) {
                try { String u = MediaMachine.uploadCloudinary(cloud, preset, f); urls.add(u); sb.append(f.getName()).append("\n").append(u).append("\n\n"); }
                catch (Exception e) { sb.append(f.getName()).append(": ").append(e.getMessage()).append("\n\n"); }
            }
            setOut(out, sb.toString().trim());
            if (!urls.isEmpty()) ui(() -> body.addView(button("\uD83D\uDCCB Copy Cloudinary URL" + (urls.size() > 1 ? "s" : ""), 0xFF3A3A3C, v -> copy("Cloudinary URL", String.join("\n", urls))), body.indexOfChild(out) + 1));
        }, "media-cloudinary").start();
    }

    void shareSelected() {
        List<File> files = selectedFiles();
        if (files.isEmpty()) { toast("Tick at least one media item first."); return; }
        if (files.size() == 1) { share(files.get(0)); return; }
        try {
            ArrayList<Uri> uris = new ArrayList<>();
            for (File f : files) uris.add(androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".files", f));
            Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(i, "Share media"));
        } catch (Exception e) { toast("Share failed: " + e.getMessage()); }
    }
}
