package com.snjackson.callvars;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.snjackson.callvars.Tools.bool;
import static com.snjackson.callvars.Tools.fn;
import static com.snjackson.callvars.Tools.props;
import static com.snjackson.callvars.Tools.str;

/**
 * 3.9 Smart glasses on the call screen: the Smart glasses page (choose my glasses, Glasses mode, audio, buttons, the
 * media watcher, AIXcore, help), the glasses' button actions, and the voice tools ("what am I looking at", "open AIXcore",
 * "take a picture with my glasses", watch for new glasses media).
 */
final class SmartGlasses {
    static final String HELP = "Smart glasses (AIXcore glasses, like the gs-98 / ECHO094 kind).\n\n"
            + "What works: the glasses are a Bluetooth headset, so with Glasses mode on she hears you through their microphone "
            + "and talks in your ears on calls, says \"Glasses connected\" when they connect, and the touchpad's tap goes to her "
            + "(talk, \"what am I looking at\", or stop talking; you choose). Photos and videos you take with the glasses reach "
            + "her after AIXcore copies them to the phone.\n\n"
            + "What doesn't: these glasses don't give other apps a live video feed, and there's no remote shutter for other "
            + "apps, so she can't see live or take a picture by herself. You press the button on the glasses (one press is a "
            + "photo, two presses a video).\n\n"
            + "How photos get to her: AIXcore pulls them off the glasses over the glasses' own Wi-Fi (the phone joins the "
            + "glasses' hotspot for a moment while it syncs). Open AIXcore and sync, then either:\n"
            + "1. Share: in AIXcore's album, open a photo or video, tap Share, and pick Call_Vars AI14. She describes it and you "
            + "can ask about it. Several at once work too.\n"
            + "2. Save to the gallery: if AIXcore has a save or download to phone option (in the album, or in its settings), turn "
            + "it on. Then pick that album under Smart glasses > Glasses album, and turn on Watch for new glasses media: she "
            + "notices each new one and tells you what it shows (or just notifies you).\n\n"
            + "Buttons: Android sends the touchpad to the app that played sound last. If a tap plays your music instead, say "
            + "something to her first or pause the music app. During a real phone call the tap answers or ends the call as usual.\n\n"
            + "Costs: each look is one AI vision call on your AI key. The watcher asks before it starts and stops at "
            + MAX() + " looks an hour.";

    private static int MAX() { return GlassesWatch.MAX_PER_HOUR; }

    private final Activity a;
    private final Features.Host host;
    private final SharedPreferences prefs;
    private final AppConnector apps;
    private Dialog pageDialog;

    SmartGlasses(Activity a, Features.Host host, AppConnector apps) {
        this.a = a;
        this.host = host;
        this.prefs = host.prefs();
        this.apps = apps;
        Glasses.ui = this;
        Glasses.attach(a, "app");
    }

    void release() {
        if (Glasses.ui == this) Glasses.ui = null;
        Glasses.detach(a, "app");
        if (pageDialog != null && pageDialog.isShowing()) pageDialog.dismiss();
    }

    void status(String text) { host.status(text); }

    void announce(String text) { host.announce(text, false); }

    // ---------- Buttons ----------

    void onButton(String action) {
        switch (action) {
            case Glasses.TALK: host.talkNow(); break;
            case Glasses.LOOK: lookLatest(""); break;
            case Glasses.STOP: host.hush(); break;
            default: break;
        }
        Glasses.claimButtons();
    }

    /** "What am I looking at": the newest glasses photo goes into the conversation, so follow-up questions work. */
    void lookLatest(String question) {
        new Thread(() -> {
            Glasses.Media m = Glasses.latest(a);
            if (m == null) {
                host.announce("I don't have a photo from your glasses yet. Press the photo button on the glasses, then sync in "
                        + "AIXcore and share it to me, or turn on Watch for new glasses media.", false);
                return;
            }
            send(m, question);
        }, "glasses-look").start();
    }

    /** From a "new photo from your glasses" notification. */
    void lookAt(Uri uri) {
        new Thread(() -> {
            String type = null;
            try { type = a.getContentResolver().getType(uri); } catch (Exception ignored) { }
            send(new Glasses.Media(uri, type != null && type.startsWith("video"), System.currentTimeMillis(), true), "");
        }, "glasses-look").start();
    }

    private void send(Glasses.Media m, String question) {
        if (!host.ai().configured()) { host.announce("Add an AI key in Settings so I can see your glasses photos.", false); return; }
        try {
            List<String> pics = Glasses.pictures(a, m);
            String what = m.video ? "three frames from the newest video from my smart glasses" : "the newest photo from my smart glasses";
            String q = question == null || question.trim().isEmpty() ? "What am I looking at?" : question.trim();
            host.askAbout(pics, q + " Attached is " + what + ", taken " + m.age() + "."
                    + (m.sure ? "" : " (It's the newest on the phone; it may not be from the glasses.)"));
        } catch (Exception e) {
            host.announce("I couldn't open the newest glasses " + (m.video ? "video" : "photo") + ": " + e.getMessage(), false);
        }
    }

    // ---------- Settings section and page ----------

    void settingsSection(LinearLayout form) {
        Ui.header(form, "Smart glasses");
        Ui.note(form, Glasses.statusLine(a) + " Glasses as her ears and voice, the touchpad as her button, and photos from "
                + "AIXcore. Live video isn't available from these glasses.");
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "Smart glasses", 0xFF2D7FF9, v -> page()),
                Ui.pill(a, "Help", 0xFF8E8E93, v -> info())));
    }

    void page() {
        if (pageDialog != null && pageDialog.isShowing()) pageDialog.dismiss();
        Dialog[] d = new Dialog[1];
        LinearLayout form = Ui.page(a, "Smart glasses", d);
        pageDialog = d[0];
        TextView state = Ui.note(form, Glasses.statusLine(a));

        Ui.header(form, "Glasses");
        Switch mode = toggle(form, "Glasses mode", Glasses.on(a));
        Ui.note(form, "On: she uses your glasses for calls, hears the touchpad, and can watch for new glasses photos. Off: the "
                + "media buttons are left alone.");
        TextView chosen = Ui.note(form, "My glasses: " + (Glasses.name(a).isEmpty() ? "not chosen" : Glasses.name(a)));
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "Choose my glasses", 0xFF2D7FF9, v -> choose(() -> {
                    chosen.setText("My glasses: " + (Glasses.name(a).isEmpty() ? "not chosen" : Glasses.name(a)));
                    state.setText(Glasses.statusLine(a));
                })),
                Ui.pill(a, "Open AIXcore", 0xFF34C759, v -> openAix())));
        mode.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("glasses_mode", on).apply();
            Glasses.refresh(a);
            ListenService.refresh(a);
            if (on && Glasses.name(a).isEmpty()) choose(() -> chosen.setText("My glasses: " + Glasses.name(a)));
            state.postDelayed(() -> state.setText(Glasses.statusLine(a)), 400);
        });

        Ui.header(form, "Her ears and voice");
        Switch route = toggle(form, "Calls with her use the glasses when they're connected", prefs.getBoolean("glasses_route", true));
        route.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("glasses_route", on).apply());
        Switch mic = toggle(form, "Always listening hears me through the glasses' microphone", prefs.getBoolean("glasses_mic_wake", false));
        Ui.note(form, "Android 12 or newer. While it listens this keeps the glasses in headset (call) mode, so music sounds flatter "
                + "and the glasses' battery drains faster. Off: the phone's microphone listens for the wake phrase.");
        mic.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean("glasses_mic_wake", on).apply(); ListenService.refresh(a); });

        Ui.header(form, "Touchpad");
        Ui.note(form, "What each glasses button does while Glasses mode is on.");
        for (String[] btn : new String[][]{{"tap", "Tap (play / pause)"}, {"next", "Next track"}, {"prev", "Previous track"}}) {
            TextView t = Ui.note(form, "");
            Runnable show = () -> t.setText(btn[1] + ": " + Glasses.actionLabel(Glasses.buttonAction(a, btn[0])));
            show.run();
            t.setTextSize(14);
            t.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle(btn[1]).setItems(Glasses.ACTION_LABELS, (dd, w) -> {
                prefs.edit().putString("glasses_btn_" + btn[0], Glasses.ACTIONS[w]).apply();
                show.run();
            }).show());
        }
        Ui.note(form, "Tap a line to change it.");

        Ui.header(form, "Photos and videos from the glasses");
        Ui.note(form, "Share from AIXcore's album to Call_Vars AI14 any time. Or have her notice new ones in the gallery:");
        TextView albumNote = Ui.note(form, "Glasses album: " + (Glasses.album(a).isEmpty() ? "any (all new photos and videos)" : Glasses.album(a)));
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Glasses album", 0xFF2D7FF9, v -> chooseAlbum(albumNote))));
        Switch watch = toggle(form, "Watch for new glasses media", GlassesWatch.on(a));
        Switch justNotify = toggle(form, "Only notify me (don't look automatically)", GlassesWatch.MODE_NOTIFY.equals(GlassesWatch.mode(a)));
        justNotify.setOnCheckedChangeListener((b, on) ->
                prefs.edit().putString("glasses_watch_mode", on ? GlassesWatch.MODE_NOTIFY : GlassesWatch.MODE_SPEAK).apply());
        Ui.note(form, "Runs while the app or Always listening is running. Looking uses one paid AI vision call per photo or video "
                + "(up to " + GlassesWatch.MAX_PER_HOUR + " an hour, then it just notifies).");
        watch.setOnCheckedChangeListener((b, on) -> {
            if (on == GlassesWatch.on(a)) return;
            if (!on) { prefs.edit().putBoolean("glasses_watch", false).apply(); Glasses.refresh(a); return; }
            watch.setChecked(false);
            confirmWatch(() -> watch.setChecked(true));
        });

        Ui.header(form, "Help");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "How it works", 0xFF8E8E93, v -> info()),
                Ui.pill(a, "Look at the newest photo", 0xFF34C759, v -> lookLatest(""))));
    }

    /** Cost notice, then the media permission, then the watcher. */
    void confirmWatch(Runnable started) {
        boolean notify = GlassesWatch.MODE_NOTIFY.equals(GlassesWatch.mode(a));
        String msg = notify ? "She'll post a notification for each new photo or video while the app or Always listening runs. "
                + "Nothing is sent to the AI until you tap one."
                : "Each new photo or video from the glasses is sent to your AI service (" + host.ai().model + ") once, and she says "
                + "what it shows. That's a paid AI call each time, up to " + GlassesWatch.MAX_PER_HOUR + " an hour (then she only "
                + "notifies). It runs while the app or Always listening is running." + (host.ai().configured() ? "" : "\n\nAdd an AI key in Settings first.");
        new AlertDialog.Builder(a).setTitle("Watch for new glasses media?").setMessage(msg)
                .setPositiveButton("Turn on", (d, w) -> PermissionCenter.ensure(a,
                        PermissionCenter.forThisPhone(new String[]{"", "", "android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"}, 2),
                        () -> {
                            prefs.edit().putBoolean("glasses_watch", true).putBoolean("glasses_mode", true).apply();
                            Glasses.refresh(a);
                            if (started != null) started.run();
                            Toast.makeText(a, "Watching for new glasses photos and videos", Toast.LENGTH_SHORT).show();
                        },
                        () -> Toast.makeText(a, "Watching needs Photos and videos", Toast.LENGTH_LONG).show()))
                .setNegativeButton("Not now", null).show();
    }

    @SuppressLint("MissingPermission")
    private void choose(Runnable after) {
        PermissionCenter.ensure(a, new String[]{"android.permission.BLUETOOTH_CONNECT"}, () -> chooseFrom(pairedNames(), after),
                () -> chooseFrom(Glasses.connectedNames(a), after));
    }

    @SuppressLint("MissingPermission")
    private List<String[]> pairedNames() {
        List<String[]> out = new ArrayList<>();
        try {
            BluetoothManager bm = (BluetoothManager) a.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
            if (ad != null && ad.isEnabled())
                for (BluetoothDevice d : ad.getBondedDevices()) {
                    String n = d.getName();
                    if (n != null && !n.isEmpty()) out.add(new String[]{n, d.getAddress()});
                }
        } catch (Exception ignored) { }
        // Likely glasses first.
        out.sort((x, y) -> Boolean.compare(!likely(x[0]), !likely(y[0])));
        return out;
    }

    private static boolean likely(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        return s.contains("glass") || s.contains("gs-") || s.contains("gs9") || s.contains("echo") || s.contains("ai") || s.contains("oloiu");
    }

    private void chooseFrom(Object list, Runnable after) {
        List<String[]> devices = new ArrayList<>();
        if (list instanceof List) for (Object o : (List<?>) list) {
            if (o instanceof String[]) devices.add((String[]) o);
            else if (o != null) devices.add(new String[]{o.toString(), ""});
        }
        if (devices.isEmpty()) {
            new AlertDialog.Builder(a).setTitle("No Bluetooth devices").setMessage("Pair the glasses in Android's Bluetooth settings "
                    + "first (they show up as a headset), then come back and choose them.").setPositiveButton("OK", null).show();
            return;
        }
        String[] names = new String[devices.size()];
        for (int i = 0; i < names.length; i++) names[i] = devices.get(i)[0];
        new AlertDialog.Builder(a).setTitle("Which one is your glasses?").setItems(names, (d, w) -> {
            prefs.edit().putString("glasses_name", devices.get(w)[0]).putString("glasses_addr", devices.get(w)[1]).apply();
            Glasses.refresh(a);
            if (after != null) after.run();
        }).setNegativeButton("Cancel", null).show();
    }

    private void chooseAlbum(TextView note) {
        PermissionCenter.ensure(a, PermissionCenter.forThisPhone(new String[]{"", "", "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO"}, 2), () -> new Thread(() -> {
            List<String> albums = Glasses.albums(a);
            a.runOnUiThread(() -> {
                List<String> items = new ArrayList<>();
                items.add("Any album (all new photos and videos)");
                items.addAll(albums);
                new AlertDialog.Builder(a).setTitle("Which album does AIXcore save into?")
                        .setItems(items.toArray(new String[0]), (d, w) -> {
                            prefs.edit().putString("glasses_album", w == 0 ? "" : items.get(w)).apply();
                            note.setText("Glasses album: " + (w == 0 ? "any (all new photos and videos)" : items.get(w)));
                        }).setNegativeButton("Cancel", null).show();
            });
        }, "albums").start(), () -> Toast.makeText(a, "Choosing an album needs Photos and videos", Toast.LENGTH_LONG).show());
    }

    private void openAix() {
        if (!Glasses.openAixcore(a)) {
            new AlertDialog.Builder(a).setTitle("AIXcore isn't installed")
                    .setMessage("Your glasses' photos come through the AIXcore app. Open its Google Play page?")
                    .setPositiveButton("Google Play", (d, w) -> apps.playStore(Glasses.AIX_PKG, true))
                    .setNegativeButton("Cancel", null).show();
        }
    }

    private void info() {
        TextView t = new TextView(a);
        t.setText(HELP);
        t.setTextSize(14);
        t.setTextColor(0xFF222222);
        t.setPadding(Ui.dp(a, 22), Ui.dp(a, 10), Ui.dp(a, 22), Ui.dp(a, 10));
        ScrollView sv = new ScrollView(a);
        sv.addView(t);
        new AlertDialog.Builder(a).setTitle("Smart glasses").setView(sv).setPositiveButton("OK", null).show();
    }

    private Switch toggle(LinearLayout form, String label, boolean on) {
        Switch s = new Switch(a);
        s.setText(label);
        s.setTextSize(15);
        s.setChecked(on);
        s.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
        form.addView(s);
        return s;
    }

    // ---------- AI tools ----------

    void schema(JSONArray t) throws Exception {
        t.put(fn("glasses_look", "Look at the newest photo (or video) from the user's smart glasses and say what it shows: \"what am I "
                        + "looking at\", \"what did my glasses just see\", \"read that sign\". One AI vision call. The glasses can't stream "
                        + "live video, so it's the last photo they took.",
                props("question", str("What the user wants to know, optional")), (String[]) null));
        t.put(fn("glasses_take_picture", "The user wants a picture taken with their glasses. There's no remote shutter, so this tells "
                        + "you what to say (they press the glasses button) and makes you look at the next photo automatically when it arrives.",
                props(), (String[]) null));
        t.put(fn("open_aixcore", "Open the AIXcore app that runs the user's smart glasses (to take, sync or share photos). When the "
                        + "user asked for it themselves, that is their yes; otherwise ask first.",
                props("confirmed", bool("True when the user asked for it or agreed")), "confirmed"));
        t.put(fn("glasses_watch", "Watch for new glasses media: on (each new glasses photo or video is described out loud; a paid AI "
                        + "call each, up to " + GlassesWatch.MAX_PER_HOUR + " an hour; tell them that and get a yes first, then call with "
                        + "confirmed=true; the phone shows the notice and they tap Turn on), off, or status.",
                props("action", str("on, off or status"), "confirmed", bool("True only after the user agreed to the AI usage")), "action"));
        t.put(fn("glasses_status", "Smart glasses: whether Glasses mode is on, which glasses, connected or not, and what the buttons do. "
                        + "Also opens the Smart glasses page when open=true.",
                props("open", bool("True to open the Smart glasses page")), (String[]) null));
    }

    String run(String name, JSONObject args) throws Exception {
        switch (name) {
            case "glasses_look": {
                Glasses.Media m = Glasses.latest(a);
                if (m == null) return "No glasses photo yet. Tell the user to press the photo button on the glasses, open AIXcore so it syncs "
                        + "over the glasses' Wi-Fi, then share the photo to this app (or turn on Watch for new glasses media). "
                        + (Glasses.mediaAllowed(a) ? "" : "The Photos and videos permission is off, so you can't see the gallery.");
                if (!host.ai().configured()) return "No AI key is set, so you can't look. The user adds one in Settings.";
                String d = Glasses.describe(a, m, args.optString("question", ""));
                return "The newest glasses " + (m.video ? "video" : "photo") + " (taken " + m.age() + (m.sure ? "" : ", newest on the phone, "
                        + "may not be from the glasses") + "): " + d;
            }
            case "glasses_take_picture": {
                if (!Glasses.mediaAllowed(a)) {
                    PermissionCenter.ensure(a, PermissionCenter.forThisPhone(new String[]{"", "", "android.permission.READ_MEDIA_IMAGES",
                            "android.permission.READ_MEDIA_VIDEO"}, 2), () -> GlassesWatch.armOnce(a, 5 * 60_000L), null);
                } else GlassesWatch.armOnce(a, 5 * 60_000L);
                return "Tell the user: I can't press the shutter for you; press the photo button on your glasses once (twice for a "
                        + "video). It reaches me after AIXcore syncs it over the glasses' Wi-Fi" + (Glasses.aixcoreInstalled(a) ? " (offer to "
                        + "open AIXcore if it doesn't sync by itself)" : "") + ", and I'll look at it automatically in the next five "
                        + "minutes if it lands in the phone's gallery; otherwise they share it from AIXcore to this app.";
            }
            case "open_aixcore":
                if (!args.optBoolean("confirmed", false)) return "Not opened. Ask the user first, then call again with confirmed=true.";
                return Glasses.openAixcore(a) ? "Opened AIXcore." : "AIXcore isn't installed. Offer to open its Play Store page (play_store_page with "
                        + Glasses.AIX_PKG + ").";
            case "glasses_watch": {
                String act = args.optString("action", "status").toLowerCase(Locale.ROOT);
                if ("off".equals(act)) { prefs.edit().putBoolean("glasses_watch", false).apply(); Glasses.refresh(a); return "Stopped watching for new glasses media."; }
                if ("on".equals(act)) {
                    if (!args.optBoolean("confirmed", false)) return "Not started. Tell the user each new glasses photo or video is sent to their "
                            + "AI service once (a paid call each, up to " + GlassesWatch.MAX_PER_HOUR + " an hour) and runs while the app or "
                            + "Always listening runs. Get a yes, then call again with confirmed=true.";
                    a.runOnUiThread(() -> confirmWatch(null));
                    return "The phone shows the notice; it starts when the user taps Turn on.";
                }
                return GlassesWatch.on(a) ? "Watching for new glasses media (" + (GlassesWatch.running() ? "running" : "waiting for the app or "
                        + "Always listening, or the Photos permission") + ")." : "Not watching for new glasses media.";
            }
            case "glasses_status":
                if (args.optBoolean("open", false)) a.runOnUiThread(this::page);
                return Glasses.statusLine(a) + " Tap: " + Glasses.actionLabel(Glasses.buttonAction(a, "tap")) + "; next: "
                        + Glasses.actionLabel(Glasses.buttonAction(a, "next")) + "; previous: " + Glasses.actionLabel(Glasses.buttonAction(a, "prev"))
                        + ". Live video from the glasses isn't available to other apps.";
            default: return null;
        }
    }

    String promptNote() {
        StringBuilder sb = new StringBuilder(" Smart glasses: glasses_look (the newest glasses photo; there is no live video), "
                + "glasses_take_picture (they press the glasses button; you look when it arrives), open_aixcore, glasses_watch, glasses_status. ");
        if (Glasses.on(a)) sb.append(Glasses.statusLine(a)).append(' ');
        return sb.toString();
    }
}
