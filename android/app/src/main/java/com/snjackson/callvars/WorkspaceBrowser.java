package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;

/** v4.9.11: interactive Workspace browser with Play, Edit and Share right on every file card. */
final class WorkspaceBrowser {
    private final Activity a;
    private final File root;
    private final CreativeStudio studio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout listBox;
    private TextView copySource;

    WorkspaceBrowser(Activity a, File root, CreativeStudio studio) {
        this.a = a;
        this.root = root;
        this.studio = studio;
    }

    private void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }

    private Button big(String label, int color, View.OnClickListener l) {
        Button b = Ui.pill(a, label, color, l);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        return b;
    }

    private void addBig(LinearLayout parent, Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 52));
        lp.setMargins(0, Ui.dp(a, 6), 0, 0);
        parent.addView(b, lp);
    }

    /** Fills the existing code panel with file cards instead of the plain text listing. */
    void showIn(LinearLayout panelBody, View oldListing, TextView title, Button copyButton) {
        title.setText("Workspace");
        if (oldListing != null) oldListing.setVisibility(View.GONE);
        if (listBox == null) {
            listBox = new LinearLayout(a);
            listBox.setOrientation(LinearLayout.VERTICAL);
            ScrollView sv = new ScrollView(a);
            sv.addView(listBox);
            panelBody.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        ((View) listBox.getParent()).setVisibility(View.VISIBLE);
        copyButton.setText("Copy List");
        render();
    }

    void hide() {
        if (listBox != null) ((View) listBox.getParent()).setVisibility(View.GONE);
    }

    String listText() {
        StringBuilder sb = new StringBuilder();
        for (WorkspaceFiles.Item it : WorkspaceFiles.list(root)) sb.append(it.rel).append(" (").append(it.file.length()).append(" bytes)\n");
        return sb.length() == 0 ? "The workspace is empty." : sb.toString();
    }

    void render() {
        if (listBox == null) return;
        listBox.removeAllViews();
        List<WorkspaceFiles.Item> items = WorkspaceFiles.list(root);
        TextView hint = new TextView(a);
        hint.setText(items.isEmpty() ? "The workspace is empty." : items.size() + " files. Videos are listed first. Tap Play, Edit or Share.");
        hint.setTextColor(0xFFE6EDF3);
        hint.setTextSize(15);
        listBox.addView(hint);
        for (WorkspaceFiles.Item it : items) listBox.addView(card(it), cardLp());
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, Ui.dp(a, 10), 0, 0);
        return lp;
    }

    private LinearLayout card(WorkspaceFiles.Item it) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 12));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF1F2937);
        bg.setCornerRadius(Ui.dp(a, 12));
        card.setBackground(bg);

        TextView badge = new TextView(a);
        badge.setText(WorkspaceFiles.badge(it.kind));
        badge.setTextColor(0xFF93C5FD);
        badge.setTextSize(13);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(badge);

        TextView name = new TextView(a);
        name.setText(it.file.getName());
        name.setTextColor(Color.WHITE);
        name.setTextSize(19);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(name);

        TextView meta = new TextView(a);
        String folder = WorkspaceFiles.folder(it.rel);
        meta.setText(WorkspaceFiles.humanSize(it.file.length()) + (folder.isEmpty() ? "" : "  ·  " + folder));
        meta.setTextColor(0xFFD1D5DB);
        meta.setTextSize(14);
        card.addView(meta);

        switch (it.kind) {
            case VIDEO:
                addBig(card, big("▶ Play in CallVars", 0xFF15803D, v -> playVideo(it.file)));
                addBig(card, big("✏ Edit Video", 0xFF2563EB, v -> editVideo(it.file)));
                addBig(card, big("📤 Share", 0xFF7C3AED, v -> share(it.file)));
                addBig(card, big("💾 Save to Gallery", 0xFF4B5563, v -> saveToGallery(it.file)));
                card.setOnClickListener(v -> playVideo(it.file));
                break;
            case AUDIO:
                addBig(card, big("▶ Play", 0xFF15803D, v -> playAudio(it.file)));
                addBig(card, big("📤 Share", 0xFF7C3AED, v -> share(it.file)));
                card.setOnClickListener(v -> playAudio(it.file));
                break;
            case IMAGE:
                addBig(card, big("👁 View", 0xFF15803D, v -> viewImage(it.file)));
                addBig(card, big("📤 Share", 0xFF7C3AED, v -> share(it.file)));
                addBig(card, big("💾 Save to Gallery", 0xFF4B5563, v -> saveToGallery(it.file)));
                card.setOnClickListener(v -> viewImage(it.file));
                break;
            case PROJECT:
                addBig(card, big("🎬 Open in Video Studio", 0xFF2563EB, v -> openStudio(it.file.getParentFile())));
                addBig(card, big("✏ Edit", 0xFF1D4ED8, v -> editText(it.file)));
                addBig(card, big("📤 Share", 0xFF7C3AED, v -> share(it.file)));
                break;
            case TEXT:
                addBig(card, big("✏ Edit", 0xFF2563EB, v -> editText(it.file)));
                addBig(card, big("📤 Share", 0xFF7C3AED, v -> share(it.file)));
                break;
            default:
                addBig(card, big("📤 Share", 0xFF7C3AED, v -> share(it.file)));
        }
        return card;
    }

    private void share(File f) { Backup.shareFile(a, f, WorkspaceFiles.mime(f.getName()), "Share " + f.getName()); }

    private void openStudio(File dir) {
        if (studio == null || dir == null) { toast("Video Studio isn't available."); return; }
        studio.openProjectDir(dir);
    }

    private void editVideo(File video) {
        File project = WorkspaceFiles.projectFor(video);
        if (project != null) { openStudio(project.getParentFile()); return; }
        if (studio != null) {
            toast("This video has no saved project. Opening Creative Studio, where you can make and edit movies.");
            studio.page();
        } else toast("Video Studio isn't available.");
    }

    private static String clock(int ms) {
        int s = Math.max(0, ms) / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    void playVideo(File f) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar);
        LinearLayout rootL = new LinearLayout(a);
        rootL.setOrientation(LinearLayout.VERTICAL);
        rootL.setBackgroundColor(Color.BLACK);

        TextView title = new TextView(a);
        title.setText(f.getName());
        title.setTextColor(Color.WHITE);
        title.setTextSize(17);
        title.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 4));
        rootL.addView(title);

        FrameLayout stage = new FrameLayout(a);
        VideoView vv = new VideoView(a);
        stage.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        rootL.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout controls = new LinearLayout(a);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 10));
        TextView time = new TextView(a);
        time.setTextColor(Color.WHITE);
        time.setTextSize(15);
        time.setText("0:00 / 0:00");
        controls.addView(time);
        SeekBar seek = new SeekBar(a);
        seek.setMax(1000);
        controls.addView(seek, new LinearLayout.LayoutParams(-1, Ui.dp(a, 40)));
        Button playPause = big("❚❚ Pause", 0xFF15803D, null);
        addBig(controls, playPause);
        addBig(controls, big("⛶ Fullscreen", 0xFF374151, v -> {
            boolean full = controls.getVisibility() == View.VISIBLE && title.getVisibility() == View.VISIBLE && stage.getTag() == null;
            if (stage.getTag() == null) {
                stage.setTag("full");
                title.setVisibility(View.GONE);
                ((Button) v).setText("Exit Fullscreen");
            } else {
                stage.setTag(null);
                title.setVisibility(View.VISIBLE);
                ((Button) v).setText("⛶ Fullscreen");
            }
        }));
        addBig(controls, big("✏ Edit Video", 0xFF2563EB, v -> { d.dismiss(); editVideo(f); }));
        addBig(controls, big("📤 Share", 0xFF7C3AED, v -> share(f)));
        addBig(controls, big("💾 Save to Gallery", 0xFF4B5563, v -> saveToGallery(f)));
        addBig(controls, big("Close", 0xFF6B7280, v -> d.dismiss()));
        ScrollView cs = new ScrollView(a);
        cs.addView(controls);
        rootL.addView(cs, new LinearLayout.LayoutParams(-1, -2));

        final boolean[] seeking = {false};
        vv.setVideoURI(Uri.fromFile(f));
        vv.setOnPreparedListener(mp -> {
            mp.setLooping(false);
            vv.start();
            playPause.setText("❚❚ Pause");
            tick(vv, seek, time, seeking, d);
        });
        vv.setOnCompletionListener(mp -> playPause.setText("▶ Play"));
        vv.setOnErrorListener((mp, what, extra) -> {
            title.setText(f.getName() + " — this phone couldn't play this video (error " + what + "/" + extra + "). Try Share to open it in another player.");
            return true;
        });
        playPause.setOnClickListener(v -> {
            if (vv.isPlaying()) { vv.pause(); playPause.setText("▶ Play"); }
            else { vv.start(); playPause.setText("❚❚ Pause"); }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser && vv.getDuration() > 0) vv.seekTo((int) ((long) p * vv.getDuration() / 1000));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { seeking[0] = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { seeking[0] = false; }
        });
        d.setContentView(rootL);
        d.setOnDismissListener(x -> vv.stopPlayback());
        d.show();
    }

    private void tick(VideoView vv, SeekBar seek, TextView time, boolean[] seeking, Dialog d) {
        if (!d.isShowing()) return;
        try {
            int pos = vv.getCurrentPosition(), dur = vv.getDuration();
            if (!seeking[0] && dur > 0) seek.setProgress((int) ((long) pos * 1000 / dur));
            time.setText(clock(pos) + " / " + clock(dur));
        } catch (Exception ignored) { }
        main.postDelayed(() -> tick(vv, seek, time, seeking, d), 500);
    }

    void playAudio(File f) {
        final MediaPlayer mp = new MediaPlayer();
        try {
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
        } catch (Exception e) {
            toast("Couldn't play " + f.getName() + ": " + e.getMessage());
            return;
        }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
        TextView time = new TextView(a);
        time.setTextSize(16);
        time.setText("0:00 / " + clock(mp.getDuration()));
        box.addView(time);
        SeekBar seek = new SeekBar(a);
        seek.setMax(1000);
        box.addView(seek, new LinearLayout.LayoutParams(-1, Ui.dp(a, 44)));
        Button pp = big("❚❚ Pause", 0xFF15803D, null);
        addBig(box, pp);
        addBig(box, big("📤 Share", 0xFF7C3AED, v -> share(f)));
        final boolean[] seeking = {false};
        final Dialog[] dlg = new Dialog[1];
        Runnable[] loop = new Runnable[1];
        loop[0] = () -> {
            if (dlg[0] == null || !dlg[0].isShowing()) return;
            try {
                if (!seeking[0] && mp.getDuration() > 0) seek.setProgress((int) ((long) mp.getCurrentPosition() * 1000 / mp.getDuration()));
                time.setText(clock(mp.getCurrentPosition()) + " / " + clock(mp.getDuration()));
            } catch (Exception ignored) { }
            main.postDelayed(loop[0], 500);
        };
        pp.setOnClickListener(v -> {
            if (mp.isPlaying()) { mp.pause(); pp.setText("▶ Play"); }
            else { mp.start(); pp.setText("❚❚ Pause"); }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) mp.seekTo((int) ((long) p * mp.getDuration() / 1000));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { seeking[0] = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { seeking[0] = false; }
        });
        mp.start();
        dlg[0] = new AlertDialog.Builder(a).setTitle(f.getName()).setView(box).setPositiveButton("Close", null).create();
        dlg[0].setOnDismissListener(x -> { try { mp.stop(); } catch (Exception ignored) { } mp.release(); });
        dlg[0].show();
        main.post(loop[0]);
    }

    void viewImage(File f) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.BLACK);
        ImageView iv = new ImageView(a);
        iv.setImageBitmap(BitmapFactory.decodeFile(f.getAbsolutePath()));
        iv.setAdjustViewBounds(true);
        box.addView(iv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout ctl = new LinearLayout(a);
        ctl.setOrientation(LinearLayout.VERTICAL);
        ctl.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 10));
        addBig(ctl, big("📤 Share", 0xFF7C3AED, v -> share(f)));
        addBig(ctl, big("💾 Save to Gallery", 0xFF4B5563, v -> saveToGallery(f)));
        addBig(ctl, big("Close", 0xFF6B7280, v -> d.dismiss()));
        box.addView(ctl);
        d.setContentView(box);
        d.show();
    }

    void editText(File f) {
        String text;
        try { text = WorkspaceFiles.readText(f); }
        catch (Exception e) { toast("Couldn't read " + f.getName() + ": " + e.getMessage()); return; }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        EditText ed = new EditText(a);
        ed.setText(text);
        ed.setTextSize(16);
        ed.setGravity(Gravity.TOP | Gravity.START);
        ed.setMinLines(12);
        ed.setHorizontallyScrolling(false);
        box.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        addBig(box, big("📋 Copy", 0xFF4B5563, v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Activity.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText(f.getName(), ed.getText()));
            toast("Copied");
        }));
        addBig(box, big("📤 Share", 0xFF7C3AED, v -> share(f)));
        if (f.getName().equals("project.json")) addBig(box, big("🎬 Open in Video Studio", 0xFF2563EB, v -> openStudio(f.getParentFile())));
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("Edit " + f.getName()).setView(sv)
                .setPositiveButton("💾 Save Changes", (d, w) -> {
                    try { WorkspaceFiles.writeText(f, ed.getText().toString()); toast("Saved " + f.getName()); render(); }
                    catch (Exception e) { toast("Couldn't save: " + e.getMessage()); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    void saveToGallery(File f) {
        WorkspaceFiles.Kind k = WorkspaceFiles.kind(f.getName());
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
            v.put(MediaStore.MediaColumns.MIME_TYPE, WorkspaceFiles.mime(f.getName()));
            Uri collection;
            if (Build.VERSION.SDK_INT >= 29) {
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, (k == WorkspaceFiles.Kind.IMAGE ? "Pictures" : "Movies") + "/CallVars");
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                collection = k == WorkspaceFiles.Kind.IMAGE ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            } else {
                collection = k == WorkspaceFiles.Kind.IMAGE ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            }
            Uri uri = a.getContentResolver().insert(collection, v);
            if (uri == null) throw new Exception("Gallery refused the file");
            try (FileInputStream in = new FileInputStream(f); OutputStream out = a.getContentResolver().openOutputStream(uri)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                a.getContentResolver().update(uri, done, null, null);
            }
            toast("Saved " + f.getName() + " to Gallery");
        } catch (Exception e) {
            toast("Couldn't save to Gallery: " + e.getMessage());
        }
    }
}
