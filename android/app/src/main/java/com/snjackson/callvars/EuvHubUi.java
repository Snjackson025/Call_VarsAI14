package com.snjackson.callvars;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** v4.9.33: "EUV Lithography Hub" - optics/dose/throughput physics, 300 mm wafer & reticle die map, live research, process sheet export, EUV machine digital model. */
final class EuvHubUi {
    final Activity a;
    final File ws;
    Dialog dialog;
    LinearLayout body;
    String tab = "optics";
    final Handler main = new Handler(Looper.getMainLooper());

    // shared state (used by export)
    double lambdaNm = 13.5, na = 0.33, k1 = 0.30, k2 = 1.0;
    String presetLabel = EuvEngine.PRESETS[1].name;
    double dose = 30, featureArea = 400, absorption = 0.5;
    double waferD = 300, edge = 3, dieW = 10, dieH = 10, scribe = 0.1;
    EuvEngine.ReticleMode mode = EuvEngine.LOW_NA_FIELD;
    double d0 = 0.1, alpha = 2.0;
    EuvEngine.WaferPlan plan;
    final EuvEngine.Machine machine = new EuvEngine.Machine();

    EuvHubUi(Activity a, File ws) { this.a = a; this.ws = ws; }

    int dp(int v) { return Ui.dp(a, v); }
    void ui(Runnable r) { a.runOnUiThread(r); }
    void toast(String s) { android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show(); }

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
        g.setColor(0xFF0B1220); g.setCornerRadius(dp(14)); g.setStroke(dp(2), 0xFF22D3EE);
        c.setBackground(g);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        return c;
    }
    EditText number(String value) {
        EditText e = ElevenKeyUi.keyField(a);
        e.setText(value);
        e.setTextSize(20);
        e.setTextColor(Color.WHITE);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        return e;
    }
    EditText text(String hint) {
        EditText e = ElevenKeyUi.keyField(a);
        e.setHint(hint); e.setTextSize(19); e.setHintTextColor(0xFFD1D5DB);
        return e;
    }
    LinearLayout labeled(String label, View v) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(tv(label, 18, 0xFFFDE047, true));
        wrap.addView(v, top());
        return wrap;
    }
    TextView output() {
        TextView t = tv("", 17, Color.WHITE, false);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF000000); g.setCornerRadius(dp(10)); g.setStroke(dp(1), 0xFF22D3EE);
        t.setBackground(g); t.setPadding(dp(10), dp(10), dp(10), dp(10));
        return t;
    }
    String val(EditText e) { return e == null ? "" : e.getText().toString().trim(); }
    double num(EditText e, double def) { try { return Double.parseDouble(val(e)); } catch (Exception x) { return def; } }
    String fmt(double v) { return String.format(Locale.US, "%.4g", v); }
    void openUrl(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("Could not open " + url); }
    }
    void work(Runnable r) { new Thread(r).start(); }

    LinearLayout row(View... vs) {
        LinearLayout r = new LinearLayout(a);
        for (View v : vs) r.addView(v, new LinearLayout.LayoutParams(0, -2, 1f));
        return r;
    }

    void show() { show("optics"); }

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
            TextView title = tv("\uD83D\uDD2C EUV Lithography Hub", 21, Color.WHITE, true);
            title.setPadding(dp(12), 0, 0, 0);
            topBar.addView(title);
            page.addView(topBar);
            HorizontalScrollView hs = new HorizontalScrollView(a);
            LinearLayout tabs = new LinearLayout(a);
            String[][] ts = {{"optics", "\uD83D\uDD2D Optics, Dose & Throughput"}, {"wafer", "\uD83E\uDD5E Wafer & Reticle Die Map"},
                    {"research", "\uD83D\uDCDA Research, Patents & Silicon"}, {"export", "\uD83D\uDCC4 Process Sheet Export"},
                    {"machine", "\u2699\uFE0F EUV Machine Console"}};
            for (String[] t : ts) {
                final String id = t[0];
                TextView b = button(t[1], 0xFF155E75, v -> render(id));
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
            d.show();
        }
        render(which == null ? "optics" : which);
    }

    void render(String which) {
        tab = which;
        body.removeAllViews();
        TextView banner = tv("Real EUV lithography physics, wafer/reticle planning, and live research engineering suite. "
                + "Calculations use exact published formulas. This does not control any physical laser, scanner or cleanroom hardware.", 16, 0xFFA5F3FC, true);
        banner.setPadding(dp(10), dp(8), dp(10), dp(8));
        body.addView(banner);
        switch (which) {
            case "wafer": renderWafer(); break;
            case "research": renderResearch(); break;
            case "export": renderExport(); break;
            case "machine": renderMachine(); break;
            default: renderOptics();
        }
    }

    // ================================================================ Tab 1
    void renderOptics() {
        LinearLayout c = card();
        c.addView(tv("Presets", 20, Color.WHITE, true));
        for (EuvEngine.Preset p : EuvEngine.PRESETS) {
            c.addView(button(p.name, 0xFF1E3A8A, v -> { lambdaNm = p.lambdaNm; na = p.na; presetLabel = p.name; render("optics"); }), top());
        }
        c.addView(tv("Selected: " + presetLabel, 17, 0xFF86EFAC, true), top());
        EditText lam = number(fmt(lambdaNm)), nai = number(fmt(na)), k1i = number(fmt(k1)), k2i = number(fmt(k2));
        c.addView(row(labeled("Wavelength (nm)", lam), labeled("NA", nai)), top());
        c.addView(row(labeled("k1 (process factor)", k1i), labeled("k2 (DOF factor)", k2i)), top());
        TextView out = output();
        c.addView(button("\uD83E\uDDEE Calculate Resolution, Pitch & DOF", 0xFF15803D, v -> {
            lambdaNm = num(lam, lambdaNm); na = num(nai, na); k1 = num(k1i, k1); k2 = num(k2i, k2);
            if (na <= 0 || lambdaNm <= 0) { out.setText("Wavelength and NA must be greater than zero."); return; }
            out.setText(EuvEngine.opticsReport(presetLabel, lambdaNm, na, k1, k2));
        }), top());
        c.addView(out, top());
        out.setText(EuvEngine.opticsReport(presetLabel, lambdaNm, na, k1, k2));
        body.addView(c, top());

        LinearLayout s = card();
        s.addView(tv("13.5 nm Photon Shot-Noise & Stochastics", 20, Color.WHITE, true));
        EditText di = number(fmt(dose)), ai = number(fmt(featureArea)), abi = number(fmt(absorption * 100));
        s.addView(row(labeled("Resist dose (mJ/cm^2)", di), labeled("Feature area (nm^2)", ai)), top());
        s.addView(labeled("Resist absorption (%)", abi), top());
        TextView sout = output();
        s.addView(button("\u269B\uFE0F Calculate Photon Statistics", 0xFF15803D, v -> {
            dose = num(di, dose); featureArea = num(ai, featureArea); absorption = num(abi, absorption * 100) / 100.0;
            sout.setText(EuvEngine.photonReport(lambdaNm, dose, featureArea, absorption));
        }), top());
        sout.setText(EuvEngine.photonReport(lambdaNm, dose, featureArea, absorption));
        s.addView(sout, top());
        body.addView(s, top());

        LinearLayout t = card();
        t.addView(tv("Source Power, Pellicle & WPH Throughput", 20, Color.WHITE, true));
        EditText pw = number("250"), mr = number("69"), mn = number("10"), pt = number("90"), td = number(fmt(dose)), wd = number("300"), oh = number("10"), co = number("0");
        t.addView(row(labeled("Source IF power (W)", pw), labeled("Mirror reflectivity (%)", mr)), top());
        t.addView(row(labeled("Number of mirrors", mn), labeled("Pellicle single-pass (%)", pt)), top());
        t.addView(row(labeled("Wafer dose (mJ/cm^2)", td), labeled("Wafer diameter (mm)", wd)), top());
        t.addView(row(labeled("Overhead per wafer (s)", oh), labeled("Cost per hour (optional)", co)), top());
        TextView tout = output();
        t.addView(button("\u23F1\uFE0F Estimate Exposure Time & WPH", 0xFF15803D, v -> tout.setText(EuvEngine.throughputReport(
                num(pw, 250), num(mr, 69) / 100, (int) num(mn, 10), num(pt, 90) / 100, num(td, dose), num(wd, 300), num(oh, 10), num(co, 0)))), top());
        tout.setText(EuvEngine.throughputReport(250, 0.69, 10, 0.90, dose, 300, 10, 0));
        t.addView(tout, top());
        body.addView(t, top());
    }

    // ================================================================ Tab 2
    WaferMapView mapView;

    void renderWafer() {
        LinearLayout c = card();
        c.addView(tv("300 mm Wafer & Reticle Die-Map Planner", 20, Color.WHITE, true));
        EditText wd = number(fmt(waferD)), ee = number(fmt(edge)), dw = number(fmt(dieW)), dh = number(fmt(dieH)), sc = number(fmt(scribe));
        c.addView(row(labeled("Wafer diameter (mm)", wd), labeled("Edge exclusion (mm)", ee)), top());
        c.addView(row(button("300 mm", 0xFF1E3A8A, v -> wd.setText("300")), button("200 mm", 0xFF1E3A8A, v -> wd.setText("200"))), top());
        c.addView(row(labeled("Die width (mm)", dw), labeled("Die height (mm)", dh)), top());
        c.addView(labeled("Scribe lane (mm)", sc), top());
        c.addView(tv("Reticle mode: " + mode.name, 17, 0xFF86EFAC, true), top());
        c.addView(button(EuvEngine.LOW_NA_FIELD.name, mode == EuvEngine.LOW_NA_FIELD ? 0xFF0E7490 : 0xFF1E3A8A, v -> { mode = EuvEngine.LOW_NA_FIELD; render("wafer"); }), top());
        c.addView(button(EuvEngine.HIGH_NA_FIELD.name, mode == EuvEngine.HIGH_NA_FIELD ? 0xFF0E7490 : 0xFF1E3A8A, v -> { mode = EuvEngine.HIGH_NA_FIELD; render("wafer"); }), top());
        TextView out = output();
        mapView = new WaferMapView();
        c.addView(button("\uD83E\uDDEE Plan Wafer & Draw Die Map", 0xFF15803D, v -> {
            waferD = num(wd, waferD); edge = num(ee, edge); dieW = num(dw, dieW); dieH = num(dh, dieH); scribe = num(sc, scribe);
            computePlan(out);
        }), top());
        c.addView(out, top());
        c.addView(mapView, new LinearLayout.LayoutParams(-1, dp(360)));
        c.addView(tv("Map: white = wafer edge, cyan = usable circle (edge exclusion), blue = dies, yellow = reticle shot boundaries.", 15, 0xFFE5E7EB, false), top());
        body.addView(c, top());

        LinearLayout y = card();
        y.addView(tv("Yield Models & Good Dies Per Wafer", 20, Color.WHITE, true));
        EditText d0i = number(fmt(d0)), ali = number(fmt(alpha));
        y.addView(row(labeled("Defect density D0 (defects/cm^2)", d0i), labeled("Cluster parameter alpha", ali)), top());
        TextView yout = output();
        y.addView(button("\uD83D\uDCCA Calculate Yield & GDPW", 0xFF15803D, v -> {
            d0 = num(d0i, d0); alpha = num(ali, alpha);
            if (plan == null) computePlan(out);
            yout.setText(EuvEngine.yieldReport(plan.grossDies, dieW, dieH, d0, alpha));
        }), top());
        y.addView(yout, top());
        body.addView(y, top());
        computePlan(out);
        yout.setText(EuvEngine.yieldReport(plan.grossDies, dieW, dieH, d0, alpha));
    }

    void computePlan(TextView out) {
        plan = EuvEngine.planWafer(waferD, edge, dieW, dieH, scribe, scribe, mode);
        if (out != null) out.setText(EuvEngine.waferReport(plan));
        if (mapView != null) { mapView.plan = plan; mapView.invalidate(); }
    }

    final class WaferMapView extends View {
        EuvEngine.WaferPlan plan;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        WaferMapView() { super(a); setBackgroundColor(Color.BLACK); }
        @Override protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            if (plan == null) return;
            drawWafer(cv, p, plan, getWidth(), getHeight(), dp(8));
        }
    }

    static void drawWafer(Canvas cv, Paint p, EuvEngine.WaferPlan w, int W, int H, int pad) {
        double R = w.diameterMm / 2.0;
        double scale = (Math.min(W, H) - 2.0 * pad) / (2.0 * R);
        float cx = W / 2f, cy = H / 2f;
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF111827);
        cv.drawCircle(cx, cy, (float) (R * scale), p);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF1D4ED8);
        for (EuvEngine.Die d : w.dies) {
            float l = (float) (cx + d.x * scale), t = (float) (cy - (d.y + w.dieH) * scale);
            float r = (float) (cx + (d.x + w.dieW) * scale), b = (float) (cy - d.y * scale);
            float inset = (r - l) > 4 ? 0.6f : 0f;
            cv.drawRect(l + inset, t + inset, r - inset, b - inset, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFFFDE047); p.setStrokeWidth(Math.max(1.5f, (float) (scale * 0.25)));
        for (double[] s : w.shotRects) {
            float l = (float) (cx + s[0] * scale), t = (float) (cy - (s[1] + s[3]) * scale);
            cv.drawRect(new RectF(l, t, (float) (cx + (s[0] + s[2]) * scale), (float) (cy - s[1] * scale)), p);
        }
        p.setColor(0xFF22D3EE); p.setStrokeWidth(3f);
        cv.drawCircle(cx, cy, (float) (w.usableR * scale), p);
        p.setColor(Color.WHITE); p.setStrokeWidth(4f);
        cv.drawCircle(cx, cy, (float) (R * scale), p);
        // notch
        p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE);
        cv.drawCircle(cx, (float) (cy + R * scale), Math.max(4f, (float) (scale * 1.5)), p);
    }

    // ================================================================ Tab 3
    void renderResearch() {
        LinearLayout c = card();
        c.addView(tv("Live arXiv EUV Paper Search", 20, Color.WHITE, true));
        EditText q = text("Keywords, e.g. High-NA EUV");
        c.addView(labeled("Search keywords (combined with \"EUV lithography\")", q), top());
        LinearLayout chips = new LinearLayout(a); chips.setOrientation(LinearLayout.VERTICAL);
        TextView status = output();
        LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
        Runnable[] search = new Runnable[1];
        search[0] = () -> {
            String kw = val(q);
            status.setVisibility(View.VISIBLE);
            status.setText("Searching arXiv live for " + (kw.isEmpty() ? "EUV lithography" : kw) + "...");
            list.removeAllViews();
            work(() -> {
                try {
                    String url = EuvEngine.arxivUrl(kw);
                    UaiEosEngines.Resp r = UaiEosEngines.http(url, "GET", null, null, 30000);
                    if (r.code != 200) { ui(() -> status.setText("arXiv answered HTTP " + r.code + ". Try again in a moment.")); return; }
                    List<EuvEngine.Paper> ps = EuvEngine.parseArxiv(r.body);
                    ui(() -> {
                        status.setText(ps.isEmpty() ? "No arXiv papers found for that search." : ps.size() + " live arXiv results (newest first).");
                        for (EuvEngine.Paper pp : ps) {
                            LinearLayout pc = card();
                            TextView ti = tv(pp.title, 18, 0xFF67E8F9, true);
                            ti.setOnClickListener(v -> openUrl(pp.absUrl));
                            pc.addView(ti);
                            pc.addView(tv(pp.authors + "\n" + pp.date, 15, 0xFFFDE047, false));
                            String sum = pp.summary.length() > 600 ? pp.summary.substring(0, 600) + "..." : pp.summary;
                            pc.addView(tv(sum, 15, Color.WHITE, false));
                            pc.addView(row(button("Abstract", 0xFF1E3A8A, v -> openUrl(pp.absUrl)), button("PDF", 0xFF7C3AED, v -> openUrl(pp.pdfUrl))), top());
                            list.addView(pc, top());
                        }
                    });
                } catch (Exception e) { ui(() -> status.setText("arXiv search failed: " + e.getMessage())); }
            });
        };
        for (String chip : new String[]{"High-NA EUV", "EUV stochastic resist", "EUV pellicle", "OPC photomask", "13.5nm LPP source"}) {
            chips.addView(button(chip, 0xFF1E3A8A, v -> { q.setText(chip); search[0].run(); }), top());
        }
        c.addView(chips);
        c.addView(button("\uD83D\uDD0E Search arXiv", 0xFF15803D, v -> search[0].run()), top());
        c.addView(status, top());
        c.addView(list);
        body.addView(c, top());

        LinearLayout l = card();
        l.addView(tv("Research & Open-Source Silicon Links", 20, Color.WHITE, true));
        l.addView(button("\uD83D\uDCDC Google Patents: EUV lithography", 0xFF1E3A8A, v -> openUrl("https://patents.google.com/?q=(EUV+lithography)")), top());
        l.addView(button("KLayout (GDSII/OASIS viewer)", 0xFF1E3A8A, v -> openUrl("https://www.klayout.de/")), top());
        l.addView(button("OpenLane (RTL-to-GDSII flow)", 0xFF1E3A8A, v -> openUrl("https://github.com/The-OpenROAD-Project/OpenLane")), top());
        l.addView(button("SkyWater 130 nm PDK", 0xFF1E3A8A, v -> openUrl("https://github.com/google/skywater-pdk")), top());
        l.addView(button("IHP SG13G2 OpenPDK", 0xFF1E3A8A, v -> openUrl("https://github.com/IHP-GmbH/IHP-Open-PDK")), top());
        l.addView(button("Magic VLSI", 0xFF1E3A8A, v -> openUrl("http://opencircuitdesign.com/magic/")), top());
        body.addView(l, top());
    }

    // ================================================================ Tab 4
    void renderExport() {
        LinearLayout c = card();
        c.addView(tv("Process Sheet Export (Workspace)", 20, Color.WHITE, true));
        c.addView(tv("Exports the current optics, stochastic, wafer die-map and yield calculation as .json and .csv into Workspace, ready for Pro Suite Docs/Excel or chat.", 16, 0xFFE5E7EB, false));
        if (plan == null) plan = EuvEngine.planWafer(waferD, edge, dieW, dieH, scribe, scribe, mode);
        TextView sum = output();
        sum.setText(EuvEngine.opticsReport(presetLabel, lambdaNm, na, k1, k2) + "\n" + EuvEngine.waferReport(plan) + "\n" + EuvEngine.yieldReport(plan.grossDies, dieW, dieH, d0, alpha));
        c.addView(sum, top());
        TextView out = output();
        c.addView(button("\uD83D\uDCBE Export Process Sheet (.json + .csv)", 0xFF15803D, v -> {
            try {
                String[] names = exportSheets();
                out.setText("Saved to Workspace:\n" + names[0] + "\n" + names[1]);
            } catch (Exception e) { out.setText("Export failed: " + e.getMessage()); }
        }), top());
        c.addView(out, top());
        body.addView(c, top());
    }

    String[] exportSheets() throws Exception {
        if (plan == null) plan = EuvEngine.planWafer(waferD, edge, dieW, dieH, scribe, scribe, mode);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File dir = new File(ws, "euv"); dir.mkdirs();
        File csv = new File(dir, "euv-process-sheet-" + stamp + ".csv");
        File json = new File(dir, "euv-process-sheet-" + stamp + ".json");
        Files.write(csv.toPath(), EuvEngine.processSheetCsv(stamp, lambdaNm, na, k1, k2, dose, featureArea, absorption, plan, d0, alpha).getBytes(StandardCharsets.UTF_8));
        Files.write(json.toPath(), EuvEngine.processSheetJson(stamp, lambdaNm, na, k1, k2, dose, featureArea, absorption, plan, d0, alpha).getBytes(StandardCharsets.UTF_8));
        return new String[]{"euv/" + csv.getName(), "euv/" + json.getName()};
    }

    // ================================================================ Tab 5
    int stageIdx = -1, shotsDone = 0, lotWafers = 0;
    boolean lotRunning = false;
    TextView stageOut, lotOut;
    WaferMapView lotMap;

    void renderMachine() {
        TextView note = tv("PHYSICS-BASED SOFTWARE DIGITAL MODEL of an EUV scanner (not physical cleanroom hardware). "
                + "Subsystem values are computed from the exact physics engine; nothing here drives a real machine unless you connect your own telemetry endpoint below.", 16, 0xFFFCA5A5, true);
        note.setPadding(dp(10), dp(8), dp(10), dp(8));
        body.addView(note);

        LinearLayout sel = card();
        sel.addView(tv("Scanner Model", 20, Color.WHITE, true));
        sel.addView(tv("Selected: " + machine.model + " (" + EuvEngine.machineOpticsLabel(machine) + ")", 17, 0xFF86EFAC, true));
        LinearLayout mr = new LinearLayout(a);
        for (String m : new String[]{"NXE:3600D", "NXE:3800E", "EXE:5000", "EXE:5200"}) {
            mr.addView(button(m, machine.model.equals(m) ? 0xFF0E7490 : 0xFF1E3A8A, v -> {
                machine.model = m; machine.anamorphic = m.startsWith("EXE"); machine.na = machine.anamorphic ? 0.55 : 0.33;
                render("machine");
            }), new LinearLayout.LayoutParams(0, -2, 1f));
        }
        sel.addView(mr, top());
        body.addView(sel, top());

        // 1 source
        LinearLayout s = card();
        s.addView(tv("1. LPP 13.5 nm Source", 20, Color.WHITE, true));
        EditText lk = number(fmt(machine.laserKw)), dk = number(fmt(machine.dropletKhz)), ce = number(fmt(machine.cePct));
        s.addView(row(labeled("CO2 drive laser (kW)", lk), labeled("Sn droplet rate (kHz)", dk)), top());
        s.addView(labeled("Conversion efficiency (%)", ce), top());
        TextView so = output();
        Runnable upd = () -> { machine.laserKw = num(lk, machine.laserKw); machine.dropletKhz = num(dk, machine.dropletKhz); machine.cePct = num(ce, machine.cePct); so.setText(EuvEngine.sourceReport(machine)); };
        s.addView(button("Update Source", 0xFF15803D, v -> upd.run()), top());
        so.setText(EuvEngine.sourceReport(machine));
        s.addView(so, top());
        body.addView(s, top());

        // 2 mirrors
        LinearLayout m2 = card();
        m2.addView(tv("2. Vacuum & Mirror Train", 20, Color.WHITE, true));
        EditText h2 = number(fmt(machine.h2Pa)), rf = number(fmt(machine.mirrorReflPct)), nm = number(String.valueOf(machine.mirrors));
        m2.addView(row(labeled("H2 buffer gas (Pa)", h2), labeled("Mirror reflectivity (%)", rf)), top());
        m2.addView(labeled("Number of Mo/Si Bragg mirrors (10-11)", nm), top());
        TextView mo = output();
        m2.addView(button("Update Mirror Train", 0xFF15803D, v -> { machine.h2Pa = num(h2, machine.h2Pa); machine.mirrorReflPct = num(rf, machine.mirrorReflPct); machine.mirrors = (int) num(nm, machine.mirrors); mo.setText(EuvEngine.mirrorReport(machine)); }), top());
        mo.setText(EuvEngine.mirrorReport(machine));
        m2.addView(mo, top());
        body.addView(m2, top());

        // 3 reticle
        LinearLayout m3 = card();
        m3.addView(tv("3. Reticle / Mask & Pellicle Stage", 20, Color.WHITE, true));
        EditText ss = number(fmt(machine.scanSpeedMmS)), pe = number(fmt(machine.pelliclePct));
        m3.addView(row(labeled("Wafer scan speed (mm/s)", ss), labeled("Pellicle transmission (%)", pe)), top());
        TextView ro = output();
        m3.addView(button("Update Reticle Stage", 0xFF15803D, v -> { machine.scanSpeedMmS = num(ss, machine.scanSpeedMmS); machine.pelliclePct = num(pe, machine.pelliclePct); ro.setText(EuvEngine.reticleReport(machine)); }), top());
        ro.setText(EuvEngine.reticleReport(machine));
        m3.addView(ro, top());
        body.addView(m3, top());

        // 4 wafer stage
        LinearLayout m4 = card();
        m4.addView(tv("4. Wafer Stage & Exposure Sequence (simulated lot run)", 20, Color.WHITE, true));
        EditText ds = number(fmt(machine.doseMjCm2)), ov = number(fmt(machine.overheadS));
        m4.addView(row(labeled("Dose (mJ/cm^2)", ds), labeled("Overhead per wafer (s)", ov)), top());
        stageOut = output();
        lotOut = output();
        lotMap = new WaferMapView();
        m4.addView(row(button("\u25B6 Start Lot", 0xFF15803D, v -> { machine.doseMjCm2 = num(ds, machine.doseMjCm2); machine.overheadS = num(ov, machine.overheadS); startLot(); }),
                button("\u23F8 Pause", 0xFFB45309, v -> { lotRunning = false; showStage("Paused."); }),
                button("\u23F9 Reset", 0xFFB91C1C, v -> { lotRunning = false; stageIdx = -1; shotsDone = 0; lotWafers = 0; showStage("Reset."); })), top());
        m4.addView(button("\u23ED Next Stage / Step", 0xFF1E3A8A, v -> { machine.doseMjCm2 = num(ds, machine.doseMjCm2); machine.overheadS = num(ov, machine.overheadS); stepLot(); }), top());
        m4.addView(stageOut, top());
        m4.addView(lotOut, top());
        m4.addView(lotMap, new LinearLayout.LayoutParams(-1, dp(320)));
        body.addView(m4, top());
        EuvEngine.WaferPlan mp = machinePlan();
        lotMap.plan = mp; lotMap.invalidate();
        showStage(stageIdx < 0 ? "Idle. Tap Start Lot to run the simulated sequence." : null);
        lotOut.setText(EuvEngine.exposureReport(machine, mp));

        // 5 telemetry
        LinearLayout m5 = card();
        m5.addView(tv("5. Real Telemetry Bridge (optional)", 20, Color.WHITE, true));
        m5.addView(tv("If you ever link real lab hardware through an HTTP/JSON or OPC-UA gateway endpoint, enter its URL to read live telemetry. Read-only.", 16, 0xFFE5E7EB, false));
        EditText url = text("https://lab-gateway.example/telemetry");
        m5.addView(labeled("Telemetry endpoint URL", url), top());
        TextView to = output();
        m5.addView(button("\uD83D\uDCE1 Read Telemetry", 0xFF1E3A8A, v -> {
            String u = val(url);
            if (!u.startsWith("http")) { to.setText("Enter an http:// or https:// telemetry URL."); return; }
            to.setText("Reading " + u + " ...");
            work(() -> {
                try {
                    UaiEosEngines.Resp r = UaiEosEngines.http(u, "GET", null, null, 15000);
                    String b = r.body == null ? "" : r.body;
                    ui(() -> to.setText("HTTP " + r.code + "\n" + b));
                } catch (Exception e) { ui(() -> to.setText("Telemetry read failed: " + e.getMessage())); }
            });
        }), top());
        m5.addView(to, top());
        body.addView(m5, top());
    }

    EuvEngine.WaferPlan machinePlanCache;
    String machinePlanKey = "";
    EuvEngine.WaferPlan machinePlan() {
        EuvEngine.ReticleMode rm = machine.anamorphic ? EuvEngine.HIGH_NA_FIELD : EuvEngine.LOW_NA_FIELD;
        String key = rm.id + waferD + edge + dieW + dieH + scribe;
        if (machinePlanCache == null || !key.equals(machinePlanKey)) { machinePlanCache = EuvEngine.planWafer(waferD, edge, dieW, dieH, scribe, scribe, rm); machinePlanKey = key; }
        return machinePlanCache;
    }

    void showStage(String extra) {
        if (stageOut == null) return;
        StringBuilder s = new StringBuilder("Sequence: ");
        for (int i = 0; i < EuvEngine.STAGES.length; i++) {
            if (i > 0) s.append("  ->  ");
            s.append(i == stageIdx ? "[ " + EuvEngine.STAGES[i].toUpperCase(Locale.US) + " ]" : EuvEngine.STAGES[i]);
        }
        s.append("\nWafers completed in this lot: ").append(lotWafers);
        if (stageIdx == 3) s.append("\nExposure shots done: ").append(shotsDone).append(" / ").append(machinePlan().reticleShots);
        if (extra != null) s.append("\n").append(extra);
        stageOut.setText(s.toString());
    }

    void startLot() {
        if (stageIdx < 0 || stageIdx >= EuvEngine.STAGES.length - 1) { stageIdx = 0; shotsDone = 0; }
        lotRunning = true;
        showStage("Lot running (simulated).");
        main.postDelayed(this::tick, 900);
    }

    void tick() {
        if (!lotRunning) return;
        boolean waferDone = stepLot();
        if (waferDone && lotWafers >= 25) { lotRunning = false; showStage("Lot finished (25 wafers)."); return; }
        main.postDelayed(this::tick, stageIdx == 3 ? 250 : 900);
    }

    /** Advances the simulated sequence by one stage (or one exposure shot). Returns true when a wafer is unloaded. */
    boolean stepLot() {
        boolean done = false;
        if (stageIdx < 0) stageIdx = 0;
        else if (stageIdx == 3) {
            shotsDone++;
            if (shotsDone >= machinePlan().reticleShots) stageIdx = 4;
        } else if (stageIdx == 4) { lotWafers++; done = true; stageIdx = 0; shotsDone = 0; }
        else stageIdx++;
        showStage(done ? "Wafer unloaded." : null);
        if (lotOut != null) lotOut.setText(EuvEngine.exposureReport(machine, machinePlan()));
        return done;
    }
}
