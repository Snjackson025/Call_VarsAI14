package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

/** v4.9.14: the "My Keys & Health" screen. Large text, high contrast, full-width buttons, masked keys only. */
final class KeyInventoryUi {
    private KeyInventoryUi() {}

    static void show(Activity a) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 12);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.WHITE);
        ScrollView sv = new ScrollView(a);
        sv.addView(root);
        AlertDialog dlg = new AlertDialog.Builder(a).setView(sv).setPositiveButton("Close", null).create();

        TextView title = text(a, "\uD83D\uDD11 My Keys & Health", 22, 0xFF111111);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);
        TextView summary = text(a, "", 18, 0xFF111111);
        summary.setTypeface(Typeface.DEFAULT_BOLD);
        summary.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
        root.addView(summary);
        TextView progress = text(a, "Keys are shown with only their last 4 characters.", 16, 0xFF333333);
        root.addView(progress);

        final String[] filter = {"all"};
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        final Runnable[] render = new Runnable[1];
        render[0] = () -> renderList(a, list, summary, filter[0], render[0]);

        root.addView(big(a, "\uD83E\uDE7A Check All Keys Live", 0xFF15803D, v -> {
            progress.setText("Checking every saved key with real live requests...");
            new Thread(() -> {
                int ok = 0, bad = 0, skipped = 0;
                List<KeyInventory.Entry> cat = KeyInventory.catalog();
                for (KeyInventory.Entry en : cat) {
                    if (!KeyInventory.configured(a, en)) continue;
                    final String name = en.label;
                    a.runOnUiThread(() -> progress.setText("Checking " + name + "..."));
                    KeyInventory.Check k = KeyInventory.check(a, en);
                    if (!k.ran) skipped++; else if (k.ok) ok++; else bad++;
                    a.runOnUiThread(render[0]);
                }
                final String msg = "Key check done. " + ok + " passed, " + bad + " failed"
                        + (skipped > 0 ? ", " + skipped + " saved but could not be tested automatically" : "") + ".";
                a.runOnUiThread(() -> { progress.setText(msg); render[0].run(); });
                SpokenGuide.say(a, msg);
            }, "key-check-all").start();
        }));
        root.addView(big(a, "\uD83D\uDCCB Export / Share Ordered Key List", 0xFF7C3AED, v -> exportShare(a, filter[0])));

        LinearLayout filters = new LinearLayout(a);
        filters.setOrientation(LinearLayout.VERTICAL);
        String[][] fs = {{"all", "All"}, {"saved", "Saved"}, {"attention", "Needs Attention (Broken / Renew)"}, {"missing", "Missing"}};
        for (String[] f : fs) {
            filters.addView(big(a, f[1], 0xFF374151, v -> { filter[0] = f[0]; render[0].run(); }));
        }
        root.addView(filters);
        root.addView(list);
        render[0].run();
        dlg.show();
    }

    private static void renderList(Activity a, LinearLayout list, TextView summary, String filter, Runnable rerender) {
        list.removeAllViews();
        List<KeyInventory.Row> rows = KeyInventory.rows(a);
        summary.setText(KeyInventory.summary(rows));
        int n = 0;
        for (String cat : KeyInventory.CATEGORIES) {
            boolean head = false;
            for (KeyInventory.Row r : rows) {
                if (!r.e.category.equals(cat) || !KeyInventory.matchesFilter(r, filter)) continue;
                if (!head) {
                    TextView h = text(a, cat, 19, 0xFF1D4ED8);
                    h.setTypeface(Typeface.DEFAULT_BOLD);
                    h.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 4));
                    list.addView(h);
                    head = true;
                }
                n++;
                list.addView(card(a, n, r, rerender));
            }
        }
        if (n == 0) list.addView(text(a, "Nothing matches this filter.", 17, 0xFF333333));
    }

    private static LinearLayout card(Activity a, int n, KeyInventory.Row r, Runnable rerender) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 12);
        card.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF8FAFC);
        bg.setStroke(Ui.dp(a, 2), 0xFFCBD5E1);
        bg.setCornerRadius(Ui.dp(a, 10));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(a, 8);
        card.setLayoutParams(lp);

        TextView name = text(a, n + ". " + r.label, 18, 0xFF111111);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(name);
        TextView pill = text(a, KeyInventory.pill(r.status), 17, Color.WHITE);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
        GradientDrawable pb = new GradientDrawable();
        pb.setColor(color(r.status));
        pb.setCornerRadius(Ui.dp(a, 8));
        pill.setBackground(pb);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2);
        pp.topMargin = Ui.dp(a, 4);
        pill.setLayoutParams(pp);
        card.addView(pill);

        if (r.configured) {
            card.addView(text(a, "Key: " + r.masked + "  \u00B7  saved " + KeyInventory.day(r.savedAt), 16, 0xFF222222));
            card.addView(text(a, "Last checked: " + KeyInventory.when(r.lastChecked), 16, 0xFF222222));
            if (!r.lastMsg.isEmpty()) card.addView(text(a, "Last result: " + r.lastMsg, 16, r.status.equals(KeyInventory.BROKEN) ? 0xFFB91C1C : 0xFF222222));
        } else {
            card.addView(text(a, "Not set yet. Adding it would unlock the feature below.", 16, 0xFF444444));
        }
        card.addView(text(a, "Provides: " + r.e.provides, 16, 0xFF111111));
        card.addView(text(a, "Renewal: " + KeyInventory.renewalLine(r), 16, 0xFF111111));

        if (r.configured) card.addView(big(a, r.status.equals(KeyInventory.BROKEN) ? "\u2705 Test Now / Renew Check" : "\u2705 Test Now", 0xFF15803D, v -> {
            Toast.makeText(a, "Testing " + r.e.label + " live...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                KeyInventory.Check k = KeyInventory.check(a, r.e);
                a.runOnUiThread(() -> {
                    rerender.run();
                    new AlertDialog.Builder(a).setTitle(r.e.label).setMessage(k.msg).setPositiveButton("OK", null).show();
                });
            }).start();
        }));
        if ("elevenlabs".equals(r.e.id)) card.addView(big(a, "\uD83D\uDD11 Enter / Replace ElevenLabs Key", 0xFF15803D, v -> ElevenKeyUi.dialog(a, rerender)));
        card.addView(big(a, "\u270F\uFE0F Label / Renew Date", 0xFF2D7FF9, v -> labelDialog(a, r, rerender)));
        if (!r.e.renewUrl.isEmpty()) card.addView(big(a, r.configured ? "\uD83D\uDD27 Open Setup / Renew" : "\uD83D\uDD27 Open Setup", 0xFF5856D6, v -> {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.e.renewUrl))); }
            catch (Exception ex) { Toast.makeText(a, "Couldn't open " + r.e.renewUrl, Toast.LENGTH_LONG).show(); }
        }));
        return card;
    }

    private static void labelDialog(Activity a, KeyInventory.Row r, Runnable rerender) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 16);
        box.setPadding(p, p, p, p);
        box.addView(text(a, "Your own label for this key (optional), like \"Business main\" or \"Personal\".", 16, 0xFF111111));
        EditText label = new EditText(a);
        label.setTextSize(18);
        label.setHint("Label");
        label.setText(KeyInventory.customLabel(a, r.e));
        box.addView(label);
        box.addView(text(a, "Renew after this many days (0 = no day limit). Now: " + r.renewDays, 16, 0xFF111111));
        EditText days = new EditText(a);
        days.setTextSize(18);
        days.setInputType(InputType.TYPE_CLASS_NUMBER);
        days.setText(String.valueOf(r.renewDays));
        box.addView(days);
        new AlertDialog.Builder(a).setTitle(r.e.label).setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    int n = r.renewDays;
                    try { n = Integer.parseInt(days.getText().toString().trim()); } catch (Exception ignored) { }
                    KeyInventory.setLabelAndRenew(a, r.e, label.getText().toString(), n);
                    rerender.run();
                })
                .setNegativeButton("Cancel", null).show();
    }

    static String exportShare(Activity a, String filter) {
        String text = KeyInventory.exportText(KeyInventory.rows(a), filter);
        File f = null;
        try {
            File ws = a.getExternalFilesDir("workspace");
            if (ws == null) ws = new File(a.getFilesDir(), "workspace");
            ws.mkdirs();
            f = KeyInventory.saveExport(a, ws, text);
        } catch (Exception ignored) { }
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("CallVars key inventory", text));
        } catch (Exception ignored) { }
        try {
            if (f != null) Backup.shareFile(a, f, "text/plain", "Share key inventory");
            else {
                Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                a.startActivity(Intent.createChooser(s, "Share key inventory"));
            }
        } catch (Exception ignored) { }
        return text;
    }

    private static int color(String s) {
        switch (s) {
            case KeyInventory.WORKING: return 0xFF15803D;
            case KeyInventory.BROKEN: return 0xFFB91C1C;
            case KeyInventory.RENEW: return 0xFFB45309;
            case KeyInventory.UNTESTED: return 0xFFA16207;
            default: return 0xFF4B5563;
        }
    }

    private static TextView text(Activity a, String s, int sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static Button big(Activity a, String label, int color, android.view.View.OnClickListener l) {
        Button b = Ui.pill(a, label, color, l);
        b.setTextSize(17);
        b.setAllCaps(false);
        b.setMinHeight(Ui.dp(a, 52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 6);
        b.setLayoutParams(lp);
        b.setGravity(Gravity.CENTER);
        return b;
    }
}
