package com.snjackson.callvars;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

import static org.junit.Assert.*;

/** v4.9.33: EUV Lithography Hub physics, wafer/reticle planning, yield, machine digital model, phrases, export. */
public class EuvLithoHubTest {

    @Test public void rayleighCdAndDof() {
        // 193i: k1 0.3
        assertEquals(0.3 * 193 / 1.35, EuvEngine.cdNm(0.3, 193, 1.35), 1e-9);
        assertEquals(42.888888, EuvEngine.cdNm(0.3, 193, 1.35), 1e-5);
        assertEquals(193 / (1.35 * 1.35), EuvEngine.dofNm(1.0, 193, 1.35), 1e-9);
        assertEquals(105.89849, EuvEngine.dofNm(1.0, 193, 1.35), 1e-4);
        // EUV 0.33 NA
        assertEquals(12.272727, EuvEngine.cdNm(0.3, 13.5, 0.33), 1e-5);
        assertEquals(24.545454, EuvEngine.pitchNm(EuvEngine.cdNm(0.3, 13.5, 0.33)), 1e-5);
        assertEquals(123.96694, EuvEngine.dofNm(1.0, 13.5, 0.33), 1e-4);
        // High-NA 0.55
        assertEquals(7.363636, EuvEngine.cdNm(0.3, 13.5, 0.55), 1e-5);
        assertEquals(44.628099, EuvEngine.dofNm(1.0, 13.5, 0.55), 1e-4);
        // single exposure limit k1 = 0.25
        assertEquals(10.227272, EuvEngine.cdNm(0.25, 13.5, 0.33), 1e-5);
        assertTrue(EuvEngine.opticsReport("x", 13.5, 0.33, 0.2, 1).contains("below 0.25"));
        assertEquals(13.5, EuvEngine.PRESETS[1].lambdaNm, 0);
        assertEquals(0.55, EuvEngine.PRESETS[2].na, 0);
        assertEquals(0.75, EuvEngine.PRESETS[3].na, 0);
        assertEquals(1.35, EuvEngine.PRESETS[0].na, 0);
    }

    @Test public void photonEnergyAndShotNoise() {
        assertEquals(91.84, EuvEngine.photonEnergyEv(13.5), 0.005);
        assertEquals(1.4714e-17, EuvEngine.photonEnergyJ(13.5), 1e-21);
        EuvEngine.Photons p = EuvEngine.photons(13.5, 20.0, 400.0, 0.5);
        double perNm2 = 20.0 * 1e-17 / EuvEngine.photonEnergyJ(13.5);
        assertEquals(perNm2, p.photonsPerNm2, 1e-9);
        assertEquals(perNm2 * 400.0, p.incident, 1e-9);
        assertEquals(p.incident * 0.5, p.absorbed, 1e-9);
        assertEquals(1.0 / Math.sqrt(p.absorbed), p.relShotNoise, 1e-12);
        assertEquals(300.0 / Math.sqrt(p.absorbed), p.threeSigmaPct, 1e-9);
        // ~135.9 incident photons/nm^2 at 20 mJ/cm^2... check magnitude: 20 mJ/cm2 -> ~13.6 photons/nm2
        assertEquals(13.59, p.photonsPerNm2, 0.01);
        assertTrue(EuvEngine.photonReport(13.5, 20, 400, 0.5).contains("91.840 eV"));
    }

    @Test public void throughputMath() {
        assertEquals(706.858, EuvEngine.waferAreaCm2(300), 0.001);
        assertEquals(Math.pow(0.69, 10), EuvEngine.mirrorTransmission(0.69, 10), 1e-12);
        assertEquals(0.81, EuvEngine.pellicleDoublePass(0.9), 1e-12);
        EuvEngine.Throughput t = EuvEngine.throughput(250, 0.69, 10, 0.9, 30, 300, 10, 3600);
        double trans = Math.pow(0.69, 10) * 0.81;
        assertEquals(250 * trans, t.powerAtWaferW, 1e-9);
        double e = 30 * 1e-3 * Math.PI * 15 * 15;
        assertEquals(e / (250 * trans), t.exposureS, 1e-9);
        assertEquals(3600 / (t.exposureS + 10), t.wph, 1e-9);
        assertEquals(3600 / t.wph, t.costPerWafer, 1e-9);
    }

    @Test public void waferDieCountShotsAndStitching() {
        EuvEngine.WaferPlan w = EuvEngine.planWafer(300, 3, 10, 10, 0.1, 0.1, EuvEngine.LOW_NA_FIELD);
        // brute-force reference with 0.05 mm offset search gave 616
        assertEquals(616, w.grossDies);
        for (EuvEngine.Die d : w.dies) {
            for (double[] c : new double[][]{{d.x, d.y}, {d.x + 10, d.y}, {d.x, d.y + 10}, {d.x + 10, d.y + 10}})
                assertTrue(Math.hypot(c[0], c[1]) <= 147 + 1e-9);
        }
        assertEquals(2, w.diesPerShotX);   // 2*10 + 0.1 = 20.1 <= 26
        assertEquals(3, w.diesPerShotY);   // 3*10 + 0.2 = 30.2 <= 33
        assertEquals(6, w.diesPerShot);
        assertFalse(w.stitchingNeeded);
        assertTrue(w.reticleShots >= (int) Math.ceil(616 / 6.0));
        assertTrue(w.reticleShots < 616);
        assertEquals(w.reticleShots, w.shotRects.size());
        assertEquals(100.0 * 616 * 100 / (Math.PI * 150 * 150), w.utilizationPct, 1e-6);

        EuvEngine.WaferPlan full = EuvEngine.planWafer(300, 3, 26, 33, 0, 0, EuvEngine.LOW_NA_FIELD);
        assertEquals(64, full.grossDies);
        assertEquals(1, full.diesPerShot);
        assertEquals(64, full.reticleShots);

        // High-NA half field: 20 mm tall die needs stitching
        EuvEngine.WaferPlan hn = EuvEngine.planWafer(300, 3, 20, 20, 0.1, 0.1, EuvEngine.HIGH_NA_FIELD);
        assertTrue(hn.stitchingNeeded);
        assertEquals(2, hn.stitchY);
        assertEquals(1, hn.stitchX);
        assertTrue(EuvEngine.waferReport(hn).contains("STITCHING NEEDED"));
        assertTrue(EuvEngine.waferReport(hn).contains("taller than 16.5 mm"));
        EuvEngine.WaferPlan ln = EuvEngine.planWafer(300, 3, 20, 20, 0.1, 0.1, EuvEngine.LOW_NA_FIELD);
        assertFalse(ln.stitchingNeeded);
        assertEquals(hn.grossDies, ln.grossDies);
        assertTrue(hn.reticleShots > ln.reticleShots);

        // 200 mm wafer has fewer dies
        assertTrue(EuvEngine.planWafer(200, 3, 10, 10, 0.1, 0.1, EuvEngine.LOW_NA_FIELD).grossDies < 616);
    }

    @Test public void yieldModels() {
        double a = EuvEngine.dieAreaCm2(10, 10);
        assertEquals(1.0, a, 1e-12);
        assertEquals(Math.exp(-0.1), EuvEngine.poissonYield(0.1, a), 1e-12);
        double x = 0.1;
        assertEquals(Math.pow((1 - Math.exp(-x)) / x, 2), EuvEngine.murphyYield(0.1, a), 1e-12);
        assertEquals(Math.pow(1 + 0.1 / 2.0, -2.0), EuvEngine.negBinomialYield(0.1, a, 2.0), 1e-12);
        assertEquals(1.0, EuvEngine.murphyYield(0, a), 0);
        assertEquals(1.0, EuvEngine.poissonYield(0, a), 0);
        // ordering: Poisson <= NegBin (alpha finite) and Murphy between
        assertTrue(EuvEngine.poissonYield(0.1, a) < EuvEngine.negBinomialYield(0.1, a, 2.0));
        String r = EuvEngine.yieldReport(616, 10, 10, 0.1, 2.0);
        assertTrue(r.contains("GDPW"));
        assertTrue(r.contains(String.format(java.util.Locale.US, "%.1f", 616 * Math.exp(-0.1))));
    }

    @Test public void machineSubsystemMath() {
        assertEquals(1650.0, EuvEngine.lppIfPowerW(30, 5.5), 1e-9);
        assertEquals(Math.pow(0.69, 11), EuvEngine.mirrorTransmission(0.69, 11), 1e-12);
        EuvEngine.Machine m = new EuvEngine.Machine();
        assertTrue(EuvEngine.sourceReport(m).contains("1650.00 W"));
        assertTrue(EuvEngine.mirrorReport(m).contains("Cumulative mirror transmission"));
        double[] th = EuvEngine.thermalBudget(30, 300, 10);
        assertEquals(30e-3 * Math.PI * 225, th[0], 1e-9);
        assertEquals(th[0] / 10, th[1], 1e-12);
        EuvEngine.WaferPlan p = EuvEngine.planWafer(300, 3, 10, 10, 0.1, 0.1, EuvEngine.LOW_NA_FIELD);
        assertTrue(EuvEngine.exposureReport(m, p).contains("WPH"));
        assertEquals(5, EuvEngine.STAGES.length);
        assertEquals("Load", EuvEngine.STAGES[0]);
        assertEquals("Unload", EuvEngine.STAGES[4]);
    }

    @Test public void phraseMatching() {
        assertEquals("optics", EuvEngine.hubTabForPhrase("open euv"));
        assertEquals("optics", EuvEngine.hubTabForPhrase("EUV lithography"));
        assertEquals("optics", EuvEngine.hubTabForPhrase("open the euv hub"));
        assertEquals("wafer", EuvEngine.hubTabForPhrase("wafer map"));
        assertEquals("optics", EuvEngine.hubTabForPhrase("high-na"));
        assertEquals("machine", EuvEngine.hubTabForPhrase("open euv machine"));
        assertEquals("research", EuvEngine.hubTabForPhrase("open euv research"));
        assertNull(EuvEngine.hubTabForPhrase("open terminal"));
        assertNull(EuvEngine.hubTabForPhrase("what is the weather today"));
        assertNull(EuvEngine.hubTabForPhrase(null));
    }

    @Test public void processSheetExport() throws Exception {
        EuvEngine.WaferPlan w = EuvEngine.planWafer(300, 3, 10, 10, 0.1, 0.1, EuvEngine.LOW_NA_FIELD);
        String csv = EuvEngine.processSheetCsv("20261225-150000", 13.5, 0.33, 0.3, 1.0, 30, 400, 0.5, w, 0.1, 2.0);
        assertTrue(csv.startsWith("section,parameter,value,unit\n"));
        assertTrue(csv.contains("wafer,gross_dies_per_wafer,616,dies"));
        assertTrue(csv.contains("optics,CD_k1_lambda_over_NA,12.2727,nm"));
        assertTrue(csv.contains("yield,poisson_yield,"));
        assertTrue(csv.contains("wafer,reticle_mode,Low-NA Full-Field 26 x 33 mm (4x),"));
        String json = EuvEngine.processSheetJson("20261225-150000", 13.5, 0.33, 0.3, 1.0, 30, 400, 0.5, w, 0.1, 2.0);
        JSONObject o = new JSONObject(json);
        assertEquals(616, o.getJSONObject("sections").getJSONObject("wafer").getJSONObject("gross_dies_per_wafer").getInt("value"));
        assertEquals(616, o.getJSONArray("die_lower_left_mm").length());
        assertEquals(91.84, o.getJSONObject("sections").getJSONObject("stochastics").getJSONObject("photon_energy").getDouble("value"), 0.01);
    }

    @Test public void arxivParsingAndUrl() {
        String xml = "<feed><entry><id>http://arxiv.org/abs/1234.5678v1</id><title>High-NA EUV &amp; stochastics</title>"
                + "<published>2026-05-20T17:23:22Z</published><author><name>A. One</name></author><author><name>B. Two</name></author>"
                + "<link href=\"http://arxiv.org/abs/1234.5678v1\" rel=\"alternate\" type=\"text/html\"/>"
                + "<link href=\"http://arxiv.org/pdf/1234.5678v1\" rel=\"related\" type=\"application/pdf\" title=\"pdf\"/>"
                + "<summary>Summary text.</summary></entry></feed>";
        java.util.List<EuvEngine.Paper> ps = EuvEngine.parseArxiv(xml);
        assertEquals(1, ps.size());
        assertEquals("High-NA EUV & stochastics", ps.get(0).title);
        assertEquals("A. One, B. Two", ps.get(0).authors);
        assertEquals("2026-05-20", ps.get(0).date);
        assertEquals("http://arxiv.org/pdf/1234.5678v1", ps.get(0).pdfUrl);
        String u = EuvEngine.arxivUrl("High-NA EUV");
        assertTrue(u.startsWith("https://export.arxiv.org/api/query?search_query="));
        assertTrue(u.contains("max_results=10"));
        assertTrue(u.contains("High-NA%20EUV"));
    }

    static String read(String rel) throws Exception {
        File f = new File(rel);
        if (!f.exists()) f = new File("app/" + rel);
        if (!f.exists()) f = new File("../" + rel);
        return new String(Files.readAllBytes(f.toPath()), "UTF-8");
    }

    @Test public void wiredAndVersioned() throws Exception {
        String g = read("build.gradle");
        assertTrue(g.contains("versionCode 64"));
        assertTrue(g.contains("versionName '4.9.33'"));
        String ip = read("../iphone/index.html");
        assertTrue(ip.contains("const CV_VERSION = \"4.9.33\""));
        assertTrue(ip.contains("EUV Lithography Hub"));
        assertTrue(ip.contains("EUV Machine Console"));
        String feat = read("src/main/java/com/snjackson/callvars/Features.java");
        assertTrue(feat.contains("EUV Lithography Hub"));
        assertTrue(feat.contains("euvHubIntercept(heard)"));
        String hub = read("src/main/java/com/snjackson/callvars/UaiEosHubUi.java");
        assertTrue(hub.contains("act.contains(\"euv\")"));
        assertTrue(ToolLimitTest.declaredTools().size() <= 125);
    }
}
