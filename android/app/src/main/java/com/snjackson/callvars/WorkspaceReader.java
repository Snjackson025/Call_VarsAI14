package com.snjackson.callvars;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * v4.9.30: reads workspace files of ANY size. No file is ever refused for being big.
 * Text, code, CSV, JSON, logs, PDF, DOCX and XLSX are read in windows (chunks) with metadata saying how to read more.
 * Images, video and audio return metadata; the caller shows them in chat and sends a vision copy to the AI.
 * Pure JVM so unit tests can cover it.
 */
final class WorkspaceReader {
    private WorkspaceReader() {}

    /** Characters per chunk window. Generous: most documents fit in one chunk. */
    static final int CHUNK_CHARS = 24000;
    /** When a file needs more than one chunk, up to this many chunks are returned together automatically. */
    static final int AUTO_CHUNKS = 3;

    enum Type { IMAGE, VIDEO, AUDIO, PDF, DOCX, XLSX, TEXT, BINARY }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static Type typeOf(File f) {
        String e = ext(f.getName());
        switch (e) {
            case "png": case "jpg": case "jpeg": case "webp": case "gif": case "bmp": case "heic": case "heif": return Type.IMAGE;
            case "mp4": case "mov": case "webm": case "mkv": case "3gp": case "m4v": case "avi": return Type.VIDEO;
            case "wav": case "mp3": case "m4a": case "aac": case "ogg": case "flac": case "opus": return Type.AUDIO;
            case "pdf": return Type.PDF;
            case "docx": return Type.DOCX;
            case "xlsx": case "xlsm": return Type.XLSX;
        }
        // Sniff magic bytes for files without a known extension.
        byte[] h = head(f, 16);
        if (h.length >= 4) {
            if ((h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return Type.IMAGE;
            if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8) return Type.IMAGE;
            if (h[0] == 'G' && h[1] == 'I' && h[2] == 'F') return Type.IMAGE;
            if (h[0] == 'B' && h[1] == 'M') return Type.IMAGE;
            if (h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W' && h[9] == 'E') return Type.IMAGE;
            if (h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F') return Type.PDF;
        }
        return looksBinary(f) ? Type.BINARY : Type.TEXT;
    }

    static byte[] head(File f, int n) {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] b = new byte[(int) Math.min(n, r.length())];
            r.readFully(b);
            return b;
        } catch (Exception e) { return new byte[0]; }
    }

    static boolean looksBinary(File f) {
        byte[] h = head(f, 4096);
        if (h.length == 0) return false;
        int odd = 0;
        for (byte b : h) {
            int v = b & 0xFF;
            if (v == 0) return true;
            if (v < 9 || (v > 13 && v < 32)) odd++;
        }
        return odd > h.length / 10;
    }

    static String human(long b) {
        if (b < 1024) return b + " bytes";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.US, "%.2f MB", b / 1048576.0);
        return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
    }

    /** Full readable text of a document (streamed for plain text is not needed: callers window it). */
    static String documentText(File f, Type t) throws Exception {
        switch (t) {
            case DOCX: return docxText(f);
            case XLSX: return xlsxText(f);
            case PDF: return pdfText(f);
            default: return new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        }
    }

    /**
     * Windows text. chunk is 1-based; 0 means "start": returns the whole text when it fits in AUTO_CHUNKS windows,
     * otherwise the first AUTO_CHUNKS windows plus instructions. offset (characters) wins when >= 0.
     */
    static String window(String label, String text, int chunk, long offset) {
        int len = text.length();
        int total = Math.max(1, (len + CHUNK_CHARS - 1) / CHUNK_CHARS);
        StringBuilder sb = new StringBuilder();
        int start, end;
        if (offset >= 0) {
            start = (int) Math.min(offset, len);
            end = Math.min(len, start + CHUNK_CHARS);
            sb.append("[").append(label).append(": ").append(len).append(" characters, ").append(total).append(" chunks of ")
              .append(CHUNK_CHARS).append(". Showing characters ").append(start).append(" to ").append(end).append(".]\n");
        } else if (chunk <= 0) {
            start = 0;
            end = total <= AUTO_CHUNKS ? len : Math.min(len, AUTO_CHUNKS * CHUNK_CHARS);
            sb.append("[").append(label).append(": ").append(len).append(" characters, ").append(total).append(" chunk")
              .append(total == 1 ? "" : "s").append(". Showing characters 0 to ").append(end).append(".]\n");
        } else {
            int c = Math.min(chunk, total);
            start = (c - 1) * CHUNK_CHARS;
            end = Math.min(len, start + CHUNK_CHARS);
            sb.append("[").append(label).append(": ").append(len).append(" characters, ").append(total).append(" chunks. Chunk ")
              .append(c).append(" of ").append(total).append(", characters ").append(start).append(" to ").append(end).append(".]\n");
        }
        sb.append(text, start, end);
        if (end < len) {
            int nextChunk = end / CHUNK_CHARS + 1;
            sb.append("\n[More of this file remains. Call read_file again with chunk=").append(nextChunk)
              .append(" (or offset=").append(end).append(") to continue. Never refuse a file for its size.]");
        } else if (start > 0 || len > 0) {
            sb.append("\n[End of file.]");
        }
        return sb.toString();
    }

    // ---------------- Office documents ----------------

    static String zipEntry(ZipFile z, String name) throws Exception {
        ZipEntry e = z.getEntry(name);
        if (e == null) return null;
        try (InputStream in = z.getInputStream(e)) { return new String(readAll(in), StandardCharsets.UTF_8); }
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }

    static String unescape(String s) {
        if (s.indexOf('&') < 0) return s;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') {
                int semi = s.indexOf(';', i);
                if (semi > i && semi - i <= 10) {
                    String ent = s.substring(i + 1, semi);
                    try {
                        if (ent.startsWith("#x")) { sb.appendCodePoint(Integer.parseInt(ent.substring(2), 16)); i = semi; continue; }
                        if (ent.startsWith("#")) { sb.appendCodePoint(Integer.parseInt(ent.substring(1))); i = semi; continue; }
                        switch (ent) {
                            case "amp": sb.append('&'); i = semi; continue;
                            case "lt": sb.append('<'); i = semi; continue;
                            case "gt": sb.append('>'); i = semi; continue;
                            case "quot": sb.append('"'); i = semi; continue;
                            case "apos": sb.append('\''); i = semi; continue;
                        }
                    } catch (Exception ignored) { }
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    static String docxText(File f) throws Exception {
        try (ZipFile z = new ZipFile(f)) {
            String xml = zipEntry(z, "word/document.xml");
            if (xml == null) return "";
            return xmlToText(xml);
        }
    }

    static String xmlToText(String xml) {
        String s = xml.replaceAll("(?s)<w:tab[^>]*/>", "\t")
                .replaceAll("(?s)<w:br[^>]*/>", "\n")
                .replaceAll("</w:p>", "\n")
                .replaceAll("</w:tc>", "\t")
                .replaceAll("</w:tr>", "\n")
                .replaceAll("(?s)<[^>]+>", "");
        return unescape(s).replaceAll("\n{3,}", "\n\n").trim();
    }

    static String xlsxText(File f) throws Exception {
        try (ZipFile z = new ZipFile(f)) {
            List<String> shared = new ArrayList<>();
            String ss = zipEntry(z, "xl/sharedStrings.xml");
            if (ss != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?s)<si>(.*?)</si>").matcher(ss);
                while (m.find()) shared.add(unescape(m.group(1).replaceAll("(?s)<[^>]+>", "")));
            }
            StringBuilder out = new StringBuilder();
            List<String> sheets = new ArrayList<>();
            java.util.Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName();
                if (n.startsWith("xl/worksheets/") && n.endsWith(".xml")) sheets.add(n);
            }
            java.util.Collections.sort(sheets);
            for (String sh : sheets) {
                out.append("== ").append(sh.substring(sh.lastIndexOf('/') + 1)).append(" ==\n");
                String xml = zipEntry(z, sh);
                if (xml == null) continue;
                java.util.regex.Matcher row = java.util.regex.Pattern.compile("(?s)<row[^>]*>(.*?)</row>").matcher(xml);
                while (row.find()) {
                    java.util.regex.Matcher c = java.util.regex.Pattern.compile("(?s)<c([^>]*)>(.*?)</c>").matcher(row.group(1));
                    StringBuilder line = new StringBuilder();
                    while (c.find()) {
                        String attrs = c.group(1), body = c.group(2);
                        String v = "";
                        java.util.regex.Matcher vm = java.util.regex.Pattern.compile("(?s)<v>(.*?)</v>").matcher(body);
                        java.util.regex.Matcher tm = java.util.regex.Pattern.compile("(?s)<t[^>]*>(.*?)</t>").matcher(body);
                        if (tm.find()) v = unescape(tm.group(1));
                        else if (vm.find()) {
                            v = vm.group(1);
                            if (attrs.contains("t=\"s\"")) {
                                try { int idx = Integer.parseInt(v.trim()); if (idx >= 0 && idx < shared.size()) v = shared.get(idx); } catch (Exception ignored) { }
                            }
                        }
                        if (line.length() > 0) line.append('\t');
                        line.append(v);
                    }
                    out.append(line).append('\n');
                }
            }
            return out.toString().trim();
        }
    }

    // ---------------- PDF ----------------

    /** Extracts text from a PDF's content streams (Flate or plain). Returns "" for scanned PDFs without a text layer. */
    static String pdfText(File f) throws Exception {
        byte[] all = java.nio.file.Files.readAllBytes(f.toPath());
        String raw = new String(all, StandardCharsets.ISO_8859_1);
        StringBuilder out = new StringBuilder();
        int pos = 0;
        while (true) {
            int s = raw.indexOf("stream", pos);
            if (s < 0) break;
            int dictStart = raw.lastIndexOf("<<", s);
            String dict = dictStart >= 0 ? raw.substring(dictStart, s) : "";
            int start = s + 6;
            if (start < raw.length() && raw.charAt(start) == '\r') start++;
            if (start < raw.length() && raw.charAt(start) == '\n') start++;
            int end = raw.indexOf("endstream", start);
            if (end < 0) break;
            pos = end + 9;
            if (dict.contains("/Image") || dict.contains("/ObjStm") && false) continue;
            byte[] data = java.util.Arrays.copyOfRange(all, start, end);
            if (dict.contains("FlateDecode")) {
                byte[] inf = inflate(data);
                if (inf == null) continue;
                data = inf;
            } else if (dict.contains("/Filter")) {
                continue;
            }
            String content = new String(data, StandardCharsets.ISO_8859_1);
            if (!content.contains("Tj") && !content.contains("TJ")) continue;
            out.append(contentText(content)).append('\n');
        }
        return out.toString().replaceAll("[ \\t]+\n", "\n").replaceAll("\n{3,}", "\n\n").trim();
    }

    static byte[] inflate(byte[] data) {
        try {
            Inflater inf = new Inflater();
            inf.setInput(data);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            while (!inf.finished()) {
                int n = inf.inflate(b);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                o.write(b, 0, n);
            }
            inf.end();
            return o.toByteArray();
        } catch (Exception e) { return null; }
    }

    /** Pulls strings out of PDF text operators. */
    static String contentText(String c) {
        StringBuilder sb = new StringBuilder();
        int i = 0, n = c.length();
        while (i < n) {
            char ch = c.charAt(i);
            if (ch == '(') {
                StringBuilder s = new StringBuilder();
                int depth = 1;
                i++;
                while (i < n && depth > 0) {
                    char d = c.charAt(i);
                    if (d == '\\' && i + 1 < n) {
                        char e = c.charAt(++i);
                        switch (e) {
                            case 'n': s.append('\n'); break;
                            case 'r': break;
                            case 't': s.append('\t'); break;
                            case 'b': case 'f': break;
                            case '\n': break;
                            default:
                                if (e >= '0' && e <= '7') {
                                    int v = e - '0', k = 0;
                                    while (k < 2 && i + 1 < n && c.charAt(i + 1) >= '0' && c.charAt(i + 1) <= '7') { v = v * 8 + (c.charAt(++i) - '0'); k++; }
                                    s.append((char) v);
                                } else s.append(e);
                        }
                    } else if (d == '(') { depth++; s.append(d); }
                    else if (d == ')') { depth--; if (depth > 0) s.append(d); }
                    else s.append(d);
                    i++;
                }
                sb.append(s);
            } else if (ch == '<' && i + 1 < n && c.charAt(i + 1) != '<') {
                int e = c.indexOf('>', i);
                if (e < 0) break;
                String hex = c.substring(i + 1, e).replaceAll("\\s", "");
                if (hex.length() % 2 == 1) hex += "0";
                boolean utf16 = hex.startsWith("FEFF");
                for (int k = utf16 ? 4 : 0; k + 1 < hex.length(); k += utf16 ? 4 : 2) {
                    try {
                        int v = Integer.parseInt(hex.substring(k, k + (utf16 ? 4 : 2)), 16);
                        if (v >= 32 || v == 10 || v == 9) sb.append((char) v);
                    } catch (Exception ignored) { }
                }
                i = e + 1;
            } else {
                if ((ch == 'T' && i + 1 < n && (c.charAt(i + 1) == 'd' || c.charAt(i + 1) == 'D' || c.charAt(i + 1) == '*')) || ch == '\'' || ch == '"') {
                    if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                }
                i++;
            }
        }
        return sb.toString();
    }

    // ---------------- Image dimensions (no decoding, safe for huge photos) ----------------

    static int[] imageSize(File f) {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] h = new byte[(int) Math.min(64, r.length())];
            r.readFully(h);
            if (h.length >= 24 && (h[0] & 0xFF) == 0x89 && h[1] == 'P') return new int[]{be(h, 16), be(h, 20)};
            if (h.length >= 10 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F') return new int[]{le16(h, 6), le16(h, 8)};
            if (h.length >= 26 && h[0] == 'B' && h[1] == 'M') return new int[]{le32(h, 18), Math.abs(le32(h, 22))};
            if (h.length >= 30 && h[0] == 'R' && h[1] == 'I' && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') {
                if (h[12] == 'V' && h[13] == 'P' && h[14] == '8' && h[15] == 'X') return new int[]{1 + ((h[24] & 0xFF) | (h[25] & 0xFF) << 8 | (h[26] & 0xFF) << 16), 1 + ((h[27] & 0xFF) | (h[28] & 0xFF) << 8 | (h[29] & 0xFF) << 16)};
                if (h[12] == 'V' && h[13] == 'P' && h[14] == '8' && h[15] == ' ') return new int[]{le16(h, 26) & 0x3FFF, le16(h, 28) & 0x3FFF};
                if (h[12] == 'V' && h[13] == 'P' && h[14] == '8' && h[15] == 'L') { int b0 = h[21] & 0xFF, b1 = h[22] & 0xFF, b2 = h[23] & 0xFF, b3 = h[24] & 0xFF; return new int[]{1 + (((b1 & 0x3F) << 8) | b0), 1 + (((b3 & 0x0F) << 10) | (b2 << 2) | ((b1 & 0xC0) >> 6))}; }
            }
            if (h.length >= 2 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8) {
                long p = 2, len = r.length();
                while (p + 4 < len) {
                    r.seek(p);
                    int m1 = r.read(), m2 = r.read();
                    if (m1 != 0xFF) { p++; continue; }
                    if (m2 == 0xFF) { p++; continue; }
                    int segLen = r.readUnsignedShort();
                    if ((m2 >= 0xC0 && m2 <= 0xCF) && m2 != 0xC4 && m2 != 0xC8 && m2 != 0xCC) {
                        r.read();
                        int hh = r.readUnsignedShort(), ww = r.readUnsignedShort();
                        return new int[]{ww, hh};
                    }
                    if (m2 == 0xDA) break;
                    p += 2 + segLen;
                }
            }
        } catch (Exception ignored) { }
        return new int[]{0, 0};
    }

    static int be(byte[] b, int i) { return (b[i] & 0xFF) << 24 | (b[i + 1] & 0xFF) << 16 | (b[i + 2] & 0xFF) << 8 | (b[i + 3] & 0xFF); }
    static int le16(byte[] b, int i) { return (b[i] & 0xFF) | (b[i + 1] & 0xFF) << 8; }
    static int le32(byte[] b, int i) { return (b[i] & 0xFF) | (b[i + 1] & 0xFF) << 8 | (b[i + 2] & 0xFF) << 16 | (b[i + 3] & 0xFF) << 24; }
}
