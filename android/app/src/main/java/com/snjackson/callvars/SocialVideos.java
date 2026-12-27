package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 4.1 Social videos: post (upload) videos to TikTok, Instagram, Facebook, X, YouTube, Snapchat, Threads, WhatsApp and
 * any other app through Android's own share hand-off, and save (download) videos into the app's library.
 *
 * Saving works three honest ways: (1) Share a video file from any app to Call_Vars (TikTok "Save video" / Share,
 * the gallery, Files), (2) paste a direct video link (a link that is the video file itself), or (3) for TikTok,
 * Instagram, Facebook and X post pages, open the post in its own app and use that app's Save or Download option
 * (it appears where the creator allows it), or request your own posted videos from the platform's
 * "Download your data" page. The app does not scrape those sites: that breaks their terms and Google Play policy.
 */
final class SocialVideos {
    static final int REQ_PICK = 7410;
    static final int REQ_RECORD = 7411;
    static final int REQ_IMPORT = 7412;

    /** name, packages (first installed wins), optional extra action. */
    static final String[][] PLATFORMS = {
            {"TikTok", "com.zhiliaoapp.musically,com.ss.android.ugc.trill"},
            {"Instagram Reels / Feed", "com.instagram.android"},
            {"Instagram Story", "com.instagram.android", "com.instagram.share.ADD_TO_STORY"},
            {"Facebook", "com.facebook.katana,com.facebook.lite"},
            {"X (Twitter)", "com.twitter.android"},
            {"YouTube (Shorts)", "com.google.android.youtube"},
            {"Snapchat", "com.snapchat.android"},
            {"Threads", "com.instagram.barcelona"},
            {"WhatsApp", "com.whatsapp,com.whatsapp.w4b"},
            {"Other app (share sheet)", ""},
    };

    /** Where each platform lets you download your own posted videos. */
    static final String[][] OWN_DATA = {
            {"TikTok", "https://www.tiktok.com/setting/download-your-data"},
            {"Instagram", "https://accountscenter.instagram.com/info_and_permissions/dyi/"},
            {"Facebook", "https://accountscenter.facebook.com/info_and_permissions/dyi/"},
            {"X", "https://x.com/settings/download_your_data"},
    };

    private final Activity a;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Dialog pageDlg;
    private String pendingLink;

    SocialVideos(Activity a) { this.a = a; }

    File library() {
        File root = a.getExternalFilesDir(null);
        if (root == null) root = a.getFilesDir();
        File d = new File(root, "workspace/social");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    // ---------- Page ----------

    void page() { page(null); }

    void page(String link) {
        Dialog[] d = new Dialog[1];
        LinearLayout form = Ui.page(a, "Social videos", d);
        pageDlg = d[0];

        Ui.header(form, "Post a video");
        Ui.note(form, "Pick a video, choose TikTok, Instagram, Facebook, X, YouTube, Snapchat, Threads, WhatsApp or any app, "
                + "and it opens that app's post screen with the video loaded. You finish the post there. Your caption is copied so you can paste it.");
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "From gallery", 0xFF2D7FF9, v -> pick(REQ_PICK)),
                Ui.pill(a, "Record new", 0xFF34C759, v -> record())));

        Ui.header(form, "Save a video");
        Ui.note(form, "Fastest: in TikTok, Instagram, Facebook or X tap Share, then " + BuildConfig.DISPLAY_NAME + ", and the video lands here. "
                + "Or paste a direct video link below.");
        EditText url = Ui.field(form, "Link", link == null ? "" : link, false);
        url.setHint("https://…");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "Save", 0xFF2D7FF9, v -> saveLink(url.getText().toString().trim())),
                Ui.pill(a, "Import file", 0xFF8E8E93, v -> pick(REQ_IMPORT))));
        Ui.note(form, "Your own posted videos: download them from each platform's data page.");
        LinearLayout own = new LinearLayout(a);
        own.setOrientation(LinearLayout.HORIZONTAL);
        for (String[] o : OWN_DATA) {
            android.widget.Button b = Ui.pill(a, o[0], 0xFF8E8E93, v -> open(o[1], null));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 40), 1f);
            p.setMargins(0, Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
            own.addView(b, p);
        }
        form.addView(own);

        Ui.header(form, "My videos");
        File[] files = library().listFiles(f -> f.isFile() && f.length() > 0);
        if (files == null || files.length == 0) Ui.note(form, "Nothing saved yet.");
        else {
            Arrays.sort(files, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            for (File f : files) {
                TextView t = new TextView(a);
                t.setText(f.getName() + "  \u00B7  " + (f.length() / 1024 / 1024 > 0 ? (f.length() / 1024 / 1024) + " MB" : (f.length() / 1024) + " KB"));
                t.setTextColor(0xFF111111);
                t.setPadding(0, Ui.dp(a, 10), 0, 0);
                form.addView(t);
                form.addView(Ui.buttonRow(a,
                        Ui.pill(a, "Play", 0xFF2D7FF9, v -> Ui.playVideo(a, Uri.fromFile(f))),
                        Ui.pill(a, "Post", 0xFF34C759, v -> chooseAndPost(shareUri(f), mime(f)))));
                form.addView(Ui.buttonRow(a,
                        Ui.pill(a, "Gallery", 0xFF8E8E93, v -> toast(toGallery(f))),
                        Ui.pill(a, "Delete", 0xFFFF3B30, v -> new AlertDialog.Builder(a).setMessage("Delete " + f.getName() + "?")
                                .setPositiveButton("Delete", (x, w) -> { f.delete(); refresh(); })
                                .setNegativeButton("Cancel", null).show())));
            }
        }
        if (link != null && !link.isEmpty()) a.getWindow().getDecorView().post(() -> saveLink(link));
    }

    private void refresh() {
        if (pageDlg != null && pageDlg.isShowing()) pageDlg.dismiss();
        page();
    }

    // ---------- Posting ----------

    private void pick(int req) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE);
        a.startActivityForResult(Intent.createChooser(i, req == REQ_IMPORT ? "Import a video" : "Video to post"), req);
    }

    private void record() {
        a.startActivityForResult(new Intent(MediaStore.ACTION_VIDEO_CAPTURE), REQ_RECORD);
    }

    boolean onResult(int req, int res, Intent data) {
        if (req != REQ_PICK && req != REQ_RECORD && req != REQ_IMPORT) return false;
        if (res != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri src = data.getData();
        toast("Getting the video ready\u2026");
        io.execute(() -> {
            try {
                File f = copyIn(src, null);
                a.runOnUiThread(() -> {
                    if (req == REQ_IMPORT) { toast("Saved " + f.getName()); refresh(); }
                    else { chooseAndPost(shareUri(f), mime(f)); }
                });
            } catch (Exception e) {
                a.runOnUiThread(() -> toast("Couldn't open that video: " + e.getMessage()));
            }
        });
        return true;
    }

    void chooseAndPost(Uri video, String type) {
        String[] names = new String[PLATFORMS.length];
        for (int i = 0; i < PLATFORMS.length; i++)
            names[i] = PLATFORMS[i][0] + (PLATFORMS[i][1].isEmpty() || installedPkg(PLATFORMS[i]) != null ? "" : "  (not installed)");
        new AlertDialog.Builder(a).setTitle("Post to").setItems(names, (d, w) -> askCaption(PLATFORMS[w], video, type)).show();
    }

    private void askCaption(String[] platform, Uri video, String type) {
        EditText cap = new EditText(a);
        cap.setHint("Caption and #hashtags (optional)");
        int p = Ui.dp(a, 20);
        LinearLayout box = new LinearLayout(a);
        box.setPadding(p, 0, p, 0);
        box.addView(cap, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(a).setTitle(platform[0]).setView(box)
                .setPositiveButton("Open " + platform[0].split(" ")[0], (d, w) -> post(platform, video, type, cap.getText().toString().trim()))
                .setNegativeButton("Cancel", null).show();
    }

    /** Opens the platform's own post screen with the video. Returns what happened. */
    String post(String[] platform, Uri video, String type, String caption) {
        if (!caption.isEmpty()) {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("caption", caption));
        }
        String pkg = platform[1].isEmpty() ? null : installedPkg(platform);
        if (!platform[1].isEmpty() && pkg == null) {
            String first = platform[1].split(",")[0];
            new AlertDialog.Builder(a).setTitle(platform[0] + " isn't installed")
                    .setMessage("Install it from Google Play, or post with another app.")
                    .setPositiveButton("Google Play", (d, w) -> open("market://details?id=" + first, "https://play.google.com/store/apps/details?id=" + first))
                    .setNeutralButton("Other app", (d, w) -> post(PLATFORMS[PLATFORMS.length - 1], video, type, caption))
                    .setNegativeButton("Cancel", null).show();
            return platform[0] + " isn't installed.";
        }
        try {
            Intent i;
            if (platform.length > 2) {
                i = new Intent(platform[2]).setDataAndType(video, type).setPackage(pkg);
                i.putExtra("interactive_asset_uri", video);
            } else {
                i = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, video);
                if (!caption.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, caption);
                i.setClipData(ClipData.newRawUri("video", video));
                if (pkg != null) i.setPackage(pkg);
            }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            if (pkg != null) a.grantUriPermission(pkg, video, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(pkg == null ? Intent.createChooser(i, "Post with").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) : i);
            if (!caption.isEmpty()) toast("Caption copied. Long-press the caption box and Paste.");
            HistoryDb.get(a).session("social", "Posted a video with " + platform[0], video.toString(), "Social");
            return "Opened " + platform[0] + " with the video. The user finishes the post there.";
        } catch (Exception e) {
            toast("Couldn't open " + platform[0] + ": " + e.getMessage());
            return "Couldn't open " + platform[0] + ".";
        }
    }

    private String installedPkg(String[] platform) {
        if (platform[1].isEmpty()) return null;
        PackageManager pm = a.getPackageManager();
        for (String p : platform[1].split(",")) {
            Intent probe = new Intent(Intent.ACTION_SEND).setType("video/*").setPackage(p);
            if (!pm.queryIntentActivities(probe, 0).isEmpty()) return p;
        }
        return null;
    }

    // ---------- Saving ----------

    static boolean isSocialPage(String u) {
        String h = host(u);
        return h.endsWith("tiktok.com") || h.endsWith("instagram.com") || h.endsWith("facebook.com") || h.equals("fb.watch")
                || h.endsWith("x.com") || h.endsWith("twitter.com") || h.endsWith("youtube.com") || h.equals("youtu.be")
                || h.endsWith("snapchat.com") || h.endsWith("threads.net") || h.endsWith("threads.com");
    }

    static String host(String u) {
        try { String h = Uri.parse(u).getHost(); return h == null ? "" : h.toLowerCase(Locale.ROOT); } catch (Exception e) { return ""; }
    }

    /** Pulls the first http(s) link out of shared text. */
    static String firstLink(CharSequence text) {
        if (text == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+").matcher(text);
        return m.find() ? m.group().replaceAll("[)\\]>,.]+$", "") : null;
    }

    void saveLink(String u) {
        if (u == null || u.isEmpty()) { toast("Paste a link first."); return; }
        if (!u.startsWith("http")) u = "https://" + u;
        final String link = u;
        if (isSocialPage(link)) { socialPageHelp(link); return; }
        toast("Checking the link\u2026");
        io.execute(() -> {
            String msg;
            try {
                File f = download(link);
                msg = "Saved " + f.getName();
            } catch (NotVideo nv) {
                a.runOnUiThread(() -> new AlertDialog.Builder(a).setTitle("That link is a web page, not a video file")
                        .setMessage("Open it, then use the site's own Download or Share option to send the video here.")
                        .setPositiveButton("Open link", (d, w) -> open(link, null)).setNegativeButton("Close", null).show());
                return;
            } catch (Exception e) {
                msg = "Couldn't save it: " + e.getMessage();
            }
            String m = msg;
            a.runOnUiThread(() -> { toast(m); if (m.startsWith("Saved")) refresh(); });
        });
    }

    private void socialPageHelp(String link) {
        String h = host(link);
        String name = h.contains("tiktok") ? "TikTok" : h.contains("instagram") ? "Instagram" : (h.contains("facebook") || h.equals("fb.watch")) ? "Facebook"
                : (h.endsWith("x.com") || h.contains("twitter")) ? "X" : h.contains("youtu") ? "YouTube" : h.contains("snapchat") ? "Snapchat" : "Threads";
        String how;
        switch (name) {
            case "TikTok": how = "In TikTok, tap Share, then Save video (shown when the creator allows downloads). Then pick it with Import file, or tap Share again and choose " + BuildConfig.DISPLAY_NAME + "."; break;
            case "Instagram": how = "Instagram lets you download your own Reels from the post's \u22EF menu, and some public Reels show Download under Share. Then Import file."; break;
            case "Facebook": how = "In Facebook, open the video's \u22EF menu and tap Download video when it's offered (your own videos and some public ones). Then Import file."; break;
            case "X": how = "X has no download button for other people's videos. Bookmark it, or for your own posts use X's Download your data page."; break;
            case "YouTube": how = "Use YouTube's own Download button (offline in the YouTube app). YouTube doesn't allow saving the file elsewhere."; break;
            default: how = "Use the app's own Save or Download option where the creator allows it, then Import file.";
        }
        new AlertDialog.Builder(a).setTitle("Saving from " + name)
                .setMessage(how + "\n\nCall_Vars doesn't pull videos off these sites directly: that breaks their rules and would get the app pulled from Google Play.")
                .setPositiveButton("Open in " + name, (d, w) -> open(link, null))
                .setNeutralButton("Import file", (d, w) -> pick(REQ_IMPORT))
                .setNegativeButton("Close", null).show();
    }

    static final class NotVideo extends Exception { NotVideo() { super("not a video file"); } }

    private File download(String link) throws Exception {
        URL url = new URL(link);
        HttpURLConnection c = null;
        for (int hops = 0; hops < 5; hops++) {
            c = (HttpURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "Call_Vars AI14 (Android)");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                url = new URL(url, c.getHeaderField("Location"));
                if (isSocialPage(url.toString())) { c.disconnect(); throw new NotVideo(); }
                c.disconnect();
                continue;
            }
            if (code >= 400) throw new Exception("the server said " + code);
            break;
        }
        String type = c.getContentType() == null ? "" : c.getContentType().toLowerCase(Locale.ROOT);
        String path = url.getPath() == null ? "" : url.getPath().toLowerCase(Locale.ROOT);
        boolean video = type.startsWith("video/") || path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".webm") || path.endsWith(".m4v");
        if (!video) { c.disconnect(); throw new NotVideo(); }
        long max = 2L * 1024 * 1024 * 1024;
        if (c.getContentLengthLong() > max) { c.disconnect(); throw new Exception("over 2 GB"); }
        String ext = type.contains("webm") || path.endsWith(".webm") ? ".webm" : type.contains("quicktime") || path.endsWith(".mov") ? ".mov" : ".mp4";
        File out = new File(library(), "video-" + System.currentTimeMillis() + ext);
        try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(out)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                o.write(buf, 0, n);
                total += n;
                if (total > max) throw new Exception("over 2 GB");
            }
        } catch (Exception e) {
            out.delete();
            throw e;
        } finally {
            c.disconnect();
        }
        HistoryDb.get(a).session("social", "Saved a video from a link", out.getPath(), "Social");
        return out;
    }

    /** A video shared into the app (Share > Call_Vars AI14) is kept in My videos. */
    File copyIn(Uri src, String nameHint) throws Exception {
        String type = a.getContentResolver().getType(src);
        String ext = type != null && type.contains("webm") ? ".webm" : type != null && type.contains("quicktime") ? ".mov" : ".mp4";
        File out = new File(library(), "video-" + System.currentTimeMillis() + ext);
        try (InputStream in = a.getContentResolver().openInputStream(src); OutputStream o = new FileOutputStream(out)) {
            if (in == null) throw new Exception("empty");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
        return out;
    }

    /** Called by the call screen for videos shared from other apps. */
    void keepShared(java.util.Collection<Uri> uris) {
        io.execute(() -> {
            int ok = 0;
            for (Uri u : uris) {
                String t = a.getContentResolver().getType(u);
                if (t != null && !t.startsWith("video/")) continue;
                try { copyIn(u, null); ok++; } catch (Exception ignored) { }
            }
            int n = ok;
            if (n > 0) a.runOnUiThread(() -> toast(n == 1 ? "Also saved to Social videos" : n + " videos saved to Social videos"));
        });
    }

    // ---------- Helpers ----------

    Uri shareUri(File f) {
        return FileProvider.getUriForFile(a, a.getPackageName() + ".files", f);
    }

    static String mime(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        return n.endsWith(".webm") ? "video/webm" : n.endsWith(".mov") ? "video/quicktime" : "video/mp4";
    }

    String toGallery(File f) {
        if (Build.VERSION.SDK_INT < 29) return "Saving to the gallery needs Android 10 or newer; use Post, then Files.";
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, f.getName());
            v.put(MediaStore.Video.Media.MIME_TYPE, mime(f));
            v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/CallVars");
            Uri dst = a.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (dst == null) return "Couldn't save to the gallery.";
            try (OutputStream o = a.getContentResolver().openOutputStream(dst); InputStream in = new java.io.FileInputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            }
            return "Saved to your gallery (Movies/CallVars).";
        } catch (Exception e) {
            return "Couldn't save to the gallery: " + e.getMessage();
        }
    }

    private void open(String url, String fallback) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            if (fallback != null) open(fallback, null);
            else toast("Nothing on the phone can open that link.");
        }
    }

    private void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }

    // ---------- AI tool ----------

    /** post_video tool: posts the newest saved video (or a named one) to a platform. */
    String toolPost(String platformName, String fileName, String caption) {
        File[] files = library().listFiles(File::isFile);
        if (files == null || files.length == 0) return "No saved videos. Ask the user to pick one in Social videos (More > Social videos).";
        Arrays.sort(files, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        File f = files[0];
        if (fileName != null && !fileName.isEmpty()) for (File x : files) if (x.getName().equalsIgnoreCase(fileName)) f = x;
        String want = platformName == null ? "" : platformName.toLowerCase(Locale.ROOT);
        String[] plat = PLATFORMS[PLATFORMS.length - 1];
        for (String[] p : PLATFORMS) if (!want.isEmpty() && p[0].toLowerCase(Locale.ROOT).startsWith(want.split(" ")[0])) { plat = p; break; }
        if (want.contains("story")) plat = PLATFORMS[2];
        final File file = f;
        final String[] pl = plat;
        a.runOnUiThread(() -> post(pl, shareUri(file), mime(file), caption == null ? "" : caption));
        return "Opening " + pl[0] + " with " + file.getName() + ". The user finishes the post in that app.";
    }

    void release() { io.shutdownNow(); }
}
