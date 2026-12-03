package com.snjackson.callvars;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import androidx.core.content.FileProvider;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Connect to other apps the Play-safe way: open an installed app by name with its launcher intent, hand it media
 * or text with ACTION_SEND / ACTION_VIEW (or the share sheet), and open a Play Store page for apps that aren't
 * installed. Visibility comes from the manifest's &lt;queries&gt; (launcher apps only), never QUERY_ALL_PACKAGES.
 */
final class AppConnector {
    /** Common apps by spoken name, so she can find them on Play when they aren't installed. */
    private static final Map<String, String> KNOWN = new HashMap<>();
    static {
        KNOWN.put("capcut", "com.lemon.lvoverseas");
        KNOWN.put("youtube", "com.google.android.youtube");
        KNOWN.put("spotify", "com.spotify.music");
        KNOWN.put("tiktok", "com.zhiliaoapp.musically");
        KNOWN.put("instagram", "com.instagram.android");
        KNOWN.put("whatsapp", "com.whatsapp");
        KNOWN.put("gmail", "com.google.android.gm");
        KNOWN.put("google maps", "com.google.android.apps.maps");
        KNOWN.put("maps", "com.google.android.apps.maps");
        KNOWN.put("chrome", "com.android.chrome");
        KNOWN.put("github", "com.github.android");
        KNOWN.put("snapchat", "com.snapchat.android");
        KNOWN.put("facebook", "com.facebook.katana");
        KNOWN.put("messenger", "com.facebook.orca");
        KNOWN.put("discord", "com.discord");
        KNOWN.put("netflix", "com.netflix.mediaclient");
        KNOWN.put("playstation", "com.scee.psxandroid");
        KNOWN.put("google home", "com.google.android.apps.chromecast.app");
        KNOWN.put("meta horizon", "com.oculus.twilight");
        KNOWN.put("meta quest", "com.oculus.twilight");
        KNOWN.put("termux", "com.termux");
    }

    private final Activity a;
    private final Tools tools;

    AppConnector(Activity a, Tools tools) {
        this.a = a;
        this.tools = tools;
    }

    /** Installed launcher apps whose label matches, best first. Returns null when none. */
    private ResolveInfo find(String name) {
        String want = name == null ? "" : name.toLowerCase(Locale.ROOT).trim();
        if (want.isEmpty()) return null;
        PackageManager pm = a.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        ResolveInfo best = null;
        int bestScore = 0;
        String knownPkg = KNOWN.get(want);
        for (ResolveInfo r : apps) {
            String label = String.valueOf(r.loadLabel(pm)).toLowerCase(Locale.ROOT);
            String pkg = r.activityInfo.packageName;
            int score = 0;
            if (pkg.equals(want) || pkg.equals(knownPkg)) score = 100;
            else if (label.equals(want)) score = 90;
            else if (label.startsWith(want)) score = 70;
            else if (label.contains(want)) score = 50;
            else if (want.contains(label) && label.length() > 3) score = 30;
            if (score > bestScore) { bestScore = score; best = r; }
        }
        return best;
    }

    String installedList() {
        PackageManager pm = a.getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        java.util.TreeSet<String> names = new java.util.TreeSet<>();
        for (ResolveInfo r : apps) names.add(String.valueOf(r.loadLabel(pm)));
        return "Apps on the phone: " + String.join(", ", names);
    }

    /** open_app: launches an installed app by name, or offers its Play Store page. */
    String open(String name, boolean confirmed) {
        if (!confirmed) return "Not opened. Ask the user if they want you to open " + name + ", then call again with confirmed=true.";
        ResolveInfo r = find(name);
        if (r == null) return name + " isn't installed. Offer to open its Play Store page (play_store_page).";
        Intent i = a.getPackageManager().getLaunchIntentForPackage(r.activityInfo.packageName);
        if (i == null) return "Couldn't open " + name + ".";
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.runOnUiThread(() -> a.startActivity(i));
        return "Opened " + r.loadLabel(a.getPackageManager()) + ".";
    }

    /** send_to_app: hands a workspace file or text to an app (or the share sheet when it isn't installed). */
    String send(String app, String path, String text, boolean confirmed) throws Exception {
        if (!confirmed) return "Not sent. Tell the user what you'll send to " + app + ", get a yes, then call again with confirmed=true.";
        Intent s = new Intent(Intent.ACTION_SEND);
        String what;
        if (path != null && !path.isEmpty()) {
            File root = tools.workspace();
            File f = new File(root, path.replaceFirst("^/+", "")).getCanonicalFile();
            if (!f.getPath().startsWith(root.getCanonicalPath()) || !f.isFile()) return "No such file in the workspace: " + path;
            Uri uri = FileProvider.getUriForFile(a, Backup.authority(a), f);
            String mime = mime(f.getName());
            s.setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            s.setClipData(ClipData.newRawUri(f.getName(), uri));
            if (text != null && !text.isEmpty()) s.putExtra(Intent.EXTRA_TEXT, text);
            what = f.getName();
        } else if (text != null && !text.isEmpty()) {
            s.setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            what = "the text";
        } else return "Give a workspace file path or some text to send.";
        ResolveInfo r = app == null || app.isEmpty() ? null : find(app);
        Intent go;
        String result;
        if (r != null) {
            s.setPackage(r.activityInfo.packageName);
            go = s;
            result = "Sent " + what + " to " + r.loadLabel(a.getPackageManager()) + ". They finish it there.";
        } else {
            go = Intent.createChooser(s, "Send " + what);
            result = (app == null || app.isEmpty() ? "" : app + " isn't installed, so ") + "the share sheet is open for " + what + ".";
        }
        go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.runOnUiThread(() -> {
            try {
                a.startActivity(go);
            } catch (ActivityNotFoundException e) {
                s.setPackage(null);
                a.startActivity(Intent.createChooser(s, "Send " + what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        return result;
    }

    /** play_store_page: opens Google Play for an app by name or package. */
    String playStore(String name, boolean confirmed) {
        if (!confirmed) return "Not opened. Ask the user first, then call again with confirmed=true.";
        String key = name == null ? "" : name.toLowerCase(Locale.ROOT).trim();
        String pkg = key.matches("[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+") ? key : KNOWN.get(key);
        Uri market = pkg != null ? Uri.parse("market://details?id=" + pkg) : Uri.parse("market://search?q=" + Uri.encode(name));
        Uri web = pkg != null ? Uri.parse("https://play.google.com/store/apps/details?id=" + pkg)
                : Uri.parse("https://play.google.com/store/search?q=" + Uri.encode(name) + "&c=apps");
        a.runOnUiThread(() -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, market).setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                a.startActivity(new Intent(Intent.ACTION_VIEW, web).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        return "Opened Google Play for " + name + ".";
    }

    static String mime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".mp4") || n.endsWith(".mov") || n.endsWith(".webm")) return "video/*";
        if (n.endsWith(".mp3") || n.endsWith(".wav") || n.endsWith(".m4a") || n.endsWith(".ogg")) return "audio/*";
        if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp") || n.endsWith(".gif")) return "image/*";
        if (n.endsWith(".zip")) return "application/zip";
        if (n.endsWith(".pdf")) return "application/pdf";
        return "text/plain";
    }
}
