package com.snjackson.callvars;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Live Stream Auto-Setup & Preflight Wizard for all 9 Live Studio destinations:
 * TikTok, Instagram, Facebook, X, YouTube, Twitch, Kick, Tagged, and Custom/Restream.
 */
final class LiveStreamWizard {

    static final class CheckReport {
        final String platformId;
        final String platformName;
        final boolean ready;
        final boolean vertical;
        final String serverUrl;
        final List<String> passed;
        final List<String> missing;
        final String setupUrl;

        CheckReport(String platformId, String platformName, boolean ready, boolean vertical,
                    String serverUrl, List<String> passed, List<String> missing, String setupUrl) {
            this.platformId = platformId;
            this.platformName = platformName;
            this.ready = ready;
            this.vertical = vertical;
            this.serverUrl = serverUrl;
            this.passed = passed;
            this.missing = missing;
            this.setupUrl = setupUrl;
        }

        String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(ready ? "\u2705 READY: " : "\u26A0\uFE0F NEEDS SETUP: ")
                    .append(platformName).append(" (").append(vertical ? "9:16 Vertical" : "16:9 Horizontal").append(")\n");
            if (!passed.isEmpty()) sb.append("  Passed: ").append(String.join(", ", passed)).append('\n');
            if (!missing.isEmpty()) sb.append("  Missing: ").append(String.join(", ", missing)).append('\n');
            if (!ready && setupUrl != null && !setupUrl.isEmpty()) {
                sb.append("  Get Stream Key: [Open ").append(platformName).append(" Producer](").append(setupUrl).append(")\n");
            }
            return sb.toString().trim();
        }
    }

    private final Activity a;
    private final SharedPreferences prefs;
    private final StudioDestinations dests;
    private final AgentBrowser browser;

    LiveStreamWizard(Activity a, SharedPreferences prefs, AgentBrowser browser) {
        this.a = a;
        this.prefs = prefs;
        this.dests = new StudioDestinations(a, prefs);
        this.browser = browser;
    }

    static String normalizePlatformId(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.contains("tiktok") || s.equals("tt")) return "tiktok";
        if (s.contains("insta") || s.equals("ig")) return "instagram";
        if (s.contains("face") || s.equals("fb")) return "facebook";
        if (s.equals("x") || s.contains("twitter")) return "x";
        if (s.contains("youtube") || s.equals("yt")) return "youtube";
        if (s.contains("twitch")) return "twitch";
        if (s.contains("kick")) return "kick";
        if (s.contains("tagged")) return "tagged";
        if (s.contains("restream") || s.contains("custom") || s.contains("rtmp")) return "custom";
        return s;
    }

    static boolean isVerticalPlatform(String platformId) {
        return "tiktok".equals(platformId) || "instagram".equals(platformId);
    }

    static String defaultRtmpUrl(String platformId) {
        StudioDestinations.Preset p = StudioDestinations.preset(platformId == null ? "" : platformId);
        return p == null || p.defaultUrl == null ? "" : p.defaultUrl;
    }

    static boolean isValidRtmpUrl(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(Locale.ROOT);
        return (u.startsWith("rtmp://") || u.startsWith("rtmps://")) && u.length() > 10;
    }

    static CheckReport evaluateReadiness(String platformId, String platformName, String serverUrl,
                                         String streamKey, boolean enabled,
                                         boolean camGranted, boolean micGranted, String setupUrl) {
        List<String> passed = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        if (camGranted) passed.add("Camera permission"); else missing.add("Camera permission");
        if (micGranted) passed.add("Microphone permission"); else missing.add("Microphone permission");

        String effectiveUrl = (serverUrl == null || serverUrl.trim().isEmpty())
                ? defaultRtmpUrl(platformId) : serverUrl.trim();
        if (isValidRtmpUrl(effectiveUrl)) passed.add("RTMP(S) Server URL");
        else missing.add("RTMP(S) Server URL (must start with rtmp:// or rtmps://)");

        if (streamKey != null && !streamKey.trim().isEmpty()) passed.add("Stream Key");
        else missing.add("Stream Key");

        if (enabled) passed.add("Destination Enabled");
        else missing.add("Destination Enabled");

        return new CheckReport(platformId, platformName, missing.isEmpty(), isVerticalPlatform(platformId),
                effectiveUrl, passed, missing, setupUrl);
    }

    boolean hasCameraPerm() {
        return ContextCompat.checkSelfPermission(a, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    boolean hasMicPerm() {
        return ContextCompat.checkSelfPermission(a, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    void requestMediaPermissionsIfMissing() {
        List<String> req = new ArrayList<>();
        if (!hasCameraPerm()) req.add(Manifest.permission.CAMERA);
        if (!hasMicPerm()) req.add(Manifest.permission.RECORD_AUDIO);
        if (!req.isEmpty()) {
            a.runOnUiThread(() -> ActivityCompat.requestPermissions(a, req.toArray(new String[0]), 4901));
        }
    }

    String checkReadiness(String rawPlatform) {
        String filter = normalizePlatformId(rawPlatform);
        boolean cam = hasCameraPerm();
        boolean mic = hasMicPerm();
        if (!cam || !mic) requestMediaPermissionsIfMissing();

        StringBuilder sb = new StringBuilder("LIVE STREAM PREFLIGHT CHECK:\n");
        int readyCount = 0;
        for (StudioDestinations.Preset p : StudioDestinations.PRESETS) {
            if (!filter.isEmpty() && !p.id.equals(filter)) continue;
            StudioDestinations.Dest d = dests.load(p);
            if ((d.url == null || d.url.trim().isEmpty()) && !defaultRtmpUrl(p.id).isEmpty()) {
                d.url = defaultRtmpUrl(p.id);
                dests.save(d);
            }
            CheckReport r = evaluateReadiness(p.id, p.name, d.url, d.key, d.enabled, cam, mic, p.link);
            if (r.ready) readyCount++;
            sb.append(r.summary()).append("\n\n");
        }
        sb.append("Ready to Go Live: ").append(readyCount).append(" destination(s).");
        return sb.toString().trim();
    }

    String setupStream(String rawPlatform, String serverUrl, String streamKey, boolean openSetupPage) {
        String id = normalizePlatformId(rawPlatform);
        StudioDestinations.Preset p = StudioDestinations.preset(id);
        if (p == null) {
            return "Unknown livestream platform '" + rawPlatform + "'. Supported: tiktok, instagram, facebook, x, youtube, twitch, kick, tagged, custom (Restream).";
        }
        requestMediaPermissionsIfMissing();
        StudioDestinations.Dest d = dests.load(p);

        String urlToSave = (serverUrl != null && !serverUrl.trim().isEmpty()) ? serverUrl.trim() : d.url;
        if (urlToSave == null || urlToSave.trim().isEmpty()) urlToSave = defaultRtmpUrl(p.id);
        if (urlToSave != null && !urlToSave.trim().isEmpty()) d.url = urlToSave;
        if (streamKey != null && !streamKey.trim().isEmpty()) d.key = streamKey.trim();
        d.enabled = true;
        dests.save(d);

        prefs.edit().putString("live_orient", isVerticalPlatform(p.id) ? "portrait" : "landscape").apply();

        CheckReport report = evaluateReadiness(p.id, p.name, d.url, d.key, d.enabled, hasCameraPerm(), hasMicPerm(), p.link);
        if (!report.ready && openSetupPage && browser != null && p.link != null && !p.link.isEmpty()) {
            browser.setStreamCaptureContext(p.id, p.name, d.url);
            String snap = browser.open(p.link);
            return report.summary() + "\n\nOpened " + p.name + " stream producer in Agent Browser — copy your Stream Key and tap the top 'Save Stream URL & Key' bar!\n\n" + snap;
        }
        return report.summary();
    }

    void showWizardDialog() {
        a.runOnUiThread(() -> {
            requestMediaPermissionsIfMissing();
            LinearLayout root = new LinearLayout(a);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 14));

            boolean cam = hasCameraPerm();
            boolean mic = hasMicPerm();
            stack(root, Ui.pill(a, "Reset All Live Defaults", 0xFF6B7280, v -> {
                StudioDestinations.resetDefaults(a, prefs);
                Toast.makeText(a, "Live server URLs, quality and orientation reset. Stream keys, API keys, email, CRM and payment links kept.", Toast.LENGTH_LONG).show();
            }));
            Ui.note(root, "Preflight: Camera=" + (cam ? "OK" : "Grant needed") + " | Mic=" + (mic ? "OK" : "Grant needed")
                    + ". Tap 'Get Key in Browser' to open the official producer page with a 1-tap Save Stream Key bar.");

            for (StudioDestinations.Preset p : StudioDestinations.PRESETS) {
                StudioDestinations.Dest d = dests.load(p);
                CheckReport r = evaluateReadiness(p.id, p.name, d.url, d.key, d.enabled, cam, mic, p.link);

                LinearLayout card = new LinearLayout(a);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.WHITE);
                bg.setCornerRadius(Ui.dp(a, 10));
                bg.setStroke(Ui.dp(a, 1), 0xFFE5E7EB);
                card.setBackground(bg);

                LinearLayout top = new LinearLayout(a);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                TextView title = Ui.label(a, p.name + (r.vertical ? " (9:16)" : " (16:9)"), 14, 0xFF111111);
                title.setTypeface(Typeface.DEFAULT_BOLD);
                top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView badge = new TextView(a);
                badge.setText(r.ready ? "READY" : "NEEDS KEY");
                badge.setTextSize(10);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setTextColor(Color.WHITE);
                badge.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
                GradientDrawable bbg = new GradientDrawable();
                bbg.setColor(r.ready ? 0xFF34C759 : 0xFFF59E0B);
                bbg.setCornerRadius(Ui.dp(a, 8));
                badge.setBackground(bbg);
                top.addView(badge);
                card.addView(top);

                TextView info = Ui.label(a, "Key: " + d.maskedKey() + (r.missing.isEmpty() ? " — Ready to Go Live!" : "\nMissing: " + String.join(", ", r.missing)), 11, 0xFF4B5563);
                info.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 6));
                card.addView(info);

                stack(card, Ui.pill(a, "Auto-Fetch Stream Key / URL", 0xFF2D7FF9, v -> new Thread(() -> {
                    String res = setupStream(p.id, d.url, null, true);
                    a.runOnUiThread(() -> Toast.makeText(a, res, Toast.LENGTH_LONG).show());
                }).start()));
                stack(card, Ui.pill(a, "Configure RTMP + Stream Key", 0xFF34C759, v -> openManualStreamDialog(p)));
                stack(card, Ui.pill(a, "Test Live Ingest", 0xFF15803D, v -> testIngest(p)));
                stack(card, Ui.pill(a, "Reset to Official Defaults", 0xFF6B7280, v -> {
                    StudioDestinations.resetOne(a, p);
                    Toast.makeText(a, p.name + " server reset to official default. Stream key kept.", Toast.LENGTH_LONG).show();
                }));

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.setMargins(0, 0, 0, Ui.dp(a, 8));
                root.addView(card, lp);
            }

            ScrollView sv = new ScrollView(a);
            sv.addView(root);
            new AlertDialog.Builder(a)
                    .setTitle("\u26A1 Live Stream Auto-Setup & Preflight")
                    .setView(sv)
                    .setPositiveButton("Done", null)
                    .show();
        });
    }

    private void stack(LinearLayout parent, android.widget.Button b) {
        b.setTextSize(16);
        b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 52));
        lp.setMargins(0, Ui.dp(a, 6), 0, 0);
        parent.addView(b, lp);
    }

    void testIngest(StudioDestinations.Preset p) {
        StudioDestinations.Dest d = dests.load(p);
        String url = d.url == null || d.url.trim().isEmpty() ? defaultRtmpUrl(p.id) : d.url;
        Toast.makeText(a, "Testing " + p.name + " ingest...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            LiveIngest.Probe probe = LiveIngest.probe(url, d.key, 8000);
            String msg = (probe.ok ? "OK " : "FAILED ") + p.name + ": " + probe.message
                    + "\nServer: " + (url == null || url.isEmpty() ? "(none)" : url)
                    + "\nStream key: " + LiveIngest.maskKey(d.key);
            a.runOnUiThread(() -> new AlertDialog.Builder(a).setTitle("Live Ingest Preflight").setMessage(msg).setPositiveButton("OK", null).show());
        }).start();
    }

    void openManualStreamDialog(StudioDestinations.Preset p) {
        StudioDestinations.Dest d = dests.load(p);
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
        String defUrl = (d.url == null || d.url.isEmpty()) ? defaultRtmpUrl(p.id) : d.url;
        EditText urlEd = Ui.field(form, "RTMP(S) Server URL", defUrl, false);
        EditText keyEd = Ui.field(form, "Stream Key", d.key, true);
        if (p.defaultUrl != null && !p.defaultUrl.isEmpty()) Ui.note(form, "Official default: " + p.defaultUrl);
        else Ui.note(form, p.name + " gives a server URL for each stream. Paste the exact Server URL shown in its producer.");
        if ("tiktok".equals(p.id)) Ui.note(form, "TikTok's web feed cannot Go Live. Use TikTok LIVE Producer in desktop view for the RTMP Server URL and Stream Key, or connect TikTok through the RTMP Bridge (Restream).");
        ScrollView formScroll = new ScrollView(a);
        formScroll.addView(form);
        new AlertDialog.Builder(a)
                .setTitle("Configure " + p.name)
                .setView(formScroll)
                .setPositiveButton("Save & Enable", (dlg, w) -> {
                    String res = setupStream(p.id, urlEd.getText().toString(), keyEd.getText().toString(), false);
                    Toast.makeText(a, res.contains("READY") ? p.name + " is READY to Go Live!" : "Saved " + p.name, Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
