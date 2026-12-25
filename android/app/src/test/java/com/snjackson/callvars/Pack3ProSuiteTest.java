package com.snjackson.callvars;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.*;

/** v4.9.30 Pack 3: Pro Suite - docx/xlsx packages, paystub math, Grants.gov parsing, astrology ephemeris, SpaceX parsing, drone commands. */
public class Pack3ProSuiteTest {

    static Map<String, String> unzip(byte[] zip) throws Exception {
        Map<String, String> m = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[8192];
            while ((e = z.getNextEntry()) != null) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                int n;
                while ((n = z.read(buf)) > 0) b.write(buf, 0, n);
                m.put(e.getName(), b.toString("UTF-8"));
            }
        }
        return m;
    }

    @Test public void docxIsValidPackageWithEscapedText() throws Exception {
        byte[] d = ProDocs.docxBytes(ProDocs.parseDocText("Tom & Jerry <Plan>", "# Overview\nA \"quoted\" line\n- bullet one\nPLAIN HEADING\nBody"));
        assertEquals('P', d[0]); assertEquals('K', d[1]);
        Map<String, String> m = unzip(d);
        assertTrue(m.containsKey("[Content_Types].xml"));
        assertTrue(m.containsKey("_rels/.rels"));
        assertTrue(m.containsKey("word/document.xml"));
        String doc = m.get("word/document.xml");
        assertTrue(doc.contains("Tom &amp; Jerry &lt;Plan&gt;"));
        assertTrue(doc.contains("A &quot;quoted&quot; line"));
        assertTrue(doc.contains(">Overview<"));
        assertTrue(doc.contains("\u2022 bullet one"));
        assertTrue(doc.contains("<w:b/>"));
        assertTrue(m.get("_rels/.rels").contains("word/document.xml"));
        javax.xml.parsers.DocumentBuilder db = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        for (String part : m.values()) db.parse(new ByteArrayInputStream(part.getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void xlsxAndCsvAreValid() throws Exception {
        List<List<String>> rows = ProDocs.parseTable("Item,Qty,Price\nWidget,3,4.50\n\"Bolt, large\",10,0.25\nZip,02134,1");
        assertEquals(4, rows.size());
        assertEquals("Bolt, large", rows.get(2).get(0));
        byte[] x = ProDocs.xlsxBytes(rows, "Sales");
        Map<String, String> m = unzip(x);
        assertTrue(m.containsKey("[Content_Types].xml"));
        assertTrue(m.containsKey("_rels/.rels"));
        assertTrue(m.containsKey("xl/workbook.xml"));
        assertTrue(m.containsKey("xl/_rels/workbook.xml.rels"));
        assertTrue(m.containsKey("xl/worksheets/sheet1.xml"));
        String s = m.get("xl/worksheets/sheet1.xml");
        assertTrue(s.contains("<c r=\"B2\"><v>3</v></c>"));
        assertTrue(s.contains("Bolt, large"));
        assertTrue("leading zero kept as text", s.contains("<t xml:space=\"preserve\">02134</t>"));
        assertTrue(m.get("xl/workbook.xml").contains("name=\"Sales\""));
        javax.xml.parsers.DocumentBuilder db = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        for (String part : m.values()) db.parse(new ByteArrayInputStream(part.getBytes(StandardCharsets.UTF_8)));
        assertEquals("AA", ProDocs.colName(26));
        assertEquals("Item,Qty,Price\r\nWidget,3,4.50\r\n\"Bolt, large\",10,0.25\r\nZip,02134,1\r\n", ProDocs.toCsv(rows));
        List<List<String>> pipe = ProDocs.parseTable("| A | B |\n|---|---|\n| 1 | 2 |");
        assertEquals(2, pipe.size());
        assertEquals(Arrays.asList("1", "2"), pipe.get(1));
    }

    @Test public void savedFilesLandInWorkspaceDocs() throws Exception {
        File ws = Files.createTempDirectory("prodocs").toFile();
        File d = ProDocs.saveDocx(ws, "docs", "My Letter!", "Letter", "Hello");
        assertEquals("docs/my-letter.docx", ws.toURI().relativize(d.toURI()).getPath());
        File d2 = ProDocs.saveDocx(ws, "docs", "My Letter!", "Letter", "Hello again");
        assertEquals("docs/my-letter-2.docx", ws.toURI().relativize(d2.toURI()).getPath());
        assertTrue(unzip(Files.readAllBytes(d.toPath())).containsKey("word/document.xml"));
    }

    @Test public void paystubMathRegularOvertimeDeductionsNet() {
        ProDocs.PayInput in = new ProDocs.PayInput();
        in.employee = "Alex <Tester>"; in.employer = "Acme & Co"; in.payDate = "2026-12-24";
        in.hourlyRate = 20; in.regularHours = 40; in.overtimeHours = 5;
        in.federal = "10%"; in.state = "30"; in.ficaAuto = true; in.other = "15";
        in.ytdGrossBefore = 10000; in.ytdDeductionsBefore = 2500;
        ProDocs.PayResult r = ProDocs.calcPay(in);
        assertEquals(800.00, r.regularPay, 0.001);
        assertEquals(150.00, r.overtimePay, 0.001);
        assertEquals(950.00, r.gross, 0.001);
        assertEquals(95.00, r.federal, 0.001);
        assertEquals(30.00, r.state, 0.001);
        assertEquals(58.90, r.socialSecurity, 0.001);
        assertEquals(13.78, r.medicare, 0.001);
        assertEquals(72.68, r.fica, 0.001);
        assertEquals(212.68, r.totalDeductions, 0.001);
        assertEquals(737.32, r.net, 0.001);
        assertEquals(10950.00, r.ytdGross, 0.001);
        assertEquals(2712.68, r.ytdDeductions, 0.001);
        assertEquals(8237.32, r.ytdNet, 0.001);
        String html = ProDocs.paystubHtml(in, r);
        assertTrue(html.contains("Alex &lt;Tester&gt;"));
        assertTrue(html.contains("Acme &amp; Co"));
        assertTrue(html.contains("Net pay: $737.32"));

        ProDocs.PayInput s = new ProDocs.PayInput();
        s.salaried = true; s.salaryPerPeriod = 2000; s.ficaAuto = false; s.ficaManual = "153"; s.federal = "200";
        ProDocs.PayResult rs = ProDocs.calcPay(s);
        assertEquals(2000.00, rs.gross, 0.001);
        assertEquals(1647.00, rs.net, 0.001);
    }

    @Test public void paystubFilesSaved() throws Exception {
        File ws = Files.createTempDirectory("paystub").toFile();
        ProDocs.PayInput in = new ProDocs.PayInput();
        in.employee = "Sam Jones"; in.hourlyRate = 15; in.regularHours = 10;
        File[] f = ProDocs.savePaystub(ws, in, ProDocs.calcPay(in));
        assertEquals("docs/paystub-sam-jones.html", ws.toURI().relativize(f[0].toURI()).getPath());
        assertTrue(f[1].getName().endsWith(".docx"));
        assertTrue(unzip(Files.readAllBytes(f[1].toPath())).get("word/document.xml").contains("Net pay"));
    }

    @Test public void grantsGovParsing() throws Exception {
        String json = "{\"errorcode\":0,\"msg\":\"Webservice Succeeds\",\"data\":{\"hitCount\":508,\"oppHits\":["
                + "{\"id\":\"334326\",\"number\":\"21-595\",\"title\":\"Tribal Colleges and Universities Program (TCUP)\",\"agencyCode\":\"NSF\",\"agency\":\"U.S. National Science Foundation\",\"openDate\":\"06/24/2021\",\"closeDate\":\"01/11/2027\",\"oppStatus\":\"posted\"}]}}";
        List<GrantLab.Grant> g = GrantLab.parseSearch(json);
        assertEquals(1, g.size());
        assertEquals("21-595", g.get(0).number);
        assertEquals("U.S. National Science Foundation", g.get(0).agency);
        assertEquals("https://www.grants.gov/search-results-detail/334326", g.get(0).link());
        assertEquals(508, GrantLab.hitCount(json));
        assertTrue(GrantLab.describe(g, 508).contains("Closes: 01/11/2027"));
        assertTrue(GrantLab.searchBody("education", 10).contains("\"oppStatuses\":\"forecasted|posted\""));
        String t = GrantLab.offlineTemplate("Helping Hands", "Youth Grant", "HHS", "After-school tutoring", "$25,000");
        for (String h : new String[]{"EXECUTIVE SUMMARY", "STATEMENT OF NEED", "PROJECT PLAN", "BUDGET BREAKDOWN", "EVALUATION PLAN"}) assertTrue(h, t.contains(h));
    }

    @Test public void astrologyJulianDayAndSigns() {
        assertEquals(2451545.0, AstrologyEngine.julianDay(2000, 1, 1, 12), 1e-9);
        assertEquals(2440587.5, AstrologyEngine.julianDay(1970, 1, 1, 0), 1e-9);
        assertEquals(2448088.0, AstrologyEngine.julianDay(1990, 7, 15, 12), 1e-9);
        // Sun: J2000 about 280.4 (Capricorn); 1990-07-15 about 112.7 (Cancer); March equinox 2024 at 0 Aries.
        double sunJ2000 = AstrologyEngine.sunLongitude(2451545.0);
        assertEquals(280.37, sunJ2000, 0.05);
        assertEquals("Capricorn", AstrologyEngine.sign(sunJ2000));
        double sun1990 = AstrologyEngine.sunLongitude(2448088.0);
        assertEquals(112.75, sun1990, 0.05);
        assertEquals("Cancer", AstrologyEngine.sign(sun1990));
        double eq = AstrologyEngine.julianDay(2024, 3, 20, 3.1);
        assertTrue("equinox sun near 0: " + AstrologyEngine.sunLongitude(eq), AstrologyEngine.separation(AstrologyEngine.sunLongitude(eq), 0) < 0.05);
    }

    @Test public void astrologyMoonAndPlanetsAgainstKnownPositions() {
        // J2000.0 geocentric ecliptic longitudes (deg): Moon ~223.3, Mercury ~271.9, Venus ~241.6, Mars ~327.6, Jupiter ~25.3, Saturn ~40.4
        double jd = 2451545.0;
        double[] l = AstrologyEngine.longitudes(jd);
        assertEquals(223.32, l[1], 0.3);
        assertEquals(271.89, l[2], 0.3);
        assertEquals(241.57, l[3], 0.3);
        assertEquals(327.96, l[4], 0.3); // JPL Horizons 327.963
        assertEquals(25.25, l[5], 0.3);
        assertEquals(40.40, l[6], 0.5);
        // Full moon 2024-03-25 07:00 UT: Moon opposite Sun
        double fm = AstrologyEngine.julianDay(2024, 3, 25, 7.0);
        assertEquals(180.0, AstrologyEngine.separation(AstrologyEngine.moonLongitude(fm), AstrologyEngine.sunLongitude(fm)), 0.5);
    }

    @Test public void astrologyAscendantAndChart() {
        // At the moment the vernal point rises, ascendant is 0 Aries. Find LST ~ RAMC where asc = 0 is not trivial; check consistency instead:
        // Greenwich, J2000: GMST ~ 280.46 deg.
        assertEquals(280.4606, AstrologyEngine.gmst(2451545.0), 0.001);
        AstrologyEngine.Chart c = AstrologyEngine.compute("1990-07-15", "06:30", 33.749, -84.388, -4, 1767225600000L);
        // 06:30 EDT = 10:30 UT
        assertEquals(AstrologyEngine.julianDay(1990, 7, 15, 10.5), c.jd, 1e-9);
        assertEquals("Cancer", AstrologyEngine.sign(c.natal[0]));
        assertTrue(c.asc >= 0 && c.asc < 360);
        String r = AstrologyEngine.reading(c);
        assertTrue(r.contains("Rising"));
        assertTrue(r.contains("WHOLE-SIGN HOUSES"));
        assertTrue(r.contains("TODAY'S TRANSITS"));
        assertEquals(7, c.natal.length);
        assertEquals(14.5, AstrologyEngine.parseTime("2:30 PM"), 1e-9);
        assertArrayEquals(new int[]{1990, 7, 15}, AstrologyEngine.parseDate("07/15/1990"));
        assertEquals("Conjunction", AstrologyEngine.aspect(10, 15));
        assertEquals("Trine", AstrologyEngine.aspect(10, 131));
        assertEquals("Opposition", AstrologyEngine.aspect(0, 181));
        assertNull(AstrologyEngine.aspect(0, 45));
        assertEquals("Aries 0\u00B000'", AstrologyEngine.fmt(0));
    }

    @Test public void spacexParsing() throws Exception {
        String latest = "{\"flight_number\":190,\"name\":\"Starlink 15-1\",\"date_utc\":\"2026-12-20T10:00:00.000Z\",\"success\":true,\"upcoming\":false,\"details\":\"Test detail\",\"links\":{\"webcast\":\"https://youtu.be/x\"}}";
        String s = SpaceXLab.parseLatest(latest);
        assertTrue(s.contains("Starlink 15-1"));
        assertTrue(s.contains("Result: success"));
        assertTrue(s.contains("Webcast: https://youtu.be/x"));
        String up = "[{\"name\":\"B\",\"date_unix\":200,\"upcoming\":true},{\"name\":\"A\",\"date_unix\":100,\"upcoming\":true}]";
        String u = SpaceXLab.parseUpcoming(up, 8);
        assertTrue(u.indexOf("A") < u.lastIndexOf("B"));
        String rockets = "[{\"name\":\"Falcon 9\",\"active\":true,\"first_flight\":\"2010-06-04\",\"height\":{\"meters\":70},\"mass\":{\"kg\":549054},\"stages\":2,\"success_rate_pct\":98,\"description\":\"desc\"}]";
        assertTrue(SpaceXLab.parseRockets(rockets).contains("Falcon 9 (active)"));
        String ll = "{\"results\":[{\"name\":\"Falcon 9 Block 5 | Starlink Group 15-21\",\"net\":\"2026-12-26T19:18:00Z\",\"status\":{\"name\":\"Go for Launch\"}}]}";
        String l = SpaceXLab.parseLaunchLibrary(ll, "UPCOMING SPACEX LAUNCHES");
        assertTrue(l.contains("Starlink Group 15-21"));
        assertTrue(l.contains("Go for Launch"));
    }

    @Test public void droneCommandsAndProtocols() throws Exception {
        assertEquals("command", DroneLinkLab.telloCommand(" Command "));
        assertEquals("battery?", DroneLinkLab.telloCommand("battery?"));
        assertEquals("forward 50", DroneLinkLab.telloCommand("forward  50"));
        assertTrue(DroneLinkLab.needsConfirmation("takeoff"));
        assertFalse(DroneLinkLab.needsConfirmation("land"));
        try { DroneLinkLab.telloCommand("forward 5"); fail(); } catch (IllegalArgumentException ok) { }
        try { DroneLinkLab.telloCommand("flip x; rm"); fail(); } catch (IllegalArgumentException ok) { }
        assertEquals("Battery: 87%", DroneLinkLab.describeReply("battery?", "87"));
        assertEquals("example.com", NetProtocolsLab.hostOf("https://Example.com/path?x=1"));
        assertEquals("https://example.com", NetProtocolsLab.normalizeUrl("example.com"));
        String doh = NetProtocolsLab.parseDoh("MX", "{\"Status\":0,\"Answer\":[{\"name\":\"github.com\",\"type\":15,\"TTL\":60,\"data\":\"1 aspmx.l.google.com.\"}]}");
        assertTrue(doh.contains("MX  1 aspmx.l.google.com."));
        assertTrue(NetProtocolsLab.parseDoh("A", "{\"Status\":3}").contains("NXDOMAIN"));
        assertEquals("https://rdap.verisign.com/com/v1/domain/github.com", NetProtocolsLab.rdapUrl("github.com"));
    }

    @Test public void publicCamsAndWindyParsing() throws Exception {
        String w = "{\"webcams\":[{\"title\":\"Times Square\",\"status\":\"active\",\"location\":{\"city\":\"New York\",\"country\":\"United States\"},\"images\":{\"current\":{\"preview\":\"https://img/x.jpg\"}},\"player\":{\"live\":\"https://windy/live\"}}]}";
        List<PublicCamsLab.Cam> c = PublicCamsLab.parseWindy(w);
        assertEquals(1, c.size());
        assertEquals("Times Square", c.get(0).title);
        assertEquals("https://img/x.jpg", c.get(0).image);
        assertEquals("New York, United States", c.get(0).place);
        assertEquals("HLS video", PublicCamsLab.kindOfUrl("https://x/live/stream.m3u8"));
        try { PublicCamsLab.validateUrl("ftp://x"); fail(); } catch (IllegalArgumentException ok) { }
        File ws = Files.createTempDirectory("cams").toFile();
        PublicCamsLab.add(ws, "Dot cam", "https://example.com/cam.jpg");
        assertEquals(1, PublicCamsLab.load(ws).length());
    }

    @Test public void versionAndMenuWiring() throws Exception {
        String g = new String(Files.readAllBytes(new File("build.gradle").isFile() ? new File("build.gradle").toPath() : new File("app/build.gradle").toPath()), StandardCharsets.UTF_8);
        assertTrue(g.contains("versionCode 61"));
        assertTrue(g.contains("versionName '4.9.30'"));
        assertEquals("grants", Features.proSuiteTab("open grants"));
        assertEquals("astro", Features.proSuiteTab("open astrology"));
        assertEquals("drone", Features.proSuiteTab("open drone link"));
        assertEquals("docs", Features.proSuiteTab("open pro suite"));
    }
}
