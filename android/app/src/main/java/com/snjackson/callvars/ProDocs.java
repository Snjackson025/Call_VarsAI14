package com.snjackson.callvars;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * v4.9.29 Pack 3: Docs, Spreadsheets & Paystubs. Real OOXML .docx and .xlsx files (ZIP packages) written on the phone,
 * CSV export, and a real payroll calculator that produces a printable HTML paystub plus a Word copy.
 */
final class ProDocs {
    private ProDocs() {}

    static String xml(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&apos;"); break;
                default:
                    if (c < 0x20 && c != '\t') break; // strip control chars not allowed in XML
                    b.append(c);
            }
        }
        return b.toString();
    }

    static String slug(String s) {
        String t = (s == null ? "" : s).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (t.length() > 48) t = t.substring(0, 48).replaceAll("-+$", "");
        return t.isEmpty() ? "document" : t;
    }

    static final String DECL = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    static final String RELS_NS = "http://schemas.openxmlformats.org/package/2006/relationships";

    static void put(ZipOutputStream z, String name, String content) throws Exception {
        ZipEntry e = new ZipEntry(name);
        z.putNextEntry(e);
        z.write(content.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    // ---------------- Word .docx ----------------

    /** One paragraph: text, and a style: "title", "h1", "h2", "bold", or "" for normal. */
    static final class Para {
        final String text, style;
        Para(String text, String style) { this.text = text; this.style = style; }
    }

    /**
     * Turns plain text into paragraphs. Lines starting with "# " become titles, "## " headings, "### " sub-headings.
     * A line like "**bold**" or an ALL-CAPS short line becomes bold.
     */
    static List<Para> parseDocText(String title, String text) {
        List<Para> out = new ArrayList<>();
        if (title != null && !title.trim().isEmpty()) out.add(new Para(title.trim(), "title"));
        if (text == null) return out;
        for (String raw : text.replace("\r", "").split("\n", -1)) {
            String line = raw;
            String t = line.trim();
            if (t.startsWith("### ")) out.add(new Para(t.substring(4).trim(), "h2"));
            else if (t.startsWith("## ")) out.add(new Para(t.substring(3).trim(), "h1"));
            else if (t.startsWith("# ")) out.add(new Para(t.substring(2).trim(), "title"));
            else if (t.startsWith("**") && t.endsWith("**") && t.length() > 4) out.add(new Para(t.substring(2, t.length() - 2), "bold"));
            else if (t.length() > 2 && t.length() < 70 && t.equals(t.toUpperCase(Locale.ROOT)) && t.matches(".*[A-Z].*") && !t.matches(".*[.!?]$")) out.add(new Para(t, "bold"));
            else if (t.startsWith("- ") || t.startsWith("* ")) out.add(new Para("\u2022 " + t.substring(2), ""));
            else out.add(new Para(line, ""));
        }
        return out;
    }

    static String paragraphXml(Para p) {
        StringBuilder rpr = new StringBuilder();
        String ppr = "";
        switch (p.style) {
            case "title": rpr.append("<w:b/><w:sz w:val=\"40\"/><w:szCs w:val=\"40\"/>"); ppr = "<w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"200\"/></w:pPr>"; break;
            case "h1": rpr.append("<w:b/><w:color w:val=\"1F3864\"/><w:sz w:val=\"30\"/><w:szCs w:val=\"30\"/>"); ppr = "<w:pPr><w:spacing w:before=\"200\" w:after=\"100\"/></w:pPr>"; break;
            case "h2": rpr.append("<w:b/><w:sz w:val=\"26\"/><w:szCs w:val=\"26\"/>"); ppr = "<w:pPr><w:spacing w:before=\"120\" w:after=\"60\"/></w:pPr>"; break;
            case "bold": rpr.append("<w:b/>"); break;
            default: break;
        }
        StringBuilder b = new StringBuilder("<w:p>").append(ppr).append("<w:r>");
        if (rpr.length() > 0) b.append("<w:rPr>").append(rpr).append("</w:rPr>");
        // tabs inside a line become <w:tab/>
        String[] parts = p.text.split("\t", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) b.append("<w:tab/>");
            b.append("<w:t xml:space=\"preserve\">").append(xml(parts[i])).append("</w:t>");
        }
        return b.append("</w:r></w:p>").toString();
    }

    static byte[] docxBytes(List<Para> paras) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(bos);
        put(z, "[Content_Types].xml", DECL + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                + "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>"
                + "</Types>");
        put(z, "_rels/.rels", DECL + "<Relationships xmlns=\"" + RELS_NS + "\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
                + "</Relationships>");
        put(z, "word/_rels/document.xml.rels", DECL + "<Relationships xmlns=\"" + RELS_NS + "\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>");
        put(z, "word/styles.xml", DECL + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr></w:rPrDefault></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style></w:styles>");
        put(z, "docProps/core.xml", DECL + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:creator>CallVarsAI214</dc:creator></cp:coreProperties>");
        StringBuilder d = new StringBuilder(DECL + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
        for (Para p : paras) d.append(paragraphXml(p));
        d.append("<w:sectPr><w:pgSz w:w=\"12240\" w:h=\"15840\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr>");
        d.append("</w:body></w:document>");
        put(z, "word/document.xml", d.toString());
        z.close();
        return bos.toByteArray();
    }

    static File docsDir(File ws) { File d = new File(ws, "docs"); d.mkdirs(); return d; }

    static File unique(File dir, String base, String ext) {
        File f = new File(dir, base + ext);
        for (int i = 2; f.exists(); i++) f = new File(dir, base + "-" + i + ext);
        return f;
    }

    static void writeBytes(File f, byte[] b) throws Exception {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(b); }
        if (!tmp.renameTo(f)) { try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); } tmp.delete(); }
    }

    static File saveDocx(File ws, String sub, String name, String title, String text) throws Exception {
        File dir = new File(ws, sub); dir.mkdirs();
        File f = unique(dir, slug(name == null || name.trim().isEmpty() ? title : name), ".docx");
        writeBytes(f, docxBytes(parseDocText(title, text)));
        return f;
    }

    // ---------------- Spreadsheet .xlsx / .csv ----------------

    /** Splits table text into rows. Separator: tab if any line has a tab, else "|" if lines contain pipes, else comma (quotes respected). */
    static List<List<String>> parseTable(String text) {
        List<List<String>> rows = new ArrayList<>();
        if (text == null) return rows;
        String t = text.replace("\r", "");
        boolean tab = t.contains("\t");
        boolean pipe = !tab && t.contains("|");
        for (String line : t.split("\n", -1)) {
            if (line.trim().isEmpty()) continue;
            List<String> row = new ArrayList<>();
            if (tab) { for (String c : line.split("\t", -1)) row.add(c.trim()); }
            else if (pipe) {
                String l = line.trim();
                if (l.startsWith("|")) l = l.substring(1);
                if (l.endsWith("|")) l = l.substring(0, l.length() - 1);
                if (l.matches("[\\s|:\\-]+")) continue; // markdown separator row
                for (String c : l.split("\\|", -1)) row.add(c.trim());
            } else row.addAll(splitCsv(line));
            rows.add(row);
        }
        return rows;
    }

    static List<String> splitCsv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (q) {
                if (c == '"') { if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; } else q = false; }
                else cur.append(c);
            } else if (c == '"') q = true;
            else if (c == ',') { out.add(cur.toString().trim()); cur.setLength(0); }
            else cur.append(c);
        }
        out.add(cur.toString().trim());
        return out;
    }

    static String colName(int i) {
        StringBuilder s = new StringBuilder();
        i++;
        while (i > 0) { int r = (i - 1) % 26; s.insert(0, (char) ('A' + r)); i = (i - 1) / 26; }
        return s.toString();
    }

    static boolean isNumber(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (!t.matches("-?(\\d+\\.?\\d*|\\.\\d+)")) return false;
        // keep leading zeros (zip codes, ids) as text
        return !(t.length() > 1 && t.startsWith("0") && !t.startsWith("0."));
    }

    static byte[] xlsxBytes(List<List<String>> rows, String sheetName) throws Exception {
        String sn = sheetName == null || sheetName.trim().isEmpty() ? "Sheet1" : sheetName.trim().replaceAll("[\\\\/?*\\[\\]:]", " ");
        if (sn.length() > 31) sn = sn.substring(0, 31);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(bos);
        put(z, "[Content_Types].xml", DECL + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "</Types>");
        put(z, "_rels/.rels", DECL + "<Relationships xmlns=\"" + RELS_NS + "\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>");
        put(z, "xl/_rels/workbook.xml.rels", DECL + "<Relationships xmlns=\"" + RELS_NS + "\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>");
        put(z, "xl/workbook.xml", DECL + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheets><sheet name=\"" + xml(sn) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        put(z, "xl/styles.xml", DECL + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
                + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/></cellXfs>"
                + "</styleSheet>");
        StringBuilder s = new StringBuilder(DECL + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        for (int r = 0; r < rows.size(); r++) {
            s.append("<row r=\"").append(r + 1).append("\">");
            List<String> row = rows.get(r);
            for (int c = 0; c < row.size(); c++) {
                String v = row.get(c);
                String ref = colName(c) + (r + 1);
                String st = r == 0 ? " s=\"1\"" : "";
                if (r > 0 && isNumber(v)) s.append("<c r=\"").append(ref).append("\"").append(st).append("><v>").append(v.trim()).append("</v></c>");
                else s.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"").append(st).append("><is><t xml:space=\"preserve\">").append(xml(v)).append("</t></is></c>");
            }
            s.append("</row>");
        }
        s.append("</sheetData></worksheet>");
        put(z, "xl/worksheets/sheet1.xml", s.toString());
        z.close();
        return bos.toByteArray();
    }

    static String csvCell(String v) {
        if (v == null) return "";
        return v.contains(",") || v.contains("\"") || v.contains("\n") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    static String toCsv(List<List<String>> rows) {
        StringBuilder b = new StringBuilder();
        for (List<String> r : rows) {
            for (int i = 0; i < r.size(); i++) { if (i > 0) b.append(','); b.append(csvCell(r.get(i))); }
            b.append("\r\n");
        }
        return b.toString();
    }

    static File saveXlsx(File ws, String name, List<List<String>> rows) throws Exception {
        File f = unique(docsDir(ws), slug(name), ".xlsx");
        writeBytes(f, xlsxBytes(rows, name));
        return f;
    }

    static File saveCsv(File ws, String name, List<List<String>> rows) throws Exception {
        File f = unique(docsDir(ws), slug(name), ".csv");
        writeBytes(f, toCsv(rows).getBytes(StandardCharsets.UTF_8));
        return f;
    }

    // ---------------- Paystub ----------------

    static final class PayInput {
        String employee = "", employer = "", periodStart = "", periodEnd = "", payDate = "";
        boolean salaried = false;
        double hourlyRate, regularHours, overtimeHours, overtimeMultiplier = 1.5, salaryPerPeriod;
        String federal = "0", state = "0", other = "0";
        boolean ficaAuto = true;
        String ficaManual = "0";
        double ytdGrossBefore, ytdDeductionsBefore;
    }

    static final class PayResult {
        double regularPay, overtimePay, gross, federal, state, socialSecurity, medicare, fica, other, totalDeductions, net;
        double ytdGross, ytdDeductions, ytdNet;
    }

    static double money(String s) {
        if (s == null) return 0;
        String t = s.trim().replace("$", "").replace(",", "").replace("%", "");
        if (t.isEmpty()) return 0;
        try { return Double.parseDouble(t); } catch (Exception e) { throw new IllegalArgumentException("\"" + s + "\" is not a number."); }
    }

    static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    /** A deduction entered as "25" (dollars) or "10%" (percent of gross). */
    static double deduction(String s, double gross) {
        if (s == null || s.trim().isEmpty()) return 0;
        double v = money(s);
        if (v < 0) throw new IllegalArgumentException("Deductions cannot be negative.");
        return round2(s.contains("%") ? gross * v / 100.0 : v);
    }

    static final double SS_RATE = 0.062, MEDICARE_RATE = 0.0145;

    static PayResult calcPay(PayInput in) {
        PayResult r = new PayResult();
        if (in.salaried) {
            if (in.salaryPerPeriod < 0) throw new IllegalArgumentException("Salary cannot be negative.");
            r.regularPay = round2(in.salaryPerPeriod);
        } else {
            if (in.hourlyRate < 0 || in.regularHours < 0 || in.overtimeHours < 0) throw new IllegalArgumentException("Rate and hours cannot be negative.");
            r.regularPay = round2(in.hourlyRate * in.regularHours);
            double mult = in.overtimeMultiplier <= 0 ? 1.5 : in.overtimeMultiplier;
            r.overtimePay = round2(in.hourlyRate * mult * in.overtimeHours);
        }
        r.gross = round2(r.regularPay + r.overtimePay);
        r.federal = deduction(in.federal, r.gross);
        r.state = deduction(in.state, r.gross);
        if (in.ficaAuto) {
            r.socialSecurity = round2(r.gross * SS_RATE);
            r.medicare = round2(r.gross * MEDICARE_RATE);
            r.fica = round2(r.socialSecurity + r.medicare);
        } else {
            r.fica = deduction(in.ficaManual, r.gross);
        }
        r.other = deduction(in.other, r.gross);
        r.totalDeductions = round2(r.federal + r.state + r.fica + r.other);
        r.net = round2(r.gross - r.totalDeductions);
        r.ytdGross = round2(in.ytdGrossBefore + r.gross);
        r.ytdDeductions = round2(in.ytdDeductionsBefore + r.totalDeductions);
        r.ytdNet = round2(r.ytdGross - r.ytdDeductions);
        return r;
    }

    static String usd(double v) {
        String s = String.format(Locale.US, "%,.2f", Math.abs(v));
        return (v < 0 ? "-$" : "$") + s;
    }

    static String h(String s) { return xml(s); }

    static String paystubHtml(PayInput in, PayResult r) {
        StringBuilder b = new StringBuilder();
        b.append("<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n<title>Paystub - ")
         .append(h(in.employee)).append("</title>\n<style>body{font-family:Arial,Helvetica,sans-serif;color:#000;background:#fff;margin:24px}")
         .append("h1{font-size:26px;margin:0 0 4px}.muted{color:#333}table{border-collapse:collapse;width:100%;margin-top:12px}")
         .append("th,td{border:1px solid #000;padding:8px;font-size:16px;text-align:left}th{background:#e5e7eb}td.n,th.n{text-align:right}")
         .append(".net{font-size:22px;font-weight:bold;margin-top:14px;border:3px solid #000;padding:10px;display:inline-block}")
         .append(".note{margin-top:18px;font-size:13px;color:#333}</style></head><body>\n");
        b.append("<h1>Earnings Statement (Paystub)</h1>\n");
        b.append("<div class=\"muted\">").append(h(in.employer.isEmpty() ? "Employer" : in.employer)).append("</div>\n");
        b.append("<table><tr><th>Employee</th><td>").append(h(in.employee)).append("</td><th>Pay period</th><td>")
         .append(h(in.periodStart)).append(in.periodEnd.isEmpty() ? "" : " to " + h(in.periodEnd)).append("</td></tr>");
        b.append("<tr><th>Pay date</th><td>").append(h(in.payDate)).append("</td><th>Pay type</th><td>").append(in.salaried ? "Salary" : "Hourly").append("</td></tr></table>\n");
        b.append("<table><tr><th>Earnings</th><th class=\"n\">Rate</th><th class=\"n\">Hours</th><th class=\"n\">Amount</th><th class=\"n\">YTD</th></tr>");
        if (in.salaried) {
            b.append("<tr><td>Salary</td><td class=\"n\">").append(usd(in.salaryPerPeriod)).append("</td><td class=\"n\">-</td><td class=\"n\">").append(usd(r.regularPay)).append("</td><td class=\"n\"></td></tr>");
        } else {
            b.append("<tr><td>Regular</td><td class=\"n\">").append(usd(in.hourlyRate)).append("</td><td class=\"n\">").append(String.format(Locale.US, "%.2f", in.regularHours)).append("</td><td class=\"n\">").append(usd(r.regularPay)).append("</td><td class=\"n\"></td></tr>");
            if (in.overtimeHours > 0) b.append("<tr><td>Overtime (x").append(String.format(Locale.US, "%.2f", in.overtimeMultiplier <= 0 ? 1.5 : in.overtimeMultiplier)).append(")</td><td class=\"n\">")
                    .append(usd(in.hourlyRate * (in.overtimeMultiplier <= 0 ? 1.5 : in.overtimeMultiplier))).append("</td><td class=\"n\">").append(String.format(Locale.US, "%.2f", in.overtimeHours)).append("</td><td class=\"n\">").append(usd(r.overtimePay)).append("</td><td class=\"n\"></td></tr>");
        }
        b.append("<tr><th>Gross pay</th><td></td><td></td><th class=\"n\">").append(usd(r.gross)).append("</th><th class=\"n\">").append(usd(r.ytdGross)).append("</th></tr></table>\n");
        b.append("<table><tr><th>Deductions</th><th class=\"n\">Amount</th></tr>");
        b.append("<tr><td>Federal income tax</td><td class=\"n\">").append(usd(r.federal)).append("</td></tr>");
        b.append("<tr><td>State income tax</td><td class=\"n\">").append(usd(r.state)).append("</td></tr>");
        if (in.ficaAuto) {
            b.append("<tr><td>Social Security (6.2%)</td><td class=\"n\">").append(usd(r.socialSecurity)).append("</td></tr>");
            b.append("<tr><td>Medicare (1.45%)</td><td class=\"n\">").append(usd(r.medicare)).append("</td></tr>");
        } else b.append("<tr><td>FICA</td><td class=\"n\">").append(usd(r.fica)).append("</td></tr>");
        b.append("<tr><td>Other deductions</td><td class=\"n\">").append(usd(r.other)).append("</td></tr>");
        b.append("<tr><th>Total deductions</th><th class=\"n\">").append(usd(r.totalDeductions)).append("</th></tr></table>\n");
        b.append("<div class=\"net\">Net pay: ").append(usd(r.net)).append("</div>\n");
        b.append("<table><tr><th>Year to date</th><th class=\"n\">Gross</th><th class=\"n\">Deductions</th><th class=\"n\">Net</th></tr><tr><td>YTD totals</td><td class=\"n\">")
         .append(usd(r.ytdGross)).append("</td><td class=\"n\">").append(usd(r.ytdDeductions)).append("</td><td class=\"n\">").append(usd(r.ytdNet)).append("</td></tr></table>\n");
        b.append("<p class=\"note\">Calculated by CallVarsAI214 from the amounts entered. Tax withholding amounts are the ones you entered; check them against your payroll records.</p>\n</body></html>\n");
        return b.toString();
    }

    static List<Para> paystubParas(PayInput in, PayResult r) {
        List<Para> p = new ArrayList<>();
        p.add(new Para("Earnings Statement (Paystub)", "title"));
        p.add(new Para("Employer: " + in.employer, "bold"));
        p.add(new Para("Employee: " + in.employee, ""));
        p.add(new Para("Pay period: " + in.periodStart + (in.periodEnd.isEmpty() ? "" : " to " + in.periodEnd) + "    Pay date: " + in.payDate, ""));
        p.add(new Para("Earnings", "h1"));
        if (in.salaried) p.add(new Para("Salary: " + usd(r.regularPay), ""));
        else {
            p.add(new Para("Regular: " + String.format(Locale.US, "%.2f", in.regularHours) + " h x " + usd(in.hourlyRate) + " = " + usd(r.regularPay), ""));
            if (in.overtimeHours > 0) p.add(new Para("Overtime: " + String.format(Locale.US, "%.2f", in.overtimeHours) + " h x " + usd(in.hourlyRate) + " x "
                    + String.format(Locale.US, "%.2f", in.overtimeMultiplier <= 0 ? 1.5 : in.overtimeMultiplier) + " = " + usd(r.overtimePay), ""));
        }
        p.add(new Para("Gross pay: " + usd(r.gross), "bold"));
        p.add(new Para("Deductions", "h1"));
        p.add(new Para("Federal income tax: " + usd(r.federal), ""));
        p.add(new Para("State income tax: " + usd(r.state), ""));
        if (in.ficaAuto) {
            p.add(new Para("Social Security (6.2%): " + usd(r.socialSecurity), ""));
            p.add(new Para("Medicare (1.45%): " + usd(r.medicare), ""));
        } else p.add(new Para("FICA: " + usd(r.fica), ""));
        p.add(new Para("Other deductions: " + usd(r.other), ""));
        p.add(new Para("Total deductions: " + usd(r.totalDeductions), "bold"));
        p.add(new Para("Net pay: " + usd(r.net), "h1"));
        p.add(new Para("Year to date", "h1"));
        p.add(new Para("YTD gross: " + usd(r.ytdGross) + "    YTD deductions: " + usd(r.ytdDeductions) + "    YTD net: " + usd(r.ytdNet), ""));
        p.add(new Para("Calculated by CallVarsAI214 from the amounts entered. Tax withholding amounts are the ones you entered; check them against your payroll records.", ""));
        return p;
    }

    static String paystubSummary(PayResult r) {
        return "Gross pay: " + usd(r.gross) + "\nTotal deductions: " + usd(r.totalDeductions) + "\nNet pay: " + usd(r.net)
                + "\nYTD gross: " + usd(r.ytdGross) + "   YTD net: " + usd(r.ytdNet);
    }

    /** Saves docs/paystub-<slug>.html and docs/paystub-<slug>.docx. Returns {html, docx}. */
    static File[] savePaystub(File ws, PayInput in, PayResult r) throws Exception {
        String base = "paystub-" + slug(in.employee.isEmpty() ? "employee" : in.employee) + (in.payDate.isEmpty() ? "" : "-" + slug(in.payDate));
        File html = unique(docsDir(ws), base, ".html");
        File docx = new File(docsDir(ws), html.getName().replace(".html", ".docx"));
        writeBytes(html, paystubHtml(in, r).getBytes(StandardCharsets.UTF_8));
        writeBytes(docx, docxBytes(paystubParas(in, r)));
        return new File[]{html, docx};
    }

    static String mimeOf(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (n.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (n.endsWith(".csv")) return "text/csv";
        if (n.endsWith(".html")) return "text/html";
        if (n.endsWith(".txt") || n.endsWith(".md")) return "text/plain";
        return "application/octet-stream";
    }
}
