package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 4.0 App links: every installed app that has a launcher icon (found through the manifest's launcher &lt;queries&gt;, never
 * QUERY_ALL_PACKAGES), pinned with a role (Ads, Payments...). The agent can open an app and hand it text, pictures or videos
 * through Android's share (ACTION_SEND / ACTION_SEND_MULTIPLE). It can't see or control anything inside another app.
 */
final class AppLinks {
    static final String[] ROLES = {"Ads & video", "Payments", "Social", "Messaging", "Email", "Shipping", "Photos", "Store", "Other"};
    static final String HONESTY = "The agent can open these apps and hand them text, pictures and videos through Android's Share. It can't read, tap or "
            + "control anything inside another app, and it never signs in to them.";
    static final String PAYMENTS_NOTE = "Payment and bank apps (Chime, Cash App, Venmo, PayPal, your bank) open only. Chime has no public payments API, "
            + "so the agent can't read balances or move money there, or in any app without an API, and any money move needs your approval anyway. "
            + "You do it yourself in the app.";
    private static final String[] MONEY_WORDS = {"chime", "cash app", "venmo", "paypal", "zelle", "bank", "wallet", "credit union", "current", "varo", "dave"};

    private final Activity a;
    private final AppConnector apps;

    AppLinks(Activity a, AppConnector apps) { this.a = a; this.apps = apps; }

    private SharedPreferences prefs() { return a.getSharedPreferences("callvars", Context.MODE_PRIVATE); }

    /** pkg -> role for pinned apps. */
    Map<String, String> pinned() {
        Map<String, String> m = new TreeMap<>();
        try {
            JSONObject o = new JSONObject(prefs().getString("app_links", "{}"));
            Iterator<String> it = o.keys();
            while (it.hasNext()) { String k = it.next(); m.put(k, o.getString(k)); }
        } catch (Exception ignored) { }
        return m;
    }

    void pin(String pkg, String role) {
        try {
            JSONObject o = new JSONObject(prefs().getString("app_links", "{}"));
            if (role == null) o.remove(pkg); else o.put(pkg, role);
            prefs().edit().putString("app_links", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    String label(String pkg) {
        try { return String.valueOf(a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(pkg, 0))); }
        catch (Exception e) { return pkg; }
    }

    static boolean moneyApp(String label, String role) {
        String l = label.toLowerCase(Locale.ROOT);
        if ("Payments".equals(role)) return true;
        for (String w : MONEY_WORDS) if (l.contains(w)) return true;
        return false;
    }

    /** The pinned app for a role ("Ads & video" -> CapCut), or null. */
    String forRole(String role) {
        for (Map.Entry<String, String> e : pinned().entrySet()) if (e.getValue().equalsIgnoreCase(role)) return e.getKey();
        return null;
    }

    /** An installed app by spoken name or role word ("capcut", "ads"). */
    String resolve(String nameOrRole) {
        if (nameOrRole == null || nameOrRole.trim().isEmpty()) return forRole("Ads & video");
        String n = nameOrRole.toLowerCase(Locale.ROOT);
        for (String r : ROLES) if (r.toLowerCase(Locale.ROOT).startsWith(n) || (n.contains("ad") && r.startsWith("Ads"))) { String p = forRole(r); if (p != null) return p; }
        ResolveInfo ri = apps.find(nameOrRole);
        return ri == null ? null : ri.activityInfo.packageName;
    }

    // ---------- Screen ----------

    void page() {
        Dialog[] d = new Dialog[1];
        LinearLayout form = Ui.page(a, "App links", d);
        Ui.note(form, HONESTY);
        Ui.header(form, "Pinned");
        Map<String, String> pins = pinned();
        if (pins.isEmpty()) Ui.note(form, "Nothing pinned yet. Tap an app below, then Pin, and give it a role (for example CapCut = Ads & video, Chime = Payments).");
        for (Map.Entry<String, String> e : pins.entrySet()) row(form, label(e.getKey()), e.getKey(), e.getValue(), d[0]);
        Ui.header(form, "Payments and money apps");
        Ui.note(form, PAYMENTS_NOTE);
        Ui.header(form, "All apps on this phone");
        TreeMap<String, String> all = apps.launcherApps();
        for (Map.Entry<String, String> e : all.entrySet()) if (!pins.containsKey(e.getValue())) row(form, e.getKey(), e.getValue(), null, d[0]);
    }

    private void row(LinearLayout form, String label, String pkg, String role, Dialog page) {
        TextView t = Ui.label(a, (role == null ? "" : "\uD83D\uDCCC ") + label + (role == null ? "" : "  \u00B7  " + role), 16, 0xFF111111);
        int p = Ui.dp(a, 10);
        t.setPadding(0, p, 0, p);
        t.setOnClickListener(v -> appMenu(label, pkg, role, page));
        form.addView(t);
    }

    private void appMenu(String label, String pkg, String role, Dialog page) {
        boolean money = moneyApp(label, role);
        List<String> items = new ArrayList<>();
        items.add("Open " + label);
        items.add(role == null ? "Pin and give it a role" : "Change role");
        if (role != null) items.add("Unpin");
        if (!money) { items.add("Send my latest ad (script + product pictures)"); items.add("Send some text"); }
        new AlertDialog.Builder(a).setTitle(label)
                .setMessage(money ? PAYMENTS_NOTE : "Opens the app and hands it things through Android's Share. " + label + " decides what to do with them.")
                .setItems(items.toArray(new String[0]), (dd, w) -> {
                    String it = items.get(w);
                    if (it.startsWith("Open")) a.startActivity(launch(pkg));
                    else if (it.startsWith("Pin") || it.startsWith("Change")) new AlertDialog.Builder(a).setTitle("Role for " + label)
                            .setItems(ROLES, (d2, r) -> { pin(pkg, ROLES[r]); if (page != null) page.dismiss(); page(); }).show();
                    else if (it.equals("Unpin")) { pin(pkg, null); if (page != null) page.dismiss(); page(); }
                    else if (it.startsWith("Send my latest ad")) new Thread(() -> {
                        String r = shareLatestAd(pkg);
                        a.runOnUiThread(() -> android.widget.Toast.makeText(a, r, android.widget.Toast.LENGTH_LONG).show());
                    }).start();
                    else {
                        android.widget.EditText e = new android.widget.EditText(a);
                        new AlertDialog.Builder(a).setTitle("Text for " + label).setView(e)
                                .setPositiveButton("Send", (d3, w3) -> share(pkg, e.getText().toString(), null)).setNegativeButton("Cancel", null).show();
                    }
                }).show();
    }

    Intent launch(String pkg) {
        Intent i = a.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg));
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Opens an app (any, including payment apps: open only). */
    String open(String nameOrRole) {
        String pkg = resolve(nameOrRole);
        if (pkg == null) return "\u201C" + nameOrRole + "\u201D isn't installed or pinned.";
        a.runOnUiThread(() -> a.startActivity(launch(pkg)));
        String l = label(pkg);
        return "Opened " + l + "." + (moneyApp(l, pinned().get(pkg)) ? " It's open only: the agent can't read balances or move money in it." : "");
    }

    /**
     * Hands text and files to an app (ACTION_SEND or ACTION_SEND_MULTIPLE). The text also goes on the clipboard, because many
     * video editors (CapCut included) take the pictures but ignore shared text.
     */
    String share(String pkg, String text, List<File> files) {
        String l = pkg == null ? "the share sheet" : label(pkg);
        if (pkg != null && moneyApp(l, pinned().get(pkg))) return l + " is a money app: it opens only. Nothing was sent to it.";
        Intent s;
        ArrayList<Uri> uris = new ArrayList<>();
        if (files != null) for (File f : files) {
            try { uris.add(FileProvider.getUriForFile(a, Backup.authority(a), f)); } catch (Exception ignored) { }
        }
        if (uris.size() > 1) {
            s = new Intent(Intent.ACTION_SEND_MULTIPLE).setType(mimeOf(files)).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            ClipData cd = ClipData.newRawUri("media", uris.get(0));
            for (int i = 1; i < uris.size(); i++) cd.addItem(new ClipData.Item(uris.get(i)));
            s.setClipData(cd);
        } else if (uris.size() == 1) {
            s = new Intent(Intent.ACTION_SEND).setType(mimeOf(files)).putExtra(Intent.EXTRA_STREAM, uris.get(0));
            s.setClipData(ClipData.newRawUri("media", uris.get(0)));
        } else s = new Intent(Intent.ACTION_SEND).setType("text/plain");
        if (text != null && !text.isEmpty()) {
            s.putExtra(Intent.EXTRA_TEXT, text);
            a.runOnUiThread(() -> ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Ad script", text)));
        }
        s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent go;
        if (pkg != null && !a.getPackageManager().queryIntentActivities(new Intent(s).setPackage(pkg), 0).isEmpty()) go = new Intent(s).setPackage(pkg);
        else go = Intent.createChooser(s, "Send to");
        go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.runOnUiThread(() -> { try { a.startActivity(go); } catch (Exception e) { a.startActivity(Intent.createChooser(s, "Send to")); } });
        return "Sent " + (uris.isEmpty() ? "the text" : uris.size() + " file(s)" + (text == null || text.isEmpty() ? "" : " and the text"))
                + " to " + l + (text == null || text.isEmpty() ? "" : "; the text is also copied, so you can paste it there") + ". You finish it in " + l + ".";
    }

    private static String mimeOf(List<File> files) {
        String m = null;
        for (File f : files) {
            String x = AppConnector.mime(f.getName());
            if (m == null) m = x; else if (!m.equals(x)) return "*/*";
        }
        return m == null ? "*/*" : m;
    }

    /** The newest ad/script draft with its product pictures, to an app (off the UI thread: it may download pictures). */
    String shareLatestAd(String pkgOrName) {
        String pkg = pkgOrName != null && pkgOrName.contains(".") ? pkgOrName : resolve(pkgOrName);
        String[] d = StoreAgent.latestDraft(a, "ad");
        if (d == null) d = StoreAgent.latestDraft(a, "script");
        if (d == null) return "No ad saved yet. Make one on the Marketing page first.";
        List<File> files = new ArrayList<>();
        for (String img : d[4].split("\n")) {
            File f = localCopy(a, img.trim());
            if (f != null) files.add(f);
        }
        return share(pkg, d[2] + "\n\n" + d[3], files);
    }

    /** A workspace file for a picture: workspace paths as they are, web pictures downloaded into the share cache. */
    static File localCopy(Context c, String img) {
        if (img == null || img.isEmpty()) return null;
        try {
            if (img.startsWith("http")) {
                File dir = new File(c.getCacheDir(), "exports");
                dir.mkdirs();
                File f = new File(dir, "ad-" + Math.abs(img.hashCode()) + (img.toLowerCase(Locale.ROOT).contains(".png") ? ".png" : ".jpg"));
                if (!f.exists()) try (InputStream in = new URL(img).openStream(); OutputStream o = new java.io.FileOutputStream(f)) {
                    byte[] b = new byte[16384]; int n;
                    while ((n = in.read(b)) > 0) o.write(b, 0, n);
                }
                return f;
            }
            File f = new File(img);
            return f.isFile() ? f : null;
        } catch (Exception e) { return null; }
    }
}
