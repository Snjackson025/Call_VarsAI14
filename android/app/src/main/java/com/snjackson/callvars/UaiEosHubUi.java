package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** v4.9.22: the UAI-EOS Hosting & Ecosystem Hub screen with Command Center + 7 engines. */
final class UaiEosHubUi {
    static final String[] TABS = {"Command Center", "1 Hosting", "2 Digital Lifeline", "3 Switchboard", "4 Data Architect", "5 Nson Converter", "6 Omni Weaver", "7 Knowledge", "🧠 General Orchestrator"};
    final Activity a;
    final File ws;
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    LinearLayout body;
    String tab = TABS[0];
    Dialog dialog;
    Runnable refresh;

    UaiEosHubUi(Activity a, File workspace) { this.a = a; this.ws = workspace; }

    int dp(int v) { return Ui.dp(a, v); }
    File hosting() { return UaiEosHub.dir(ws); }
    void ui(Runnable r) { a.runOnUiThread(r); }
    void work(Runnable r) { bg.execute(() -> { try { r.run(); } catch (Exception e) { toast("Error: " + e.getMessage()); } }); }
    void toast(String s) { ui(() -> android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show()); }

    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextIsSelectable(true);
        return t;
    }

    TextView button(String s, int color, android.view.View.OnClickListener l) { return ElevenKeyUi.bigButton(a, s, color, l); }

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

    LinearLayout inputRow(String label, String hint, EditText[] out) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(tv(label, 16, Color.WHITE, true));
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        EditText e = ElevenKeyUi.keyField(a);
        e.setHint(hint);
        out[0] = e;
        row.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView paste = button("\uD83D\uDCCB Paste", 0xFF2563EB, v -> {
            String k = ElevenKeyUi.clipboard(a);
            if (k.isEmpty()) toast("Clipboard is empty."); else { e.setText(k); e.setSelection(e.getText().length()); }
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2); pp.leftMargin = dp(6);
        row.addView(paste, pp);
        wrap.addView(row, top());
        return wrap;
    }

    void open(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { toast("Can't open " + url); }
    }

    void share(String text) {
        try { a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share")); } catch (Exception e) { toast("Can't share"); }
    }

    void showQr(String url) {
        try {
            ImageView iv = new ImageView(a);
            iv.setImageBitmap(UaiEosHub.qr(url, dp(280)));
            new AlertDialog.Builder(a).setTitle(url).setView(iv).setPositiveButton("Share link", (d, w) -> share(url)).setNegativeButton("Close", null).show();
        } catch (Exception e) { toast("QR failed: " + e.getMessage()); }
    }

    void show() { show(TABS[0]); }

    void show(String start) {
        tab = start;
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog = d;
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF000000);
        page.setPadding(dp(10), dp(8), dp(10), 0);
        LinearLayout topBar = new LinearLayout(a);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.addView(button("\u2715 Close", 0xFF3A3A3C, v -> d.dismiss()));
        TextView title = tv("\uD83C\uDF10 UAI-EOS Hub", 22, Color.WHITE, true);
        title.setPadding(dp(12), 0, 0, 0);
        topBar.addView(title);
        page.addView(topBar);

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(a);
        hs.addView(tabs);
        page.addView(hs, top());
        ScrollView sv = new ScrollView(a);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(6), 0, dp(30));
        sv.addView(body);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        refresh = () -> {
            tabs.removeAllViews();
            for (String t : TABS) {
                TextView x = tv(t, 17, t.equals(tab) ? 0xFF000000 : 0xFFE5E7EB, true);
                GradientDrawable g = new GradientDrawable();
                g.setColor(t.equals(tab) ? 0xFF38BDF8 : 0xFF1F2937); g.setCornerRadius(dp(20));
                x.setBackground(g);
                x.setPadding(dp(14), dp(10), dp(14), dp(10));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = dp(6);
                x.setOnClickListener(v -> { tab = t; refresh.run(); });
                tabs.addView(x, lp);
            }
            body.removeAllViews();
            switch (tab) {
                case "1 Hosting": hostingTab(); break;
                case "2 Digital Lifeline": lifelineTab(); break;
                case "3 Switchboard": switchboardTab(); break;
                case "4 Data Architect": dataTab(); break;
                case "5 Nson Converter": nsonTab(); break;
                case "6 Omni Weaver": omniTab(); break;
                case "7 Knowledge": knowledgeTab(); break;
                case "🧠 General Orchestrator": new CloudControlUi(this).orchestrator(body); break;
                default: commandTab();
            }
        };
        refresh.run();
        d.setContentView(Ui.safe(page));
        ElevenKeyUi.keyboardFriendly(d.getWindow());
        d.show();
    }

    void header(String t, String sub) {
        body.addView(tv(t, 21, Color.WHITE, true), top());
        if (sub != null) body.addView(tv(sub, 15, 0xFFD1D5DB, false));
    }

    JSONArray sites() { return UaiEosHub.readArray(new File(hosting(), "sites.json")); }

    void commandTab() {
        header("Command Center \u00B7 AI MAN Overview", "UAI-EOS Build 001 \u00B7 CallVarsAI");
        JSONArray s = sites();
        int rescued = 0;
        for (int i = 0; i < s.length(); i++) if (s.optJSONObject(i) != null && s.optJSONObject(i).optBoolean("rescued")) rescued++;
        JSONArray eco = ecosystems();
        JSONArray kn = UaiEosHub.readArray(new File(ws, "studio/knowledge/vault.json"));
        LinearLayout c = card();
        c.addView(tv("\uD83C\uDFE0 Hosted sites: " + s.length(), 18, Color.WHITE, true));
        c.addView(tv("\uD83D\uDEDF Rescued sites: " + rescued, 18, Color.WHITE, true));
        c.addView(tv("\uD83D\uDD17 Connected ecosystems: " + eco.length(), 18, Color.WHITE, true));
        c.addView(tv("\uD83E\uDDE0 Knowledge items: " + kn.length(), 18, Color.WHITE, true));
        c.addView(tv("\uD83D\uDCBE Workspace storage: " + String.format(Locale.US, "%.1f MB", UaiEosEngines.folderSize(ws) / 1048576.0), 18, Color.WHITE, true));
        body.addView(c, top());
        body.addView(tv("Engines", 18, 0xFF38BDF8, true), top());
        String[][] tiles = {{"1 Hosting", "\uD83C\uDFD7\uFE0F 001 Infrastructure Manager / Hosting Center"}, {"2 Digital Lifeline", "\uD83D\uDEDF 002 Digital Lifeline (website rescue)"},
                {"3 Switchboard", "\uD83D\uDD00 003 Domain Switchboard (portability)"}, {"4 Data Architect", "\uD83D\uDDC2\uFE0F 004 Universal Data Architect"},
                {"5 Nson Converter", "\uD83D\uDD01 005 Nson Conversion Engine"}, {"6 Omni Weaver", "\uD83E\uDDF5 006 Omni Weaver (ecosystems)"}, {"7 Knowledge", "\uD83E\uDDE0 007 Memory & Knowledge Engine"}};
        for (String[] t : tiles) body.addView(button(t[1], 0xFF1E3A5F, v -> { tab = t[0]; refresh.run(); }), top());
    }

    void saveSite(JSONObject site) throws Exception {
        JSONArray s = sites();
        JSONArray out = new JSONArray();
        boolean replaced = false;
        for (int i = 0; i < s.length(); i++) {
            JSONObject o = s.getJSONObject(i);
            if (o.optString("repo").equals(site.optString("repo"))) { out.put(site); replaced = true; } else out.put(o);
        }
        if (!replaced) out.put(site);
        UaiEosHub.write(new File(hosting(), "sites.json"), out);
    }

    void deployFlow(String sourcePath, boolean rescued, TextView out) {
        final EditText[] name = new EditText[1], owner = new EditText[1], domain = new EditText[1], src = new EditText[1];
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        box.setPadding(dp(14), dp(10), dp(14), dp(10));
        box.addView(inputRow("Site name (used in the web address)", "my-site", name));
        box.addView(inputRow("Owner / client name", "Client name", owner), top());
        box.addView(inputRow("Custom domain (optional)", "example.com", domain), top());
        box.addView(inputRow("Workspace file or folder (HTML / ZIP / folder; empty = starter page)", "site/index.html", src), top());
        if (sourcePath != null) src[0].setText(sourcePath);
        if (!pendingSlug.isEmpty()) { name[0].setText(pendingSlug); pendingSlug = ""; }
        ScrollView sv = new ScrollView(a); sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(a).setTitle("Deploy free site to GitHub Pages").setView(sv)
                .setPositiveButton("\uD83D\uDE80 Deploy", (d, w) -> {
                    String n = name[0].getText().toString(), o = owner[0].getText().toString(), dm = domain[0].getText().toString(), sp = src[0].getText().toString();
                    out.setText("Deploying to GitHub Pages\u2026");
                    work(() -> {
                        try {
                            File dir = UaiEosHub.prepareSource(ws, sp, n, o);
                            UaiEosHub.DeployResult r = UaiEosHub.deployGitHubPages(a, dir, n.isEmpty() ? o : n, dm);
                            JSONObject site = new JSONObject().put("name", n.isEmpty() ? r.repo : n).put("owner", o).put("repo", r.repo).put("url", r.url)
                                    .put("domain", UaiEosEngines.cleanDomain(dm)).put("provider", "GitHub Pages").put("files", r.files).put("source", dir.getPath())
                                    .put("rescued", rescued).put("created", System.currentTimeMillis());
                            saveSite(site);
                            ui(() -> {
                                out.setText("\u2705 Deployed " + r.files + " file(s) to " + r.repo + "\n" + r.pagesNote + "\nLive address: " + r.url
                                        + "\n(A brand-new Pages site can take a minute or two to come online.)");
                                body.addView(button("\uD83C\uDF10 Open " + r.url, 0xFF15803D, v -> open(r.url)), top());
                                body.addView(button("\uD83D\uDCF1 Show QR", 0xFF2563EB, v -> showQr(r.url)), top());
                            });
                        } catch (Exception e) { ui(() -> out.setText("\u274C Deploy failed: " + e.getMessage())); }
                    });
                }).setNegativeButton("Cancel", null).create();
        dlg.setOnShowListener(x -> ElevenKeyUi.keyboardFriendly(dlg.getWindow()));
        dlg.show();
    }

    void hostingTab() {
        header("Engine 001 \u00B7 Hosting Center", "Free $0/month hosting on GitHub Pages, plus other providers.");
        TextView out = tv("", 16, 0xFFE5E7EB, false);
        body.addView(button("\uD83D\uDE80 Deploy Free Site to GitHub Pages", 0xFF15803D, v -> deployFlow(null, false, out)), top());
        body.addView(out, top());
        body.addView(tv("Other providers", 18, 0xFF38BDF8, true), top());
        String[][] prov = {{"Cloudflare Pages", "https://dash.cloudflare.com/?to=/:account/pages"}, {"Netlify", "https://app.netlify.com/drop"}, {"Vercel", "https://vercel.com/new"},
                {"GoDaddy", "https://www.godaddy.com/hosting"}, {"Bluehost", "https://www.bluehost.com/"}, {"Hostinger", "https://www.hostinger.com/"},
                {"DigitalOcean", "https://cloud.digitalocean.com/apps"}, {"AWS", "https://aws.amazon.com/amplify/"}};
        for (String[] p : prov) {
            LinearLayout c = card();
            c.addView(tv(p[0], 18, Color.WHITE, true));
            TextView st = tv("", 15, 0xFFD1D5DB, false);
            c.addView(st);
            LinearLayout row = new LinearLayout(a);
            if (p[0].matches("Cloudflare Pages|Netlify|Vercel")) row.addView(button("\uD83E\uDE7A Check token", 0xFF1E3A5F, v -> { st.setText("Checking\u2026"); work(() -> { String r = UaiEosHub.providerStatus(a, p[0]); ui(() -> st.setText(r)); }); }));
            TextView link = button("Open dashboard", 0xFF2563EB, v -> open(p[1]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.leftMargin = dp(6);
            row.addView(link, lp);
            c.addView(row, top());
            body.addView(c, top());
        }
        new CloudControlUi(this).controlPlane(body);
        body.addView(tv("Hosted sites", 18, 0xFF38BDF8, true), top());
        JSONArray s = sites();
        if (s.length() == 0) body.addView(tv("No hosted sites yet.", 16, 0xFFD1D5DB, false));
        for (int i = 0; i < s.length(); i++) {
            JSONObject site = s.optJSONObject(i);
            if (site == null) continue;
            String url = site.optString("url");
            LinearLayout c = card();
            c.addView(tv(site.optString("name") + (site.optBoolean("rescued") ? "  (rescued)" : ""), 18, Color.WHITE, true));
            c.addView(tv(url + "\n" + site.optString("repo") + (site.optString("owner").isEmpty() ? "" : " \u00B7 " + site.optString("owner")), 15, 0xFFD1D5DB, false));
            TextView st = tv(site.optString("lastCheck"), 15, 0xFFA7F3D0, false);
            c.addView(st);
            c.addView(button("\uD83C\uDF10 Open Live Site", 0xFF15803D, v -> open(url)), top());
            c.addView(button("\uD83E\uDE7A Check Uptime & SSL", 0xFF1E3A5F, v -> { st.setText("Checking\u2026"); work(() -> {
                String host = url.replaceFirst("^https?://", "").replaceFirst("/.*$", "");
                UaiEosEngines.SiteCheck ck = UaiEosEngines.checkSite(host);
                String path = url.replaceFirst("^https?://[^/]+", "");
                String extra = "";
                if (!path.isEmpty() && !path.equals("/")) { try { UaiEosEngines.Resp r = UaiEosEngines.http(url, "GET", null, null, 12000); extra = "\nPage " + path + ": HTTP " + r.code + " in " + r.ms + " ms"; } catch (Exception ignored) { } }
                String msg = ck.summary() + extra;
                try { site.put("lastCheck", msg); saveSite(site); } catch (Exception ignored) { }
                ui(() -> st.setText(msg));
            }); }), top());
            c.addView(button("\uD83D\uDCF1 Share Link & QR", 0xFF2563EB, v -> showQr(url)), top());
            String srcPath = site.optString("source");
            boolean resc = site.optBoolean("rescued");
            c.addView(button("\u270F\uFE0F Update Site", 0xFF7C3AED, v -> deployFlow(srcPath, resc, st)), top());
            body.addView(c, top());
        }
    }

    File rescueSource;

    void lifelineTab() {
        header("Engine 002 \u00B7 Digital Lifeline", "Authorized website rescue only: use this for sites you own or are allowed to restore.");
        final EditText[] dom = new EditText[1];
        body.addView(inputRow("Customer domain", "example.com", dom), top());
        TextView out = tv("", 16, 0xFFE5E7EB, false);
        body.addView(button("\uD83D\uDD0E Inspect Domain (live)", 0xFF1E3A5F, v -> {
            String d = UaiEosEngines.cleanDomain(dom[0].getText().toString());
            if (d.isEmpty()) { out.setText("Enter a domain first."); return; }
            out.setText("Inspecting " + d + "\u2026");
            work(() -> {
                List<String> a1 = UaiEosEngines.dns(d, "A"), aaaa = UaiEosEngines.dns(d, "AAAA"), cn = UaiEosEngines.dns(d, "CNAME"), ns = UaiEosEngines.dns(d, "NS"),
                        mx = UaiEosEngines.dns(d, "MX"), txt = UaiEosEngines.dns(d, "TXT");
                UaiEosEngines.SiteCheck ck = UaiEosEngines.checkSite(d);
                String reg = UaiEosEngines.rdapRegistrar(d);
                String fp = UaiEosEngines.fingerprint(ns, a1, cn, ck.headers);
                String wb = UaiEosEngines.wayback(d);
                StringBuilder sb = new StringBuilder("Inspection of ").append(d).append('\n');
                sb.append("Registrar: ").append(reg).append('\n');
                sb.append("Hosting fingerprint: ").append(fp).append('\n');
                sb.append("A: ").append(a1.isEmpty() ? "none" : String.join(", ", a1)).append('\n');
                sb.append("AAAA: ").append(aaaa.isEmpty() ? "none" : String.join(", ", aaaa)).append('\n');
                sb.append("CNAME: ").append(cn.isEmpty() ? "none" : String.join(", ", cn)).append('\n');
                sb.append("NS: ").append(ns.isEmpty() ? "none" : String.join(", ", ns)).append('\n');
                sb.append("MX: ").append(mx.isEmpty() ? "none" : String.join(", ", mx)).append('\n');
                sb.append("TXT: ").append(txt.isEmpty() ? "none" : txt.size() + " record(s)").append('\n');
                sb.append(ck.summary()).append('\n');
                boolean down = ck.httpsCode <= 0 || ck.httpsCode >= 500 || ck.httpsCode == 404 || a1.isEmpty();
                sb.append(down ? "Status: the site looks offline or unreachable.\n" : "Status: the site is responding.\n");
                sb.append("Wayback archive (authorized owner recovery only): ").append(wb);
                ui(() -> out.setText(sb.toString()));
            });
        }), top());
        body.addView(out, top());
        TextView imp = tv(rescueSource == null ? "No backup imported yet." : "Backup ready: " + rescueSource.getPath(), 16, 0xFFD1D5DB, false);
        body.addView(button("\uD83D\uDCE5 Import Authorized Backup (.html / .zip / folder path in Workspace)", 0xFF2563EB, v -> {
            final EditText[] p = new EditText[1];
            LinearLayout b = inputRow("Workspace path of the backup", "backup.zip", p);
            b.setPadding(dp(14), dp(10), dp(14), dp(10));
            new AlertDialog.Builder(a).setTitle("Import authorized backup").setView(b).setPositiveButton("Import", (d, w) -> work(() -> {
                try {
                    File src = UaiEosHub.prepareSource(ws, p[0].getText().toString(), "Rescued site", "");
                    if (!new File(src, "index.html").isFile()) { ui(() -> imp.setText("\u274C That backup has no index.html, so it can't be published as a site.")); return; }
                    List<File> fs = new ArrayList<>(); UaiEosEngines.walk(src, fs);
                    rescueSource = src;
                    ui(() -> imp.setText("\u2705 Backup validated: " + fs.size() + " file(s), index.html found."));
                } catch (Exception e) { ui(() -> imp.setText("\u274C " + e.getMessage())); }
            })).setNegativeButton("Cancel", null).show();
        }), top());
        body.addView(imp, top());
        body.addView(button("\uD83D\uDE80 Rescue & Deploy to Free Hosting (GitHub Pages)", 0xFF15803D, v -> {
            if (rescueSource == null) { imp.setText("Import an authorized backup first."); return; }
            deployFlow(rescueSource.getPath(), true, imp);
        }), top());
    }

    void switchboardTab() {
        getDomainSection();
        header("Engine 003 \u00B7 Domain Switchboard", "Move a website between hosts without breaking email. Four separate layers:");
        final EditText[] dom = new EditText[1];
        body.addView(inputRow("Domain", "example.com", dom), top());
        final LinearLayout cards = new LinearLayout(a);
        cards.setOrientation(LinearLayout.VERTICAL);
        final String[] dest = {"GitHub Pages"};
        final TextView destBtn = button("Destination: GitHub Pages (tap to change)", 0xFF1E3A5F, null);
        final String[] options = {"GitHub Pages", "Cloudflare Pages", "Netlify", "Vercel", "DigitalOcean", "Hostinger"};
        destBtn.setOnClickListener(v -> new AlertDialog.Builder(a).setItems(options, (d, w) -> { dest[0] = options[w]; destBtn.setText("Destination: " + dest[0] + " (tap to change)"); }).show());
        body.addView(destBtn, top());
        TextView out = tv("", 16, 0xFFE5E7EB, false);
        final UaiEosEngines.Layers[] last = new UaiEosEngines.Layers[1];
        final String[] lastDomain = {""};
        body.addView(button("\uD83D\uDD0E Read the 4 Layers (live)", 0xFF2563EB, v -> {
            String d = UaiEosEngines.cleanDomain(dom[0].getText().toString());
            if (d.isEmpty()) { out.setText("Enter a domain first."); return; }
            out.setText("Looking up " + d + "\u2026");
            work(() -> {
                UaiEosEngines.Layers l = UaiEosEngines.layers(d);
                last[0] = l; lastDomain[0] = d;
                ui(() -> {
                    cards.removeAllViews();
                    String[][] rows = {{"1. Domain Registrar", l.registrar}, {"2. DNS Nameservers", l.dnsNs}, {"3. Website Hosting (A / CNAME)", l.web}, {"4. Email Hosting (MX / SPF / DMARC)", l.email}};
                    for (String[] r : rows) { LinearLayout c = card(); c.addView(tv(r[0], 18, 0xFF38BDF8, true)); c.addView(tv(r[1], 16, Color.WHITE, false)); cards.addView(c, top()); }
                    cards.addView(tv(UaiEosEngines.emailWarning(l), 16, l.hasMx ? 0xFFFBBF24 : 0xFFA7F3D0, true), top());
                    out.setText("");
                });
            });
        }), top());
        body.addView(cards, top());
        body.addView(button("\uD83D\uDCCB Show Destination DNS Records & Save Backup / Rollback Record", 0xFF15803D, v -> {
            if (last[0] == null) { out.setText("Read the 4 layers first."); return; }
            work(() -> {
                String owner = "";
                try { owner = UaiEosHub.ghLogin(a); } catch (Exception ignored) { }
                String rec = UaiEosEngines.destinationRecords(dest[0], lastDomain[0], owner.isEmpty() ? "your-site" : owner.toLowerCase(Locale.ROOT));
                try {
                    File f = new File(hosting(), "migrations.json");
                    JSONArray arr = UaiEosHub.readArray(f);
                    arr.put(new JSONObject().put("domain", lastDomain[0]).put("destination", dest[0]).put("registrar", last[0].registrar).put("ns", last[0].dnsNs)
                            .put("web", last[0].web).put("email", last[0].email).put("mx", new JSONArray(last[0].mx)).put("planned_records", rec).put("saved", System.currentTimeMillis()));
                    UaiEosHub.write(f, arr);
                } catch (Exception ignored) { }
                ui(() -> out.setText(rec + "\n\n\u21A9\uFE0F Rollback plan: the current records were saved in studio/hosting/migrations.json. To undo, put back:\n"
                        + "NS: " + last[0].dnsNs + "\n" + last[0].web + "\n" + last[0].email));
            });
        }), top());
        body.addView(button("\u2705 Verify Live DNS & SSL", 0xFF1E3A5F, v -> {
            String d = UaiEosEngines.cleanDomain(dom[0].getText().toString());
            if (d.isEmpty()) { out.setText("Enter a domain first."); return; }
            out.setText("Verifying\u2026");
            work(() -> {
                List<String> a1 = UaiEosEngines.dns(d, "A"), cn = UaiEosEngines.dns(d, "CNAME"), mx = UaiEosEngines.dns(d, "MX");
                UaiEosEngines.SiteCheck ck = UaiEosEngines.checkSite(d);
                String msg = "A: " + a1 + "\nCNAME: " + cn + "\nMX: " + mx + "\n" + ck.summary();
                ui(() -> out.setText(msg));
            });
        }), top());
        body.addView(button("\u21A9\uFE0F Rollback Plan (saved records)", 0xFF7C3AED, v -> {
            JSONArray arr = UaiEosHub.readArray(new File(hosting(), "migrations.json"));
            if (arr.length() == 0) { out.setText("No migration records saved yet."); return; }
            StringBuilder sb = new StringBuilder("Saved pre-migration records (newest last):\n");
            for (int i = 0; i < arr.length(); i++) { JSONObject o = arr.optJSONObject(i); sb.append("\n").append(o.optString("domain")).append(" -> ").append(o.optString("destination"))
                    .append("\n  NS: ").append(o.optString("ns")).append("\n  ").append(o.optString("web")).append("\n  ").append(o.optString("email").replace("\n", "\n  ")).append('\n'); }
            out.setText(sb.toString());
        }), top());
        body.addView(out, top());
    }


    String pendingSlug = "";
    String pendingQuery = "";
    String pendingWire = "";
    LinearLayout domainResults;

    void getDomainSection() {
        header("\uD83C\uDF10 Get a Domain", "Check live if a name is free, use a free subdomain, or register at cost.");
        final EditText[] q = new EditText[1];
        body.addView(inputRow("Name or domain", "mybrand or mybrand.com", q), top());
        if (!pendingQuery.isEmpty()) { q[0].setText(pendingQuery); pendingQuery = ""; }
        domainResults = new LinearLayout(a);
        domainResults.setOrientation(LinearLayout.VERTICAL);
        body.addView(button("\uD83D\uDD0E Check Availability (live RDAP + DNS)", 0xFF15803D, v -> {
            String in = q[0].getText().toString();
            if (DomainGet.normalize(in).isEmpty()) { toast("Type a name first."); return; }
            runDomainCheck(in);
        }), top());
        body.addView(domainResults, top());
        body.addView(tv("1-Tap Auto-Wire DNS (Porkbun / Cloudflare)", 18, 0xFF38BDF8, true), top());
        final EditText[] wd = new EditText[1];
        body.addView(inputRow("Domain you own", "mybrand.com", wd), top());
        if (!pendingWire.isEmpty()) { wd[0].setText(pendingWire); pendingWire = ""; }
        final TextView wout = tv("Only adds A and www CNAME records for GitHub Pages. Existing MX / email records are never touched.", 16, 0xFFE5E7EB, false);
        body.addView(button("\uD83D\uDD17 Auto-Wire DNS to GitHub Pages", 0xFF7C3AED, v -> {
            String d = wd[0].getText().toString();
            if (DomainGet.normalize(d).isEmpty()) { toast("Type your domain first."); return; }
            wout.setText("Wiring DNS\u2026");
            work(() -> { String r = DomainGet.autoWire(a, d); ui(() -> wout.setText(r)); });
        }), top());
        body.addView(wout, top());
        body.addView(tv("Porkbun API keys (optional, for live prices and auto-wire)", 18, 0xFF38BDF8, true), top());
        final TextView kst = tv(DomainGet.porkbunReady(a) ? "Porkbun keys saved." : "No Porkbun keys saved. Get them at porkbun.com/account/api", 16, 0xFFE5E7EB, false);
        final EditText[] pk = new EditText[1], ps = new EditText[1];
        body.addView(inputRow("Porkbun API key", "pk1_...", pk), top());
        body.addView(inputRow("Porkbun secret key", "sk1_...", ps), top());
        body.addView(button("\uD83D\uDCBE Save & Test Porkbun Keys", 0xFF15803D, v -> {
            String k1 = pk[0].getText().toString().trim(), k2 = ps[0].getText().toString().trim();
            try {
                if (!k1.isEmpty()) SecureStore.get(a).edit().putString("porkbun_api_key", k1).apply();
                if (!k2.isEmpty()) SecureStore.get(a).edit().putString("porkbun_secret_key", k2).apply();
            } catch (Exception ex) { toast(ex.getMessage()); }
            pk[0].setText(""); ps[0].setText("");
            kst.setText("Testing Porkbun\u2026");
            work(() -> { String r = DomainGet.porkbunPing(a); ui(() -> kst.setText(r)); });
        }), top());
        body.addView(button("Open porkbun.com/account/api", 0xFF2563EB, v -> open("https://porkbun.com/account/api")), top());
        body.addView(kst, top());
        body.addView(tv("", 8, Color.WHITE, false), top());
    }

    void runDomainCheck(String in) {
        final LinearLayout box = domainResults;
        box.removeAllViews();
        box.addView(tv("Checking live registries\u2026", 17, Color.WHITE, true));
        final String slug = DomainGet.baseLabel(in);
        work(() -> {
            List<String> list = DomainGet.expand(in);
            List<DomainGet.Result> res = new ArrayList<>();
            boolean pb = DomainGet.porkbunReady(a);
            for (String d : list) {
                DomainGet.Result r = DomainGet.check(d);
                if (pb) r.porkbun = DomainGet.porkbunCheck(a, d);
                res.add(r);
            }
            String gh = "";
            try { gh = UaiEosHub.ghLogin(a); } catch (Exception ignored) { }
            final String user = gh.isEmpty() ? "<your-github-user>" : gh;
            ui(() -> showDomainResults(box, slug, user, res, pb));
        });
    }

    void showDomainResults(LinearLayout box, String slug, String user, List<DomainGet.Result> res, boolean pb) {
        box.removeAllViews();
        for (DomainGet.Result r : res) {
            LinearLayout c = card();
            int col = DomainGet.AVAILABLE.equals(r.status) ? 0xFF22C55E : DomainGet.TAKEN.equals(r.status) ? 0xFFEF4444 : 0xFFF59E0B;
            c.addView(tv(r.domain, 20, Color.WHITE, true));
            TextView badge = tv("  " + r.status + "  ", 18, 0xFF000000, true);
            GradientDrawable g = new GradientDrawable(); g.setColor(col); g.setCornerRadius(dp(8));
            badge.setBackground(g);
            c.addView(badge, top());
            c.addView(tv(r.detail, 15, 0xFFD1D5DB, false));
            if (!r.porkbun.isEmpty()) c.addView(tv(r.porkbun, 16, 0xFFA7F3D0, true));
            if (!DomainGet.TAKEN.equals(r.status)) {
                c.addView(tv("Register at cost:", 16, Color.WHITE, true), top());
                c.addView(button("Cloudflare Registrar (at-cost)", 0xFFF97316, v -> open("https://dash.cloudflare.com/?to=/:account/domains/register")), top());
                c.addView(button("Porkbun: " + r.domain, 0xFF2563EB, v -> open(DomainGet.registerLinks(r.domain))), top());
                c.addView(button("Namecheap: " + r.domain, 0xFF2563EB, v -> open("https://www.namecheap.com/domains/registration/results/?domain=" + UaiEosEngines.enc(r.domain))), top());
            }
            box.addView(c, top());
        }
        if (!pb) box.addView(tv("Save your Porkbun API key and secret key to see live registration and renewal prices here.", 15, 0xFFD1D5DB, false), top());
        LinearLayout f = card();
        f.addView(tv("\uD83C\uDD93 Free addresses for \"" + slug + "\"", 19, Color.WHITE, true));
        f.addView(tv("https://" + user + ".github.io/" + slug + "/", 17, 0xFFA7F3D0, true), top());
        final TextView hout = tv("", 16, 0xFFE5E7EB, false);
        f.addView(button("\uD83D\uDE80 Use Free GitHub Pages", 0xFF15803D, v -> { pendingSlug = slug; tab = "1 Hosting"; refresh.run(); deployFlow(null, false, hout); body.addView(hout, top()); }), top());
        f.addView(tv(slug + ".pages.dev  (Cloudflare Pages)\n" + slug + ".netlify.app  (Netlify)\n" + slug + ".vercel.app  (Vercel)", 16, 0xFFE5E7EB, false), top());
        f.addView(button("Cloudflare Pages", 0xFF1E3A5F, v -> open("https://dash.cloudflare.com/?to=/:account/pages")), top());
        f.addView(button("Netlify", 0xFF1E3A5F, v -> open("https://app.netlify.com/drop")), top());
        f.addView(button("Vercel", 0xFF1E3A5F, v -> open("https://vercel.com/new")), top());
        box.addView(f, top());
    }

    UaiEosEngines.Scan lastScan;
    File lastScanRoot;

    void dataTab() {
        header("Engine 004 \u00B7 Universal Data Architect", "INGEST \u2192 ANALYZE \u2192 STRUCTURE \u2192 PREVIEW \u2192 ORGANIZE \u2192 VALIDATE. Nothing is moved until you tap Organize.");
        final EditText[] p = new EditText[1];
        body.addView(inputRow("Workspace folder (empty = whole Workspace)", "", p), top());
        TextView out = tv("", 15, 0xFFE5E7EB, false);
        body.addView(button("\uD83D\uDD0D Scan & Preview Blueprint", 0xFF2563EB, v -> {
            out.setText("Scanning\u2026");
            work(() -> {
                File root = p[0].getText().toString().trim().isEmpty() ? ws : new File(ws, p[0].getText().toString().trim());
                if (!root.isDirectory()) { ui(() -> out.setText("Not a folder: " + root.getPath())); return; }
                UaiEosEngines.Scan s; try { s = UaiEosEngines.scan(root); } catch (Exception ex) { ui(() -> out.setText("Scan failed: " + ex.getMessage())); return; }
                lastScan = s; lastScanRoot = root;
                StringBuilder sb = new StringBuilder(UaiEosEngines.blueprint(root, s));
                for (Map.Entry<String, List<File>> e : s.duplicates.entrySet()) {
                    sb.append("Duplicates: ");
                    for (File f : e.getValue()) sb.append(f.getName()).append("  ");
                    sb.append('\n');
                }
                ui(() -> out.setText(sb.toString()));
            });
        }), top());
        body.addView(button("\uD83D\uDDC2\uFE0F Organize (copies into Organized/, keeps originals)", 0xFF15803D, v -> {
            if (lastScan == null) { out.setText("Scan first."); return; }
            work(() -> { try { String r = UaiEosEngines.organize(lastScanRoot, lastScan); ui(() -> out.setText(r)); } catch (Exception ex) { ui(() -> out.setText("Organize failed: " + ex.getMessage())); } });
        }), top());
        body.addView(out, top());
    }

    void nsonTab() {
        header("Engine 005 \u00B7 Nson Conversion Engine", "Detects the language and dependencies, then converts with your AI key.");
        final EditText[] code = new EditText[1];
        body.addView(inputRow("Paste code, or a Workspace file path", "code or file path", code), top());
        code[0].setSingleLine(false);
        code[0].setMinLines(4);
        final String[] target = {"Python"};
        final String[] langs = {"Java", "Kotlin", "Python", "JavaScript", "TypeScript", "C++", "C#", "HTML/CSS", "SQL"};
        TextView tb = button("Target: Python (tap to change)", 0xFF1E3A5F, null);
        tb.setOnClickListener(v -> new AlertDialog.Builder(a).setItems(langs, (d, w) -> { target[0] = langs[w]; tb.setText("Target: " + langs[w] + " (tap to change)"); }).show());
        body.addView(tb, top());
        TextView out = tv("", 15, 0xFFE5E7EB, false);
        body.addView(button("\uD83D\uDD01 Analyze & Convert", 0xFF15803D, v -> {
            String in = code[0].getText().toString();
            if (in.trim().isEmpty()) { out.setText("Paste code or a file path first."); return; }
            out.setText("Working\u2026");
            work(() -> {
                String name = "", src = in;
                File f = new File(ws, in.trim());
                if (!in.contains("\n") && f.isFile()) { try { name = f.getName(); src = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"); } catch (Exception ex) { ui(() -> out.setText("Could not read file: " + ex.getMessage())); return; } }
                String lang = UaiEosEngines.detectLanguage(name, src);
                List<String> deps = UaiEosEngines.dependencies(lang, src);
                String head = "Detected: " + lang + "\nDependencies: " + (deps.isEmpty() ? "none" : String.join(", ", deps)) + "\nTarget: " + target[0] + "\n";
                ui(() -> out.setText(head + "Converting with AI\u2026"));
                try {
                    String r = StoreAgent.complete(a, "You convert source code between languages. Output ONLY the converted code, no explanation, no markdown fences.",
                            "Convert this " + lang + " code to " + target[0] + ":\n\n" + src);
                    String fence = "\u0060\u0060\u0060";
                    String conv = r.trim();
                    if (conv.startsWith(fence)) { int nl = conv.indexOf('\n'); conv = nl > 0 ? conv.substring(nl + 1) : conv; }
                    if (conv.endsWith(fence)) conv = conv.substring(0, conv.length() - 3);
                    conv = conv.trim();
                    File d = new File(ws, "studio/nson"); d.mkdirs();
                    File o = new File(d, "converted-" + System.currentTimeMillis() + "." + UaiEosEngines.extensionFor(target[0]));
                    try (java.io.FileOutputStream fo = new java.io.FileOutputStream(o)) { fo.write(conv.getBytes("UTF-8")); }
                    final String shown = conv;
                    ui(() -> out.setText(head + "Saved: studio/nson/" + o.getName() + "\n\n" + shown));
                } catch (Exception e) { ui(() -> out.setText(head + "\u274C Conversion failed: " + e.getMessage())); }
            });
        }), top());
        body.addView(out, top());
    }

    File ecoFile() { File d = new File(ws, "studio/omni"); d.mkdirs(); return new File(d, "ecosystems.json"); }

    JSONArray ecosystems() {
        JSONArray a1 = UaiEosHub.readArray(ecoFile());
        if (a1.length() == 0) {
            try {
                for (String n : new String[]{"CallVarsAI", "NsonEngine", "Omni Weaver", "MemNonAIME"})
                    a1.put(new JSONObject().put("name", n).put("endpoint", "").put("read", true).put("write", false).put("automate", false).put("builtin", true));
                UaiEosHub.write(ecoFile(), a1);
            } catch (Exception ignored) { }
        }
        return a1;
    }

    void omniTab() {
        header("Engine 006 \u00B7 Omni Weaver", "Each ecosystem gets explicit Read / Write / Automate permissions. Nothing is unrestricted.");
        JSONArray eco = ecosystems();
        body.addView(button("\u2795 Register Ecosystem", 0xFF15803D, v -> {
            final EditText[] n = new EditText[1], e = new EditText[1];
            LinearLayout b = new LinearLayout(a); b.setOrientation(LinearLayout.VERTICAL); b.setBackgroundColor(0xFF000000); b.setPadding(dp(12), dp(8), dp(12), dp(8));
            b.addView(inputRow("Ecosystem name", "My service", n));
            b.addView(inputRow("Health endpoint URL (optional)", "https://...", e), top());
            new AlertDialog.Builder(a).setTitle("Register ecosystem").setView(b).setPositiveButton("Save", (d, w) -> work(() -> {
                try {
                    JSONArray arr = ecosystems();
                    arr.put(new JSONObject().put("name", n[0].getText().toString().trim()).put("endpoint", e[0].getText().toString().trim()).put("read", true).put("write", false).put("automate", false));
                    UaiEosHub.write(ecoFile(), arr);
                    ui(() -> { tab = "6 Omni Weaver"; refresh.run(); });
                } catch (Exception ex) { toast(ex.getMessage()); }
            })).setNegativeButton("Cancel", null).show();
        }), top());
        for (int i = 0; i < eco.length(); i++) {
            final int idx = i;
            JSONObject e = eco.optJSONObject(i);
            LinearLayout c = card();
            c.addView(tv(e.optString("name") + (e.optBoolean("builtin") ? "  (built-in)" : ""), 18, Color.WHITE, true));
            if (!e.optString("endpoint").isEmpty()) c.addView(tv(e.optString("endpoint"), 14, 0xFFD1D5DB, false));
            TextView st = tv("", 15, 0xFFA7F3D0, false);
            LinearLayout perms = new LinearLayout(a);
            for (String perm : new String[]{"read", "write", "automate"}) {
                android.widget.CheckBox cb = new android.widget.CheckBox(a);
                cb.setText(perm.substring(0, 1).toUpperCase(Locale.ROOT) + perm.substring(1));
                cb.setTextColor(Color.WHITE); cb.setTextSize(16);
                cb.setChecked(e.optBoolean(perm));
                cb.setOnCheckedChangeListener((bv, on) -> work(() -> {
                    try { JSONArray arr = ecosystems(); arr.getJSONObject(idx).put(perm, on); UaiEosHub.write(ecoFile(), arr); } catch (Exception ignored) { }
                }));
                perms.addView(cb);
            }
            c.addView(perms, top());
            String ep = e.optString("endpoint");
            boolean canRead = e.optBoolean("read");
            c.addView(button("\uD83E\uDE7A Health Ping", 0xFF1E3A5F, v -> {
                if (ep.isEmpty()) { st.setText("No endpoint URL registered for this ecosystem."); return; }
                if (!canRead) { st.setText("Read permission is off for this ecosystem, so it wasn't contacted."); return; }
                st.setText("Pinging\u2026");
                work(() -> { try { UaiEosEngines.Resp r = UaiEosEngines.http(ep, "GET", null, null, 12000); ui(() -> st.setText("HTTP " + r.code + " in " + r.ms + " ms")); } catch (Exception ex) { ui(() -> st.setText("Failed: " + ex.getMessage())); } });
            }), top());
            c.addView(st);
            body.addView(c, top());
        }
    }

    File vaultFile() { File d = new File(ws, "studio/knowledge"); d.mkdirs(); return new File(d, "vault.json"); }

    void knowledgeTab() { knowledgeTab(""); }

    void knowledgeTab(String query) {
        header("Engine 007 \u00B7 Memory & Knowledge Engine", "Your notes, blueprints, client records and specs, with permission tags.");
        body.addView(button("\u2795 Add Knowledge", 0xFF15803D, v -> {
            final EditText[] t = new EditText[1], bodyE = new EditText[1], tags = new EditText[1];
            LinearLayout b = new LinearLayout(a); b.setOrientation(LinearLayout.VERTICAL); b.setBackgroundColor(0xFF000000); b.setPadding(dp(12), dp(8), dp(12), dp(8));
            b.addView(inputRow("Title", "Title", t));
            b.addView(inputRow("Text", "Write or paste\u2026", bodyE), top());
            bodyE[0].setSingleLine(false); bodyE[0].setMinLines(3);
            b.addView(inputRow("Tags (comma separated)", "client, blueprint", tags), top());
            final String[] perm = {"Private"};
            TextView pb = button("Permission: Private (tap to change)", 0xFF1E3A5F, null);
            pb.setOnClickListener(vv -> { perm[0] = perm[0].equals("Private") ? "Ecosystem-Shared" : "Private"; pb.setText("Permission: " + perm[0] + " (tap to change)"); });
            b.addView(pb, top());
            ScrollView sv = new ScrollView(a); sv.addView(b);
            new AlertDialog.Builder(a).setTitle("Add knowledge").setView(sv).setPositiveButton("Save", (d, w) -> work(() -> {
                try {
                    JSONArray arr = UaiEosHub.readArray(vaultFile());
                    arr.put(new JSONObject().put("title", t[0].getText().toString()).put("text", bodyE[0].getText().toString()).put("tags", tags[0].getText().toString())
                            .put("permission", perm[0]).put("created", System.currentTimeMillis()));
                    UaiEosHub.write(vaultFile(), arr);
                    ui(() -> { body.removeAllViews(); knowledgeTab(""); });
                } catch (Exception ex) { toast(ex.getMessage()); }
            })).setNegativeButton("Cancel", null).show();
        }), top());
        final EditText[] q = new EditText[1];
        body.addView(inputRow("Search", "keyword", q), top());
        q[0].setText(query);
        body.addView(button("\uD83D\uDD0E Search", 0xFF2563EB, v -> { String s = q[0].getText().toString(); body.removeAllViews(); knowledgeTab(s); }), top());
        JSONArray arr = UaiEosHub.readArray(vaultFile());
        String ql = query.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (int i = arr.length() - 1; i >= 0; i--) {
            JSONObject o = arr.optJSONObject(i);
            String hay = (o.optString("title") + " " + o.optString("text") + " " + o.optString("tags")).toLowerCase(Locale.ROOT);
            if (!ql.isEmpty() && !hay.contains(ql)) continue;
            shown++;
            LinearLayout c = card();
            c.addView(tv(o.optString("title"), 18, Color.WHITE, true));
            c.addView(tv(o.optString("text"), 16, 0xFFE5E7EB, false));
            c.addView(tv("Tags: " + o.optString("tags") + " \u00B7 " + o.optString("permission", "Private"), 14, 0xFF7DD3FC, false));
            body.addView(c, top());
        }
        if (shown == 0) body.addView(tv(arr.length() == 0 ? "No knowledge saved yet." : "No matches.", 16, 0xFFD1D5DB, false), top());
        body.addView(button("\uD83D\uDCE4 Export JSON / Markdown", 0xFF7C3AED, v -> work(() -> {
            try {
                JSONArray all = UaiEosHub.readArray(vaultFile());
                UaiEosHub.write(new File(vaultFile().getParentFile(), "knowledge-export.json"), all);
                StringBuilder md = new StringBuilder("# Knowledge vault\n\n");
                for (int i = 0; i < all.length(); i++) { JSONObject o = all.getJSONObject(i); md.append("## ").append(o.optString("title")).append("\n\n").append(o.optString("text"))
                        .append("\n\nTags: ").append(o.optString("tags")).append(" \u00B7 ").append(o.optString("permission", "Private")).append("\n\n"); }
                try (java.io.FileOutputStream fo = new java.io.FileOutputStream(new File(vaultFile().getParentFile(), "knowledge-export.md"))) { fo.write(md.toString().getBytes("UTF-8")); }
                ui(() -> share(md.toString()));
                toast("Exported to studio/knowledge/knowledge-export.json and .md");
            } catch (Exception e) { toast(e.getMessage()); }
        })), top());
    }

    String fromTool(String action, String arg) {
        String act = action == null ? "" : action.toLowerCase(Locale.ROOT);
        if (act.contains("domain_check") || act.contains("get_domain") || act.contains("domain_dns_wire") || act.contains("wire")) {
            final boolean wire = act.contains("wire");
            final String q = arg == null ? "" : arg.trim();
            ui(() -> {
                if (wire) pendingWire = q; else pendingQuery = q;
                show("3 Switchboard");
                if (!wire && !q.isEmpty() && domainResults != null) runDomainCheck(q);
            });
            return wire ? "Opened Domain Switchboard > Get a Domain > Auto-Wire DNS." : "Opened Domain Switchboard > Get a Domain" + (q.isEmpty() ? "." : " and started a live availability check for " + q + ". Results appear on screen.");
        }
        // v4.9.32: Terminal, Kernel & Switch Server, Open & Tap-Through Browser, key getting (before the "switch" switchboard match).
        if (act.startsWith("terminal") || act.startsWith("kernel") || act.startsWith("command_prompt") || act.startsWith("command prompt") || act.startsWith("switch_server") || act.startsWith("switch server") || act.equals("shell")) {
            Features f = (a instanceof MainActivity) ? ((MainActivity) a).features : null;
            if (f == null) return "Terminal is not ready yet.";
            TerminalHubUi t = f.terminalHubUi();
            String cmd = "", sw = null;
            int c = action.indexOf(':');
            String tail = c >= 0 ? action.substring(c + 1).trim() : (arg == null ? "" : arg.trim());
            if (act.startsWith("terminal_run") || act.startsWith("terminal run") || act.startsWith("run")) cmd = tail;
            if (act.startsWith("switch")) sw = tail.isEmpty() ? null : tail;
            final String fcmd = cmd, fsw = sw;
            ui(() -> t.show(fsw, null));
            if (!fcmd.isEmpty()) {
                String out = t.runForAi(fcmd);
                return "Terminal (" + TerminalEngine.label(t.engine.active()) + ") ran: " + fcmd + "\n" + out;
            }
            if (fsw != null) return t.engine.switchTo(fsw) + ". Opened Terminal, Kernel & Server.";
            return "Opened Terminal, Kernel & Server. Active server: " + TerminalEngine.label(t.engine.active()) + ".";
        }
        if (act.startsWith("get_key") || act.startsWith("get key") || act.startsWith("api_key")) {
            int c = action.indexOf(':');
            final String svc = c >= 0 ? action.substring(c + 1).trim() : (arg == null ? "" : arg.trim());
            final String[] res = new String[1];
            ui(() -> { if (a instanceof MainActivity && ((MainActivity) a).features != null) res[0] = ((MainActivity) a).features.agentBrowser.getKey(svc); });
            try { Thread.sleep(300); } catch (Exception ignored) { }
            String[] p = ScreenIntents.portal(svc);
            return "Opened the " + (p != null ? p[0] : svc) + " API key page in the Open & Tap-Through Browser and started going to its API Keys section. If it asks for sign-in, the user signs in right there; then the user taps Capture & Save Key to CallVars (or copies the key) and it is saved to My Keys & Health.";
        }
        if (act.startsWith("browser") || act.startsWith("tap_through") || act.startsWith("tap through") || act.startsWith("tapthrough")) {
            int c = action.indexOf(':');
            String tail = c >= 0 ? action.substring(c + 1).trim() : "";
            if (tail.isEmpty() && arg != null && (act.startsWith("tap") )) tail = arg.trim();
            final String goal = tail;
            final boolean open = act.startsWith("browser_open") || (act.startsWith("browser") && !goal.isEmpty() && goal.matches("(?i)(https?://)?[a-z0-9-]+(\\.[a-z0-9-]+)+.*"));
            ui(() -> { if (a instanceof MainActivity && ((MainActivity) a).features != null) ((MainActivity) a).features.agentBrowser.showTapThrough(open ? goal : null); });
            if (!goal.isEmpty() && !open) {
                try { Thread.sleep(800); } catch (Exception ignored) { }
                if (a instanceof MainActivity && ((MainActivity) a).features != null) return "Tap-through result:\n" + ((MainActivity) a).features.agentBrowser.runTapThrough(goal);
            }
            return "Opened the Open & Tap-Through Browser" + (open ? " at " + goal : "") + ".";
        }
        // v4.9.33: EUV Lithography Hub
        if (act.contains("euv") || act.contains("lithograph") || act.contains("wafer_map") || act.contains("wafer map") || act.contains("high_na") || act.contains("high-na")) {
            final String tab = act.contains("machine") || act.contains("scanner") || act.contains("console") ? "machine" : act.contains("wafer") ? "wafer"
                    : (act.contains("research") || act.contains("arxiv") || act.contains("patent")) ? "research" : act.contains("export") || act.contains("sheet") ? "export" : "optics";
            ui(() -> { if (a instanceof MainActivity && ((MainActivity) a).features != null) ((MainActivity) a).features.euvHubUi().show(tab); else new EuvHubUi(a, ws).show(tab); });
            return "Opened the EUV Lithography Hub (" + tab + ").";
        }
        if (act.contains("trading") || act.contains("kalshi") || act.contains("betmgm") || act.contains("bet_mgm") || act.contains("odds")) {
            final String tab = Features.tradingHubTab(act.replace('_', ' '));
            ui(() -> { if (a instanceof MainActivity && ((MainActivity) a).features != null) ((MainActivity) a).features.tradingHubUi().show(tab); else new TradingHubUi(a).show(tab); });
            return "Opened Trading & Odds Hub (Kalshi + BetMGM).";
        }
        if (act.contains("pro_suite") || act.contains("pro suite") || act.matches(".*(docs|paystub|grant|astrolog|spacex|public_cam|protocol|drone).*")) {
            final String tab = Features.proSuiteTab(act.replace('_', ' '));
            ui(() -> { if (a instanceof MainActivity && ((MainActivity) a).features != null) ((MainActivity) a).features.proSuiteUi().show(tab); else new ProSuiteUi(a, ws).show(tab); });
            return "Opened Pro Suite (Docs, Grants, SpaceX & Lab).";
        }
        if (act.contains("media_machine") || act.contains("media machine") || act.contains("meme") || act.contains("creditless")) {
            final String tab = act.contains("meme") ? "meme" : (act.contains("creditless") || act.contains("video")) ? "video" : "shelf";
            ui(() -> { if (a instanceof MainActivity && ((MainActivity) a).features != null) ((MainActivity) a).features.mediaMachineUi().show(tab); else new MediaMachineUi(a, ws).show(tab); });
            return "Opened Media Machine & Meme Studio.";
        }
        if (act.startsWith("run_skill")) {
            String name = action.contains(":") ? action.substring(action.indexOf(':') + 1) : (arg == null ? "" : arg);
            try {
                SkillsEngine e = new SkillsEngine(ws); e.load();
                SkillsEngine.Skill sk = e.findByName(name);
                if (sk == null) return "No saved skill called \"" + name.trim() + "\". Open More > Skills, n8n & Dev Lab to see the saved skills.";
                e.logRun(sk, "chat tool");
                return "Follow this saved skill now, step by step, doing each step for real:\n" + SkillsEngine.runPrompt(sk);
            } catch (Exception ex) { return "Could not load skills: " + ex.getMessage(); }
        }
        if (act.contains("skill") || act.contains("n8n") || act.contains("dev_lab") || act.contains("dev lab") || act.contains("github_repo") || act.contains("key_gen") || act.contains("key gen")) {
            final String tab = act.contains("n8n") ? "n8n" : (act.contains("key_gen") || act.contains("key gen")) ? "keys" : act.contains("github_repo") ? "repos" : "skills";
            ui(() -> { if (a instanceof MainActivity && ((MainActivity) a).features != null) ((MainActivity) a).features.skillsDevUi().show(tab); else new SkillsDevUi(a, ws, null).show(tab); });
            return "Opened Skills, n8n & Dev Lab.";
        }
        if (act.contains("interview")) { ui(() -> new InterviewModeUi(a, ws).show()); return "Opened Interview Mode. Set up the client and questions before the call, then tap Start Interview."; }
        if (act.contains("orchestrat") || act.contains("general")) { ui(() -> show(TABS[8])); return "Opened UAI-EOS Hub > Autonomous General Orchestrator. Type a goal and tap Plan, Execute & Verify."; }
        if (act.contains("control") || act.contains("cluster") || act.contains("compute") || act.contains("infra")) { ui(() -> show("1 Hosting")); return "Opened UAI-EOS Hub > 001 Hosting & Compute > Compute & Infrastructure Control Plane."; }
        String t = TABS[0];
        if (act.contains("host")) t = "1 Hosting";
        else if (act.contains("rescue") || act.contains("lifeline")) t = "2 Digital Lifeline";
        else if (act.contains("switch") || act.contains("migrat") || act.contains("domain")) t = "3 Switchboard";
        else if (act.contains("data") || act.contains("organi")) t = "4 Data Architect";
        else if (act.contains("nson") || act.contains("convert") || act.contains("code")) t = "5 Nson Converter";
        else if (act.contains("omni") || act.contains("ecosystem")) t = "6 Omni Weaver";
        else if (act.contains("know") || act.contains("memory")) t = "7 Knowledge";
        final String ft = t;
        ui(() -> show(ft));
        if (arg != null && !arg.trim().isEmpty() && ft.equals("2 Digital Lifeline")) {
            String d = UaiEosEngines.cleanDomain(arg);
            List<String> a1 = UaiEosEngines.dns(d, "A"), ns = UaiEosEngines.dns(d, "NS");
            UaiEosEngines.SiteCheck ck = UaiEosEngines.checkSite(d);
            return "Opened Digital Lifeline. Live check of " + d + ": A " + a1 + ", NS " + ns + ". " + ck.summary().replace('\n', ' ');
        }
        return "Opened the UAI-EOS Hub on " + ft + ". Hosted sites: " + sites().length() + ".";
    }
}
