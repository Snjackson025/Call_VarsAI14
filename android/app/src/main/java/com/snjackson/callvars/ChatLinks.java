package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 4.3.1: links in chat. Turns bare URLs and markdown [text](url) hyperlinks into tappable links (tap opens the in-app
 * browser; long-press the bubble for Open in Chrome / Copy link), adds rich previews under a message (pictures inline,
 * YouTube thumbnails, direct video files playing inline with Media3, a title + picture card for other pages), and makes
 * the spoken version of a reply skip URLs.
 */
final class ChatLinks {
    /** Where a tapped link goes. */
    interface Opener { void open(String url); }

    /** Renders both Markdown [Label](https://...) and bare https:// URLs as tappable links in any TextView. */
    static void applyClickableLinks(TextView tv, String text, Opener onOpenUrl) {
        if (tv == null) return;
        if (text == null || !hasLinks(text)) { tv.setText(text == null ? "" : text); return; }
        bind(tv, text, false, onOpenUrl);
    }

    static final Pattern MD_LINK = Pattern.compile("\\[([^\\]\\n]{1,200})\\]\\((https?://[^)\\s]+)\\)");
    static final Pattern URL = Pattern.compile("(?i)\\b(https?://[^\\s<>\"'()\\[\\]]+[^\\s<>\"'()\\[\\].,;:!?])");
    private static final Pattern YT = Pattern.compile("(?i)(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|embed/|live/)|youtu\\.be/)([A-Za-z0-9_-]{11})");
    private static final Pattern IMG = Pattern.compile("(?i)\\.(jpe?g|png|gif|webp|bmp)(\\?.*)?$");
    private static final Pattern VID = Pattern.compile("(?i)\\.(mp4|webm|m3u8|mov|mkv|3gp)(\\?.*)?$");
    private static final Pattern VIDEO_SITE = Pattern.compile("(?i)://(www\\.|m\\.|vm\\.)?(tiktok\\.com|vimeo\\.com|instagram\\.com/(reel|p)/|"
            + "facebook\\.com/.*/videos|fb\\.watch|twitch\\.tv|dailymotion\\.com|x\\.com/.*/status|twitter\\.com/.*/status|rumble\\.com|streamable\\.com)");

    private static final ExecutorService io = Executors.newFixedThreadPool(3);
    private static final android.util.LruCache<String, Bitmap> pics = new android.util.LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final List<ExoPlayer> players = new ArrayList<>();

    private ChatLinks() {}

    // ---------- Finding links ----------

    /** Every link in the text, in order, without duplicates: [label, url]. */
    static List<String[]> links(String text) {
        List<String[]> out = new ArrayList<>();
        if (text == null) return out;
        java.util.Set<String> seen = new java.util.HashSet<>();
        Matcher m = MD_LINK.matcher(text);
        StringBuilder rest = new StringBuilder(text);
        while (m.find()) {
            if (seen.add(m.group(2))) out.add(new String[]{m.group(1), m.group(2)});
        }
        String noMd = MD_LINK.matcher(rest).replaceAll(" ");
        Matcher u = URL.matcher(noMd);
        while (u.find()) if (seen.add(u.group(1))) out.add(new String[]{u.group(1), u.group(1)});
        return out;
    }

    static boolean hasLinks(String text) { return text != null && (text.contains("http://") || text.contains("https://")); }

    /** The text to say out loud: hyperlinks become their words, bare URLs are left out, markdown marks dropped. */
    static String speakable(String text) {
        if (text == null || !hasLinks(text) && text.indexOf('*') < 0 && text.indexOf('`') < 0) return text;
        boolean hadUrl = hasLinks(text);
        String s = MD_LINK.matcher(text).replaceAll("$1");
        if (URL.matcher(s).replaceAll("").replaceAll("[\\s:.,;\\-–—]", "").isEmpty()) return "I put the link in chat.";
        java.util.regex.Matcher um = URL.matcher(s);
        StringBuffer sbu = new StringBuffer();
        boolean firstUrl = true;
        while (um.find()) { um.appendReplacement(sbu, firstUrl ? "the link in chat" : ""); firstUrl = false; }
        um.appendTail(sbu);
        s = sbu.toString().replaceAll("\\s+(and|or|,)\\s*(?=[.,;:!?]|$)", "").replaceAll("\\s+([.,;:!?])", "$1").replaceAll("([.,;:])\\1+", "$1");
        s = s.replace("**", "").replace("__", "").replace("`", "").replaceAll("[ \\t]{2,}", " ").replaceAll("\\(\\s*\\)", "").trim();
        if (s.replaceAll("[\\s:.,;\\-–—]", "").isEmpty()) return hadUrl ? "I put the link in chat." : "";
        return s;
    }

    // ---------- Message text with tappable links ----------

    /** Sets the message text with hyperlinks shown as their words and URLs as tappable links. */
    static void bind(TextView t, String text, boolean onBlue, Opener opener) {
        if (!hasLinks(text)) { t.setText(text); return; }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        Matcher m = MD_LINK.matcher(text);
        int last = 0;
        while (m.find()) {
            appendBare(sb, text.substring(last, m.start()), onBlue, opener);
            int start = sb.length();
            sb.append(m.group(1));
            sb.setSpan(span(m.group(2), onBlue, opener), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            last = m.end();
        }
        appendBare(sb, text.substring(last), onBlue, opener);
        t.setText(sb);
        t.setTextIsSelectable(false);   // selectable text swallows link taps; long-press offers copy instead
        t.setMovementMethod(LinkMovementMethod.getInstance());
        t.setLinksClickable(true);
    }

    private static void appendBare(SpannableStringBuilder sb, String part, boolean onBlue, Opener opener) {
        Matcher u = URL.matcher(part);
        int last = 0;
        while (u.find()) {
            sb.append(part, last, u.start(1));
            int start = sb.length();
            sb.append(u.group(1));
            sb.setSpan(span(u.group(1), onBlue, opener), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            last = u.end(1);
        }
        sb.append(part.substring(last));
    }

    private static ClickableSpan span(String url, boolean onBlue, Opener opener) {
        return new ClickableSpan() {
            @Override public void onClick(View w) { opener.open(url); }
            @Override public void updateDrawState(TextPaint p) {
                p.setUnderlineText(true);
                p.setColor(onBlue ? Color.WHITE : 0xFF0B57D0);
            }
        };
    }

    /** Long-press menu for a message with links: copy the message, or open/copy one of its links. */
    static void longPressMenu(Activity a, String text, List<String[]> links, Runnable copyMessage) {
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        items.add("Copy message"); acts.add(copyMessage);
        for (String[] l : links) {
            String name = shortName(l);
            items.add("Open in Chrome: " + name); acts.add(() -> InAppBrowser.openExternal(a, l[1]));
            items.add("Copy link: " + name); acts.add(() -> copy(a, l[1]));
            items.add("Share link: " + name); acts.add(() -> InAppBrowser.share(a, l[1], l[0]));
        }
        new AlertDialog.Builder(a).setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
    }

    static void copy(Activity a, String url) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Activity.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("link", url));
        Toast.makeText(a, "Link copied", Toast.LENGTH_SHORT).show();
    }

    private static String shortName(String[] l) {
        if (!l[0].equals(l[1])) return Ui.clip(l[0], 40).replace("\n[truncated]", "…");
        try { return Uri.parse(l[1]).getHost(); } catch (Exception e) { return l[1]; }
    }

    // ---------- Rich previews ----------

    static String youtubeId(String url) {
        Matcher m = YT.matcher(url == null ? "" : url);
        return m.find() ? m.group(1) : null;
    }

    static boolean isImage(String url) { return IMG.matcher(path(url)).find(); }
    static boolean isVideoFile(String url) { return VID.matcher(path(url)).find(); }
    static boolean isVideoSite(String url) { return VIDEO_SITE.matcher(url == null ? "" : url).find(); }

    private static String path(String url) {
        try { String p = Uri.parse(url).getPath(); return p == null ? "" : p; } catch (Exception e) { return ""; }
    }

    /** Preview views for the first few links of a message (at most 3). */
    static void addPreviews(Activity a, LinearLayout wrap, String text, WebTools web, Opener opener) {
        int n = 0;
        for (String[] l : links(text)) {
            if (n++ >= 3) break;
            wrap.addView(preview(a, l[1], l[0].equals(l[1]) ? "" : l[0], web, opener));
        }
    }

    /** One preview: picture, YouTube, video file, or a page card. */
    static View preview(Activity a, String url, String title, WebTools web, Opener opener) {
        String yt = youtubeId(url);
        if (isImage(url)) return imagePreview(a, url, opener);
        if (yt != null) return youtubePreview(a, url, yt, title, web, opener);
        if (isVideoFile(url)) return videoPreview(a, url, title, opener);
        return card(a, url, title, web, opener, isVideoSite(url));
    }

    private static GradientDrawable round(int color, Activity a) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dp(a, 14));
        return g;
    }

    private static LinearLayout.LayoutParams lp(Activity a) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, 270), -2);
        p.setMargins(0, Ui.dp(a, 6), 0, 0);
        return p;
    }

    private static View imagePreview(Activity a, String url, Opener opener) {
        ImageView iv = new ImageView(a);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackground(round(0xFFEDEDED, a));
        iv.setMinimumHeight(Ui.dp(a, 80));
        iv.setLayoutParams(lp(a));
        iv.setOnClickListener(v -> opener.open(url));
        iv.setOnLongClickListener(v -> { linkMenu(a, url, url); return true; });
        loadInto(a, url, iv, 1200);
        return iv;
    }

    private static View youtubePreview(Activity a, String url, String id, String title, WebTools web, Opener opener) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(0xFF111111, a));
        box.setLayoutParams(lp(a));
        FrameLayout thumbBox = new FrameLayout(a);
        ImageView thumb = new ImageView(a);
        thumb.setAdjustViewBounds(true);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbBox.addView(thumb, new FrameLayout.LayoutParams(-1, Ui.dp(a, 152)));
        thumbBox.addView(playBadge(a), new FrameLayout.LayoutParams(Ui.dp(a, 54), Ui.dp(a, 54), Gravity.CENTER));
        box.addView(thumbBox);
        TextView t = caption(a, title.isEmpty() ? "YouTube video" : title, Color.WHITE);
        box.addView(t);
        loadInto(a, "https://img.youtube.com/vi/" + id + "/hqdefault.jpg", thumb, 900);
        if (title.isEmpty()) io.execute(() -> {
            WebTools.Preview p = web.preview(url);
            if (!p.title.isEmpty()) a.runOnUiThread(() -> t.setText(p.title));
        });
        box.setOnClickListener(v -> {
            // The YouTube app when it's installed, otherwise the in-app browser.
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + id)).setPackage("com.google.android.youtube");
            try { a.startActivity(i); } catch (Exception e) { opener.open(url); }
        });
        box.setOnLongClickListener(v -> {
            new AlertDialog.Builder(a).setItems(new String[]{"Play in the in-app browser", "Open in YouTube app", "Open in Chrome", "Copy link", "Share"}, (d, w) -> {
                switch (w) {
                    case 0: opener.open(url); break;
                    case 1: try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + id))); }
                            catch (Exception e) { Toast.makeText(a, "The YouTube app isn't installed.", Toast.LENGTH_SHORT).show(); } break;
                    case 2: InAppBrowser.openExternal(a, url); break;
                    case 3: copy(a, url); break;
                    default: InAppBrowser.share(a, url, title);
                }
            }).show();
            return true;
        });
        return box;
    }

    /** Direct video file: plays inline with Media3 (tap to play/pause); long-press for full screen and more. */
    private static View videoPreview(Activity a, String url, String title, Opener opener) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(0xFF111111, a));
        box.setLayoutParams(lp(a));
        FrameLayout stage = new FrameLayout(a);
        stage.setBackgroundColor(Color.BLACK);
        View badge = playBadge(a);
        stage.addView(badge, new FrameLayout.LayoutParams(Ui.dp(a, 54), Ui.dp(a, 54), Gravity.CENTER));
        box.addView(stage, new LinearLayout.LayoutParams(-1, Ui.dp(a, 152)));
        String name = title.isEmpty() ? Uri.parse(url).getLastPathSegment() : title;
        TextView cap = caption(a, (name == null ? "Video" : name) + "  ·  tap to play", Color.WHITE);
        box.addView(cap);
        ExoPlayer[] holder = {null};
        View.OnClickListener toggle = v -> {
            try {
                if (holder[0] == null) {
                    TextureView tv = new TextureView(a);
                    stage.addView(tv, 0, new FrameLayout.LayoutParams(-1, -1));
                    ExoPlayer p = new ExoPlayer.Builder(a).build();
                    synchronized (players) { players.add(p); }
                    p.setVideoTextureView(tv);
                    p.addListener(new Player.Listener() {
                        @Override public void onIsPlayingChanged(boolean playing) { badge.setVisibility(playing ? View.GONE : View.VISIBLE); }
                        @Override public void onPlayerError(androidx.media3.common.PlaybackException e) {
                            cap.setText("Can't play this here. Long-press for other ways to open it.");
                        }
                    });
                    p.setMediaItem(MediaItem.fromUri(Net.upgradeForWeb(url)));   // 4.4.3: https for public links
                    p.prepare();
                    p.play();
                    holder[0] = p;
                    cap.setText(name == null ? "Video" : name);
                } else if (holder[0].isPlaying()) holder[0].pause();
                else holder[0].play();
            } catch (Exception e) {
                opener.open(url);
            }
        };
        box.setOnClickListener(toggle);
        box.setOnLongClickListener(v -> {
            new AlertDialog.Builder(a).setItems(new String[]{"Full screen", "Open in the in-app browser", "Open in Chrome", "Copy link", "Share"}, (d, w) -> {
                switch (w) {
                    case 0: if (holder[0] != null) holder[0].pause(); Ui.playVideo(a, Uri.parse(url)); break;
                    case 1: opener.open(url); break;
                    case 2: InAppBrowser.openExternal(a, url); break;
                    case 3: copy(a, url); break;
                    default: InAppBrowser.share(a, url, name);
                }
            }).show();
            return true;
        });
        return box;
    }

    /** A page card: picture (og:image), title and site, filled in from the page in the background. */
    static View card(Activity a, String url, String title, WebTools web, Opener opener, boolean video) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(0xFFFFFFFF, a));
        GradientDrawable g = round(0xFFFFFFFF, a);
        g.setStroke(Ui.dp(a, 1), 0xFFD6D6DA);
        box.setBackground(g);
        box.setLayoutParams(lp(a));
        FrameLayout picBox = new FrameLayout(a);
        ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picBox.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        if (video) picBox.addView(playBadge(a), new FrameLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48), Gravity.CENTER));
        picBox.setVisibility(View.GONE);
        box.addView(picBox, new LinearLayout.LayoutParams(-1, Ui.dp(a, 140)));
        TextView t = caption(a, title.isEmpty() ? shortName(new String[]{url, url}) : title, 0xFF111111);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(t);
        TextView site = caption(a, shortName(new String[]{url, url}) + (video ? "  ·  video" : ""), 0xFF777777);
        site.setTextSize(11);
        site.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 10), Ui.dp(a, 8));
        box.addView(site);
        box.setOnClickListener(v -> opener.open(url));
        box.setOnLongClickListener(v -> { linkMenu(a, url, title); return true; });
        Runnable fill = () -> {
            WebTools.Preview p = web.preview(url);
            a.runOnUiThread(() -> {
                if (!p.title.isEmpty() && title.isEmpty()) t.setText(p.title);
                if (!p.image.isEmpty()) { picBox.setVisibility(View.VISIBLE); loadInto(a, p.image, pic, 800); }
            });
        };
        WebTools.Preview cached = WebTools.cachedPreview(url);
        if (cached != null) {
            if (!cached.title.isEmpty() && title.isEmpty()) t.setText(cached.title);
            if (!cached.image.isEmpty()) { picBox.setVisibility(View.VISIBLE); loadInto(a, cached.image, pic, 800); }
        } else io.execute(fill);
        return box;
    }

    static void linkMenu(Activity a, String url, String title) {
        new AlertDialog.Builder(a).setItems(new String[]{"Open in Chrome", "Copy link", "Share"}, (d, w) -> {
            if (w == 0) InAppBrowser.openExternal(a, url);
            else if (w == 1) copy(a, url);
            else InAppBrowser.share(a, url, title);
        }).show();
    }

    private static TextView caption(Activity a, String text, int color) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(color);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
        return t;
    }

    private static View playBadge(Activity a) {
        TextView p = new TextView(a);
        p.setText("\u25B6");
        p.setTextSize(22);
        p.setTextColor(Color.WHITE);
        p.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xAA000000);
        p.setBackground(g);
        return p;
    }

    /** Downloads a picture (up to 8 MB) in the background, scales it, caches it, and shows it. */
    static void loadInto(Activity a, String url, ImageView iv, int maxSide) {
        Bitmap c = pics.get(url);
        if (c != null) { iv.setImageBitmap(c); return; }
        io.execute(() -> {
            try {
                HttpURLConnection con = Net.open(url);
                con.setConnectTimeout(10000);
                con.setReadTimeout(15000);
                con.setRequestProperty("User-Agent", WebTools.UA);
                con.setInstanceFollowRedirects(true);
                byte[] b;
                try (InputStream in = con.getInputStream()) {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > 8_000_000) throw new Exception("too big"); }
                    b = out.toByteArray();
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(b, 0, b.length, o);
                int s = 1;
                while (Math.max(o.outWidth, o.outHeight) / s > maxSide * 2) s *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = s;
                Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length, o2);
                if (bm == null) return;
                pics.put(url, bm);
                a.runOnUiThread(() -> iv.setImageBitmap(bm));
            } catch (Exception ignored) { }
        });
    }

    /** Stops inline videos (chat closed or app closing). */
    static void releasePlayers() {
        synchronized (players) {
            for (ExoPlayer p : players) try { p.release(); } catch (Exception ignored) { }
            players.clear();
        }
    }

    static String lower(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
}
