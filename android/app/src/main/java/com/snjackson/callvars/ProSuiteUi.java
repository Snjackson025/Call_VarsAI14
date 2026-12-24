package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v4.9.29 Pack 3: "Pro Suite (Docs, Grants, SpaceX & Lab)" - 7 tabs: Docs/Spreadsheets/Paystubs, Grants,
 * Astrology, SpaceX, Public Live Cams, Internet Protocols, Camera Drone Link. High-contrast, low-vision friendly.
 */
final class ProSuiteUi {
    final Activity a;
    final File ws;
    Dialog dialog;
    LinearLayout body;
    String tab = "docs";
    WebView printView;
    NetProtocolsLab.WebSocketClient wsClient;
    volatile boolean wsReading;

    ProSuiteUi(Activity a, File workspace) { this.a = a; this.ws = workspace; }

    int dp(int v) { return Ui.dp(a, v); }
    void ui(Runnable r) { a.runOnUiThread(r); }
    void toast(String s) { android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show(); }
    android.content.SharedPreferences prefs() { return SecureStore.get(a); }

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
    EditText number(String hint) {
        EditText e = input(hint, false);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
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
    TextView output() {
        TextView t = tv("", 16, Color.WHITE, false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF000000); g.setCornerRadius(dp(10)); g.setStroke(dp(1), 0xFF38BDF8);
        t.setBackground(g); t.setPadding(dp(10), dp(10), dp(10), dp(10));
        t.setVisibility(View.GONE);
        return t;
    }
    void setOut(TextView t, String s) { ui(() -> { if (t == null) return; t.setText(s); t.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE); }); }
    String val(EditText e) { return e == null ? "" : e.getText().toString().trim(); }
    String rel(File f) { return ws.toURI().relativize(f.toURI()).getPath(); }

    void copy(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            toast(label + " copied.");
        } catch (Exception e) { toast("Copy failed: " + e.getMessage()); }
    }
    void share(File f) {
        try { Backup.shareFile(a, f, ProDocs.mimeOf(f.getName()), "Share " + f.getName()); } catch (Exception e) { toast("Share failed: " + e.getMessage()); }
    }
    void openFile(File f) {
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".files", f);
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, ProDocs.mimeOf(f.getName())).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(Intent.createChooser(i, "Open " + f.getName()));
        } catch (Exception e) { toast("No app could open it. Use Share instead."); }
    }
    void openUrl(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("Could not open " + url); }
    }
    void printHtml(String job, String html) {
        try {
            WebView w = new WebView(a);
            printView = w;
            w.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView view, String url) {
                    try {
                        PrintManager pm = (PrintManager) a.getSystemService(Context.PRINT_SERVICE);
                        PrintDocumentAdapter ad = view.createPrintDocumentAdapter(job);
                        pm.print(job, ad, new PrintAttributes.Builder().build());
                    } catch (Exception e) { toast("Print failed: " + e.getMessage()); }
                }
            });
            w.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
        } catch (Exception e) { toast("Print failed: " + e.getMessage()); }
    }

    /** Adds "Saved: path" plus Open / Share buttons under an output view. */
    void fileButtons(LinearLayout parent, TextView after, File... files) {
        ui(() -> {
            int idx = parent.indexOfChild(after) + 1;
            for (File f : files) {
                if (f == null) continue;
                LinearLayout row = new LinearLayout(a);
                TextView o = button("\uD83D\uDCC2 Open " + f.getName(), 0xFF1E3A8A, v -> openFile(f));
                TextView s = button("\uD83D\uDCE4 Share", 0xFF3A3A3C, v -> share(f));
                row.addView(o, new LinearLayout.LayoutParams(0, -2, 2f));
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -2, 1f); sp.leftMargin = dp(6);
                row.addView(s, sp);
                parent.addView(row, Math.min(idx++, parent.getChildCount()), top());
            }
        });
    }

    // ---------------- screen ----------------
    void show() { show("docs"); }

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
            TextView title = tv("\uD83E\uDDF0 Pro Suite", 20, Color.WHITE, true);
            title.setPadding(dp(12), 0, 0, 0);
            topBar.addView(title);
            page.addView(topBar);
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            LinearLayout tabs = new LinearLayout(a);
            String[][] ts = {{"docs", "\uD83D\uDCC4 Docs & Paystubs"}, {"grants", "\uD83C\uDFDB\uFE0F Grants"}, {"astro", "\u2728 Astrology"},
                    {"spacex", "\uD83D\uDE80 SpaceX"}, {"cams", "\uD83D\uDCF9 Public Cams"}, {"net", "\uD83C\uDF10 Protocols"}, {"drone", "\uD83D\uDEF8 Drone Link"}};
            for (String[] t : ts) {
                final String id = t[0];
                TextView b = button(t[1], 0xFF1E3A8A, v -> render(id));
                b.setTextSize(17);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMargins(dp(3), dp(6), dp(3), 0);
                tabs.addView(b, lp);
            }
            hs.addView(tabs);
            page.addView(hs);
            ScrollView sv = new ScrollView(a);
            body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(0, dp(6), 0, dp(30));
            sv.addView(body);
            page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
            d.setContentView(Ui.safe(page));
            ElevenKeyUi.keyboardFriendly(d.getWindow());
            d.setOnDismissListener(x -> closeWs());
            d.show();
        }
        render(which);
    }

    void render(String which) {
        tab = which;
        body.removeAllViews();
        switch (which) {
            case "grants": renderGrants(); break;
            case "astro": renderAstro(); break;
            case "spacex": renderSpaceX(); break;
            case "cams": renderCams(); break;
            case "net": renderNet(); break;
            case "drone": renderDrone(); break;
            default: renderDocs();
        }
    }

    // ---------------- 1. Docs, Spreadsheets & Paystubs ----------------
    void renderDocs() {
        body.addView(tv("\uD83D\uDCC4 Docs, Spreadsheets & Paystubs", 21, Color.WHITE, true), top());
        body.addView(tv("Makes real Word (.docx), Excel (.xlsx), CSV and paystub files on this phone, saved in Workspace > docs. Free, works offline.", 16, 0xFFD1D5DB, false));

        LinearLayout c = card();
        c.addView(tv("Word document (.docx)", 19, 0xFF7DD3FC, true));
        EditText dTitle = input("Document title", false), dName = input("File name (optional)", false), dText = input("# Heading\nParagraph text...\n- bullet", true);
        dText.setMinLines(6);
        c.addView(labeled("Title", dTitle), top());
        c.addView(labeled("File name", dName), top());
        c.addView(labeled("Text (start a line with # or ## for headings, - for bullets)", dText), top());
        TextView dOut = output();
        c.addView(button("\uD83D\uDCC4 Create Word Document", 0xFF15803D, v -> {
            try {
                if (val(dTitle).isEmpty() && val(dText).isEmpty()) { toast("Type a title or some text first."); return; }
                File f = ProDocs.saveDocx(ws, "docs", val(dName), val(dTitle), dText.getText().toString());
                setOut(dOut, "Saved Workspace " + rel(f) + " (" + f.length() + " bytes).");
                fileButtons(c, dOut, f);
            } catch (Exception e) { setOut(dOut, "Could not create the document: " + e.getMessage()); }
        }), top());
        c.addView(dOut, top());
        body.addView(c, top());

        LinearLayout s = card();
        s.addView(tv("Spreadsheet (.xlsx & .csv)", 19, 0xFF7DD3FC, true));
        EditText sName = input("Spreadsheet name", false);
        EditText sText = input("Name, Hours, Rate\nAlex, 40, 18.50\nSam, 36, 20", true);
        sText.setMinLines(6);
        s.addView(labeled("Name", sName), top());
        s.addView(labeled("Rows (commas, tabs, or | between columns; first row = headers)", sText), top());
        TextView sOut = output();
        LinearLayout row = new LinearLayout(a);
        TextView bx = button("\uD83D\uDCCA Make .xlsx", 0xFF15803D, v -> makeSheet(sName, sText, sOut, s, false));
        TextView bc = button("\uD83D\uDCC4 Make .csv", 0xFF1E3A8A, v -> makeSheet(sName, sText, sOut, s, true));
        row.addView(bx, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1f); rp.leftMargin = dp(6);
        row.addView(bc, rp);
        s.addView(row, top());
        s.addView(sOut, top());
        body.addView(s, top());

        renderPaystub();
    }

    void makeSheet(EditText name, EditText text, TextView out, LinearLayout parent, boolean csv) {
        try {
            List<List<String>> rows = ProDocs.parseTable(text.getText().toString());
            if (rows.isEmpty()) { toast("Type at least one row first."); return; }
            String n = val(name).isEmpty() ? "spreadsheet" : val(name);
            File f = csv ? ProDocs.saveCsv(ws, n, rows) : ProDocs.saveXlsx(ws, n, rows);
            int cols = 0; for (List<String> r : rows) cols = Math.max(cols, r.size());
            setOut(out, "Saved Workspace " + rel(f) + " (" + rows.size() + " rows, " + cols + " columns, " + f.length() + " bytes).");
            fileButtons(parent, out, f);
        } catch (Exception e) { setOut(out, "Could not create the spreadsheet: " + e.getMessage()); }
    }

    void renderPaystub() {
        LinearLayout p = card();
        p.addView(tv("\uD83D\uDCB5 Paystub Generator", 19, 0xFF7DD3FC, true));
        p.addView(tv("Enter pay details. Deductions can be dollars (25) or a percent of gross (10%). FICA can be calculated automatically (Social Security 6.2% + Medicare 1.45%).", 15, 0xFFD1D5DB, false));
        EditText emp = input("Employee name", false), empr = input("Employer name", false);
        EditText ps = input("Start date, e.g. 2026-12-01", false), pe = input("End date, e.g. 2026-12-15", false), pd = input("Pay date", false);
        p.addView(labeled("Employee", emp), top());
        p.addView(labeled("Employer", empr), top());
        p.addView(labeled("Pay period start", ps), top());
        p.addView(labeled("Pay period end", pe), top());
        p.addView(labeled("Pay date", pd), top());
        CheckBox salaried = check("Salaried (use salary per pay period instead of hourly)", false);
        p.addView(salaried, top());
        EditText rate = number("Hourly rate"), reg = number("Regular hours"), ot = number("Overtime hours"), mult = number("1.5");
        EditText salary = number("Salary for this pay period");
        p.addView(labeled("Hourly rate ($)", rate), top());
        p.addView(labeled("Regular hours", reg), top());
        p.addView(labeled("Overtime hours", ot), top());
        p.addView(labeled("Overtime multiplier", mult), top());
        p.addView(labeled("Salary per pay period ($)", salary), top());
        EditText fed = input("e.g. 120 or 10%", false), st = input("e.g. 40 or 4%", false), fica = input("e.g. 76.50", false), oth = input("e.g. 15", false);
        CheckBox ficaAuto = check("Calculate FICA automatically (7.65%)", true);
        p.addView(labeled("Federal income tax withheld", fed), top());
        p.addView(labeled("State income tax withheld", st), top());
        p.addView(ficaAuto, top());
        p.addView(labeled("FICA (only if not automatic)", fica), top());
        p.addView(labeled("Other deductions", oth), top());
        EditText ytdG = number("0"), ytdD = number("0");
        p.addView(labeled("YTD gross BEFORE this paycheck ($)", ytdG), top());
        p.addView(labeled("YTD deductions BEFORE this paycheck ($)", ytdD), top());
        TextView out = output();
        p.addView(button("\uD83E\uDDFE Calculate & Create Paystub", 0xFF15803D, v -> {
            try {
                ProDocs.PayInput in = new ProDocs.PayInput();
                in.employee = val(emp); in.employer = val(empr); in.periodStart = val(ps); in.periodEnd = val(pe); in.payDate = val(pd);
                in.salaried = salaried.isChecked();
                in.hourlyRate = ProDocs.money(val(rate)); in.regularHours = ProDocs.money(val(reg)); in.overtimeHours = ProDocs.money(val(ot));
                in.overtimeMultiplier = val(mult).isEmpty() ? 1.5 : ProDocs.money(val(mult));
                in.salaryPerPeriod = ProDocs.money(val(salary));
                in.federal = val(fed); in.state = val(st); in.other = val(oth);
                in.ficaAuto = ficaAuto.isChecked(); in.ficaManual = val(fica);
                in.ytdGrossBefore = ProDocs.money(val(ytdG)); in.ytdDeductionsBefore = ProDocs.money(val(ytdD));
                if (in.employee.isEmpty()) { toast("Enter the employee name."); return; }
                ProDocs.PayResult r = ProDocs.calcPay(in);
                File[] f = ProDocs.savePaystub(ws, in, r);
                setOut(out, ProDocs.paystubSummary(r) + "\n\nSaved Workspace " + rel(f[0]) + "\nSaved Workspace " + rel(f[1]));
                fileButtons(p, out, f[0], f[1]);
                final String html = ProDocs.paystubHtml(in, r);
                ui(() -> p.addView(button("\uD83D\uDDA8\uFE0F Print / Save PDF", 0xFF1E3A8A, x -> printHtml("Paystub " + in.employee, html)), p.indexOfChild(out), top()));
            } catch (Exception e) { setOut(out, "Could not create the paystub: " + e.getMessage()); }
        }), top());
        p.addView(out, top());
        body.addView(p, top());
    }

    // ---------------- 2. Grants ----------------
    List<GrantLab.Grant> grants = new ArrayList<>();
    int grantPick = -1;

    void renderGrants() {
        body.addView(tv("\uD83C\uDFDB\uFE0F Grant Finder & Application Writer", 21, Color.WHITE, true), top());
        body.addView(tv("Searches live Grants.gov opportunities (free public API, no key). Then drafts a full application package as Word + text.", 16, 0xFFD1D5DB, false));
        EditText kw = input("e.g. youth education, small business, housing", false);
        body.addView(labeled("Keyword", kw), top());
        TextView out = output();
        LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
        body.addView(button("\uD83D\uDD0E Search Grants.gov", 0xFF15803D, v -> {
            String k = val(kw);
            if (k.isEmpty()) { toast("Type a keyword."); return; }
            setOut(out, "Searching Grants.gov for \"" + k + "\"...");
            list.removeAllViews();
            new Thread(() -> {
                try {
                    String json = GrantLab.search(k);
                    grants = GrantLab.parseSearch(json);
                    grantPick = -1;
                    setOut(out, GrantLab.describe(grants, GrantLab.hitCount(json)));
                    ui(() -> {
                        for (int i = 0; i < grants.size(); i++) {
                            final int idx = i;
                            GrantLab.Grant g = grants.get(i);
                            LinearLayout row = new LinearLayout(a);
                            row.addView(button("\u270D\uFE0F Use #" + (i + 1), 0xFF1E3A8A, x -> { grantPick = idx; toast("Selected: " + g.title); }), new LinearLayout.LayoutParams(0, -2, 1f));
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.leftMargin = dp(6);
                            row.addView(button("\uD83D\uDD17 Open #" + (i + 1), 0xFF3A3A3C, x -> openUrl(g.link())), lp);
                            list.addView(row, top());
                        }
                    });
                } catch (Exception e) { setOut(out, "Grants.gov search failed: " + e.getMessage()); }
            }, "grants-search").start();
        }), top());
        body.addView(out, top());
        body.addView(list);

        LinearLayout d = card();
        d.addView(tv("Draft Application Package", 19, 0xFF7DD3FC, true));
        EditText org = input("Organization name", false), sum = input("What the project does, who it helps, where", true), bud = input("e.g. $50,000", false);
        d.addView(labeled("Organization", org), top());
        d.addView(labeled("Project summary", sum), top());
        d.addView(labeled("Requested budget", bud), top());
        TextView dOut = output();
        d.addView(button("\uD83D\uDCDD Draft Application (.docx + .txt)", 0xFF15803D, v -> {
            if (val(org).isEmpty() || val(sum).isEmpty()) { toast("Enter the organization and project summary."); return; }
            GrantLab.Grant g = grantPick >= 0 && grantPick < grants.size() ? grants.get(grantPick) : null;
            String gt = g == null ? "" : g.title, ga = g == null ? "" : g.agency;
            setOut(dOut, "Drafting the application" + (g == null ? "" : " for \"" + gt + "\"") + "...");
            new Thread(() -> {
                String text; String how;
                try {
                    text = StoreAgent.complete(a, GrantLab.draftSystem(), GrantLab.draftPrompt(val(org), gt, ga, sum.getText().toString(), val(bud)));
                    if (text == null || text.trim().length() < 200) throw new Exception("empty AI reply");
                    how = "Drafted with your connected AI model.";
                } catch (Exception e) {
                    text = GrantLab.offlineTemplate(val(org), gt, ga, sum.getText().toString(), val(bud));
                    how = "No AI draft available (" + e.getMessage() + "). Used the structured offline template with placeholders to fill in.";
                }
                try {
                    File[] f = GrantLab.saveDraft(ws, val(org), gt, text);
                    setOut(dOut, how + "\n\nSaved Workspace " + rel(f[0]) + "\nSaved Workspace " + rel(f[1]) + "\n\n" + text);
                    fileButtons(d, dOut, f[0], f[1]);
                } catch (Exception e) { setOut(dOut, "Could not save the draft: " + e.getMessage()); }
            }, "grant-draft").start();
        }), top());
        d.addView(button("\uD83C\uDF10 Open Grants.gov Portal", 0xFF1E3A8A, v -> openUrl(grantPick >= 0 && grantPick < grants.size() ? grants.get(grantPick).link() : GrantLab.PORTAL)), top());
        d.addView(tv("Government portals require you to sign in and press submit yourself. CallVars prepares the package; nothing is submitted automatically.", 15, 0xFFFDE68A, false), top());
        d.addView(dOut, top());
        body.addView(d, top());
    }

    // ---------------- 3. Astrology ----------------
    void renderAstro() {
        body.addView(tv("\u2728 Full Astrology Reader", 21, Color.WHITE, true), top());
        body.addView(tv("Computes a real natal chart on this phone: Sun, Moon, Mercury, Venus, Mars, Jupiter, Saturn, Rising sign, houses, aspects, and today's transits.", 16, 0xFFD1D5DB, false));
        EditText date = input("1990-07-15 or 07/15/1990", false), time = input("14:30 or 2:30 PM (blank = noon)", false);
        EditText lat = number("Latitude, e.g. 33.749"), lon = number("Longitude east, e.g. -84.388"), tz = number("UTC offset, e.g. -5 (use -4 for daylight saving)");
        body.addView(labeled("Birth date", date), top());
        body.addView(labeled("Birth time (local)", time), top());
        String[] names = new String[AstrologyEngine.CITIES.length];
        for (int i = 0; i < names.length; i++) names[i] = (String) AstrologyEngine.CITIES[i][0];
        body.addView(button("\uD83C\uDFD9\uFE0F Quick City Preset", 0xFF1E3A8A, v -> new AlertDialog.Builder(a).setTitle("Birth city").setItems(names, (dd, w) -> {
            Object[] c = AstrologyEngine.CITIES[w];
            lat.setText(String.valueOf(c[1])); lon.setText(String.valueOf(c[2])); tz.setText(String.valueOf(c[3]));
            toast(c[0] + ": standard offset UTC" + c[3] + ". If born in daylight saving time, add 1.");
        }).setNegativeButton("Cancel", null).show()), top());
        body.addView(labeled("Latitude", lat), top());
        body.addView(labeled("Longitude (east positive, west negative)", lon), top());
        body.addView(labeled("Time zone UTC offset at birth", tz), top());
        CheckBox ai = check("Also write an AI reading (uses your connected AI model)", false);
        body.addView(ai, top());
        TextView out = output();
        body.addView(button("\u2728 Calculate Chart & Reading", 0xFF15803D, v -> {
            try {
                double la = Double.parseDouble(val(lat)), lo = Double.parseDouble(val(lon)), off = val(tz).isEmpty() ? 0 : Double.parseDouble(val(tz));
                AstrologyEngine.Chart c = AstrologyEngine.compute(val(date), val(time), la, lo, off, System.currentTimeMillis());
                String text = AstrologyEngine.reading(c);
                setOut(out, text);
                try {
                    File dir = new File(ws, "astrology"); dir.mkdirs();
                    File f = ProDocs.unique(dir, "natal-chart-" + ProDocs.slug(val(date)), ".txt");
                    Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
                    fileButtons(body, out, f);
                } catch (Exception ignored) { }
                if (ai.isChecked()) new Thread(() -> {
                    try { String s = StoreAgent.complete(a, "You are a thoughtful astrology reader.", AstrologyEngine.synthesisPrompt(c)); setOut(out, text + "\n\nAI READING\n" + s); }
                    catch (Exception e) { setOut(out, text + "\n\nAI reading unavailable: " + e.getMessage()); }
                }, "astro-ai").start();
            } catch (Exception e) { setOut(out, "Could not calculate the chart: " + e.getMessage()); }
        }), top());
        body.addView(out, top());
    }

    // ---------------- 4. SpaceX ----------------
    void renderSpaceX() {
        body.addView(tv("\uD83D\uDE80 SpaceX Public Data Hub", 21, Color.WHITE, true), top());
        body.addView(tv(SpaceXLab.NOTE, 16, 0xFFFDE68A, false));
        TextView out = output();
        String[][] ks = {{"latest", "\uD83D\uDE80 Latest Launch"}, {"upcoming", "\uD83D\uDCC5 Upcoming Launches"}, {"rockets", "\uD83D\uDEE1\uFE0F Rockets"}};
        for (String[] k : ks) body.addView(button(k[1], 0xFF15803D, v -> {
            setOut(out, "Loading live SpaceX data...");
            new Thread(() -> setOut(out, SpaceXLab.load(k[0])), "spacex").start();
        }), top());
        body.addView(out, top());
    }

    // ---------------- 5. Public cams ----------------
    ImageView camImage;
    TextView camStatus;
    volatile boolean camLive;
    String camUrl = "";

    void renderCams() {
        camLive = false;
        body.addView(tv("\uD83D\uDCF9 Public Live Cams", 21, Color.WHITE, true), top());
        body.addView(tv(PublicCamsLab.NOTE, 16, 0xFFFDE68A, false));
        LinearLayout w = card();
        w.addView(tv("Windy public webcams", 19, 0xFF7DD3FC, true));
        String saved = prefs().getString("windy_api_key", "");
        EditText key = input(saved.isEmpty() ? "Windy Webcams API key (optional)" : "saved (paste to replace)", false);
        EditText place = input("City or place, e.g. Atlanta", false);
        w.addView(labeled("Windy Webcams API key (free at api.windy.com)", key), top());
        w.addView(labeled("Location", place), top());
        TextView wOut = output();
        LinearLayout wList = new LinearLayout(a); wList.setOrientation(LinearLayout.VERTICAL);
        w.addView(button("\uD83D\uDD0E Find Public Webcams", 0xFF15803D, v -> {
            if (!val(key).isEmpty()) prefs().edit().putString("windy_api_key", val(key)).apply();
            String k = prefs().getString("windy_api_key", "");
            String p = val(place);
            if (p.isEmpty()) { toast("Type a city or place."); return; }
            setOut(wOut, "Searching public webcams near " + p + "...");
            wList.removeAllViews();
            new Thread(() -> {
                try {
                    String[] res = new String[1];
                    List<PublicCamsLab.Cam> cams = PublicCamsLab.searchWindy(k, p, res);
                    StringBuilder sb = new StringBuilder("Near " + res[0] + ": " + cams.size() + " public webcams\n");
                    for (int i = 0; i < cams.size(); i++) sb.append("\n").append(i + 1).append(". ").append(cams.get(i).title).append(cams.get(i).place.isEmpty() ? "" : " - " + cams.get(i).place).append(cams.get(i).status.isEmpty() ? "" : " (" + cams.get(i).status + ")");
                    setOut(wOut, sb.toString());
                    ui(() -> {
                        for (PublicCamsLab.Cam c : cams) {
                            LinearLayout row = new LinearLayout(a);
                            if (!c.image.isEmpty()) row.addView(button("\uD83D\uDDBC\uFE0F View", 0xFF1E3A8A, x -> showCam(c.image, c.title)), new LinearLayout.LayoutParams(0, -2, 1f));
                            String link = !c.player.isEmpty() ? c.player : c.page;
                            if (!link.isEmpty()) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.leftMargin = dp(6); row.addView(button("\u25B6 Live Page", 0xFF3A3A3C, x -> openUrl(link)), lp); }
                            wList.addView(tv(c.title, 16, Color.WHITE, true), top());
                            wList.addView(row, top());
                        }
                    });
                } catch (Exception e) { setOut(wOut, "Webcam search failed: " + e.getMessage()); }
            }, "windy").start();
        }), top());
        w.addView(wOut, top());
        w.addView(wList);
        body.addView(w, top());

        LinearLayout u = card();
        u.addView(tv("My public camera URLs", 19, 0xFF7DD3FC, true));
        EditText cn = input("Camera name, e.g. Downtown traffic cam", false), cu = input("https://... .jpg / .m3u8 / mjpeg", false);
        u.addView(labeled("Name", cn), top());
        u.addView(labeled("Public camera URL", cu), top());
        u.addView(button("\u2795 Add Public Camera", 0xFF1E3A8A, v -> {
            try { PublicCamsLab.add(ws, val(cn), val(cu)); render("cams"); } catch (Exception e) { toast(e.getMessage()); }
        }), top());
        JSONArray arr = PublicCamsLab.load(ws);
        for (int i = 0; i < arr.length(); i++) {
            final int idx = i;
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url");
            u.addView(tv((i + 1) + ". " + o.optString("name") + "\n" + o.optString("kind") + "  " + url, 16, Color.WHITE, false), top());
            LinearLayout row = new LinearLayout(a);
            row.addView(button("\uD83D\uDC41\uFE0F View", 0xFF15803D, x -> {
                if (url.toLowerCase(Locale.ROOT).contains(".m3u8")) openUrl(url); else showCam(url, o.optString("name"));
            }), new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.leftMargin = dp(6);
            row.addView(button("\uD83D\uDDD1\uFE0F Remove", 0xFFB91C1C, x -> { try { PublicCamsLab.remove(ws, idx); render("cams"); } catch (Exception e) { toast(e.getMessage()); } }), lp);
            u.addView(row, top());
        }
        body.addView(u, top());
        camImage = new ImageView(a);
        camImage.setAdjustViewBounds(true);
        camImage.setVisibility(View.GONE);
        camStatus = output();
        body.addView(camStatus, top());
        body.addView(camImage, top());
    }

    void showCam(String url, String title) {
        camLive = false;
        camUrl = url;
        setOut(camStatus, "Loading " + title + "...");
        camLive = true;
        new Thread(() -> {
            while (camLive && url.equals(camUrl) && dialog != null && dialog.isShowing()) {
                try {
                    byte[] b = PublicCamsLab.snapshot(url);
                    Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length);
                    if (bm == null) { camLive = false; setOut(camStatus, title + ": this link is not a snapshot image. Opening it in the browser."); ui(() -> openUrl(url)); return; }
                    ui(() -> { camImage.setImageBitmap(bm); camImage.setVisibility(View.VISIBLE); });
                    setOut(camStatus, title + " - updated " + new java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(new java.util.Date()) + " (refreshes every 5 s)");
                } catch (Exception e) { setOut(camStatus, title + ": " + e.getMessage()); }
                try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
            }
        }, "public-cam").start();
    }

    // ---------------- 6. Protocols ----------------
    TextView wsLog;

    void renderNet() {
        body.addView(tv("\uD83C\uDF10 Internet Protocols Toolkit", 21, Color.WHITE, true), top());
        body.addView(tv("Real network checks from this phone: HTTP/HTTPS, DNS-over-HTTPS, RDAP/WHOIS, WebSocket, TLS certificates and TCP ports.", 16, 0xFFD1D5DB, false));

        LinearLayout h = card();
        h.addView(tv("HTTP/HTTPS Inspector", 19, 0xFF7DD3FC, true));
        EditText hu = input("https://example.com", false);
        h.addView(hu, top());
        TextView hOut = output();
        h.addView(button("\uD83D\uDD0E Inspect", 0xFF15803D, v -> run(hOut, "Requesting...", () -> NetProtocolsLab.httpInspect(val(hu)))), top());
        h.addView(hOut, top());
        body.addView(h, top());

        LinearLayout d = card();
        d.addView(tv("DNS-over-HTTPS & RDAP / WHOIS", 19, 0xFF7DD3FC, true));
        EditText dom = input("example.com", false);
        d.addView(dom, top());
        TextView dOut = output();
        d.addView(button("\uD83C\uDF10 DNS Lookup (A, AAAA, MX, TXT, NS, CNAME)", 0xFF15803D, v -> run(dOut, "Looking up DNS...", () -> NetProtocolsLab.dohAll(val(dom)))), top());
        d.addView(button("\uD83D\uDCC4 RDAP / WHOIS Lookup", 0xFF1E3A8A, v -> run(dOut, "Looking up RDAP...", () -> NetProtocolsLab.rdap(val(dom)))), top());
        d.addView(dOut, top());
        body.addView(d, top());

        LinearLayout w = card();
        w.addView(tv("WebSocket Tester", 19, 0xFF7DD3FC, true));
        EditText wu = input("wss://echo.websocket.org", false), wm = input("Message to send", false);
        w.addView(labeled("WebSocket URL", wu), top());
        wsLog = output();
        w.addView(button("\uD83D\uDD0C Connect", 0xFF15803D, v -> {
            closeWs();
            setOut(wsLog, "Connecting to " + val(wu) + "...");
            new Thread(() -> {
                try {
                    NetProtocolsLab.WebSocketClient c = new NetProtocolsLab.WebSocketClient();
                    String hs = c.connect(val(wu), 15000);
                    wsClient = c;
                    appendWs("Connected: " + hs.split("\n")[0]);
                    wsReading = true;
                    while (wsReading && c.isOpen()) {
                        String m = c.readMessage();
                        if (m == null) continue;
                        appendWs("< " + m);
                        if (m.startsWith("[server closed") || m.startsWith("[connection closed")) break;
                    }
                } catch (Exception e) { appendWs("WebSocket failed: " + e.getMessage()); }
            }, "ws-test").start();
        }), top());
        w.addView(labeled("Message", wm), top());
        w.addView(button("\u27A1\uFE0F Send Message", 0xFF1E3A8A, v -> {
            NetProtocolsLab.WebSocketClient c = wsClient;
            if (c == null || !c.isOpen()) { toast("Connect first."); return; }
            String m = wm.getText().toString();
            new Thread(() -> { try { c.sendText(m); appendWs("> " + m); } catch (Exception e) { appendWs("Send failed: " + e.getMessage()); } }).start();
        }), top());
        w.addView(button("\u23F9 Disconnect", 0xFF3A3A3C, v -> { closeWs(); appendWs("Disconnected."); }), top());
        w.addView(wsLog, top());
        body.addView(w, top());

        LinearLayout t = card();
        t.addView(tv("TLS/SSL Certificate & TCP Port Check", 19, 0xFF7DD3FC, true));
        EditText th = input("example.com", false), tp = number("443");
        t.addView(labeled("Host", th), top());
        t.addView(labeled("Port", tp), top());
        TextView tOut = output();
        t.addView(button("\uD83D\uDD12 Check TLS Certificate", 0xFF15803D, v -> run(tOut, "Checking certificate...", () -> NetProtocolsLab.tlsCert(val(th), val(tp).isEmpty() ? 443 : Integer.parseInt(val(tp))))), top());
        t.addView(button("\uD83D\uDD0C Check TCP Port", 0xFF1E3A8A, v -> run(tOut, "Checking port...", () -> NetProtocolsLab.tcpCheck(val(th), val(tp).isEmpty() ? 443 : Integer.parseInt(val(tp))))), top());
        t.addView(button("\uD83D\uDCCB Check Common Ports", 0xFF3A3A3C, v -> run(tOut, "Checking common ports...", () -> NetProtocolsLab.commonPorts(val(th)))), top());
        t.addView(tOut, top());
        body.addView(t, top());
    }

    interface Job { String run() throws Exception; }

    void run(TextView out, String busy, Job j) {
        setOut(out, busy);
        new Thread(() -> { try { setOut(out, j.run()); } catch (Exception e) { setOut(out, "Failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); } }).start();
    }

    void appendWs(String line) {
        ui(() -> {
            if (wsLog == null) return;
            String prev = wsLog.getVisibility() == View.VISIBLE ? wsLog.getText().toString() : "";
            String s = prev.isEmpty() || prev.startsWith("Connecting") ? line : prev + "\n" + line;
            if (s.length() > 6000) s = s.substring(s.length() - 6000);
            wsLog.setText(s); wsLog.setVisibility(View.VISIBLE);
        });
    }

    void closeWs() {
        wsReading = false;
        NetProtocolsLab.WebSocketClient c = wsClient;
        wsClient = null;
        if (c != null) new Thread(c::close).start();
    }

    // ---------------- 7. Drone ----------------
    void renderDrone() {
        body.addView(tv("\uD83D\uDEF8 Camera Drone Link", 21, Color.WHITE, true), top());
        LinearLayout t = card();
        t.addView(tv("DJI Tello (SDK over Wi-Fi)", 19, 0xFF7DD3FC, true));
        t.addView(tv("Join the Tello's Wi-Fi network (TELLO-XXXXXX) in phone settings, then connect. Commands go by UDP to 192.168.10.1:8889.", 15, 0xFFD1D5DB, false));
        TextView out = output();
        t.addView(button("\uD83D\uDD0C Connect (command mode)", 0xFF15803D, v -> tello("command", out)), top());
        t.addView(button("\uD83D\uDD0B Battery", 0xFF1E3A8A, v -> tello("battery?", out)), top());
        t.addView(button("\uD83D\uDCF9 Stream On", 0xFF1E3A8A, v -> tello("streamon", out)), top());
        t.addView(button("\uD83D\uDED1 Stream Off", 0xFF3A3A3C, v -> tello("streamoff", out)), top());
        t.addView(button("\uD83D\uDEEB Takeoff", 0xFFB45309, v -> new AlertDialog.Builder(a).setTitle("Take off?")
                .setMessage("The drone will take off and hover. Make sure the area is clear, people are away, and flying is allowed here.")
                .setPositiveButton("Yes, take off", (dd, w) -> tello("takeoff", out)).setNegativeButton("Cancel", null).show()), top());
        t.addView(button("\uD83D\uDEEC Land", 0xFF1E3A8A, v -> tello("land", out)), top());
        t.addView(button("\u26D4 Emergency Motor Stop", 0xFFB91C1C, v -> tello("emergency", out)), top());
        t.addView(out, top());
        body.addView(t, top());

        LinearLayout g = card();
        g.addView(tv("Wi-Fi Camera Drone Stream Viewer", 19, 0xFF7DD3FC, true));
        g.addView(tv("Join the drone's Wi-Fi, then open its live stream or snapshot URL (for example http://192.168.1.1:8080/video). Proprietary SDK drones (newer DJI Mini / Mavic) need their exact model noted for SDK integration.", 15, 0xFFD1D5DB, false));
        EditText n = input("Profile name", false), m = input("Drone model, e.g. DJI Mini 2", false), u = input("http://192.168.1.1:8080/...", false);
        g.addView(labeled("Name", n), top());
        g.addView(labeled("Model", m), top());
        g.addView(labeled("Stream / snapshot URL", u), top());
        g.addView(button("\u25B6 Open Stream", 0xFF15803D, v -> { String url = val(u); if (url.isEmpty()) toast("Enter the stream URL."); else openUrl(url); }), top());
        g.addView(button("\uD83D\uDCBE Save Drone Profile", 0xFF1E3A8A, v -> { try { DroneLinkLab.addProfile(ws, val(n), val(m), val(u)); render("drone"); } catch (Exception e) { toast(e.getMessage()); } }), top());
        JSONArray arr = DroneLinkLab.load(ws);
        for (int i = 0; i < arr.length(); i++) {
            final int idx = i;
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            g.addView(tv((i + 1) + ". " + o.optString("name") + (o.optString("model").isEmpty() ? "" : " (" + o.optString("model") + ")") + "\n" + o.optString("url"), 16, Color.WHITE, false), top());
            LinearLayout row = new LinearLayout(a);
            row.addView(button("\u25B6 Open", 0xFF15803D, x -> openUrl(o.optString("url"))), new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.leftMargin = dp(6);
            row.addView(button("\uD83D\uDDD1\uFE0F Remove", 0xFFB91C1C, x -> { try { DroneLinkLab.removeProfile(ws, idx); render("drone"); } catch (Exception e) { toast(e.getMessage()); } }), lp);
            g.addView(row, top());
        }
        body.addView(g, top());
    }

    void tello(String cmd, TextView out) {
        setOut(out, "Sending \"" + cmd + "\" to the Tello...");
        new Thread(() -> {
            try {
                String reply = DroneLinkLab.sendTello(cmd, cmd.equals("takeoff") || cmd.equals("land") ? 20000 : 7000);
                String msg = DroneLinkLab.describeReply(cmd, reply);
                if (cmd.equals("streamon") && reply.equalsIgnoreCase("ok")) msg += "\nVideo arrives on UDP port 11111 (" + DroneLinkLab.TELLO_STREAM + "). Android video players usually cannot open raw UDP H.264 directly; the reply above confirms the drone started streaming.";
                setOut(out, msg);
            } catch (Exception e) { setOut(out, "Tello command failed: " + e.getMessage()); }
        }, "tello").start();
    }
}
