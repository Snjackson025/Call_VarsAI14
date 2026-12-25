package com.snjackson.callvars;

import org.junit.Test;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

/** v4.9.30: no file-size limits, no prompt caps, persistent memory, photo enhancement that keeps the source. */
public class LimitsMemoryVisionTest {
    static File tmpDir() throws Exception { File d = Files.createTempDirectory("cv430").toFile(); d.deleteOnExit(); return d; }

    static String src(String rel) throws Exception {
        File f = new File("src/main/java/com/snjackson/callvars/" + rel);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test public void multiMegabyteTextFileReadsInChunksWithoutTooBig() throws Exception {
        StringBuilder sb = new StringBuilder();
        int lines = 0;
        while (sb.length() < 3_000_000) { sb.append("line ").append(lines++).append(" the quick brown fox jumps over the lazy dog\n"); }
        File f = new File(tmpDir(), "big-screenplay.txt");
        Files.write(f.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        assertTrue(f.length() > 400_000);
        assertEquals(WorkspaceReader.Type.TEXT, WorkspaceReader.typeOf(f));
        String text = WorkspaceReader.documentText(f, WorkspaceReader.Type.TEXT);
        String first = WorkspaceReader.window("big-screenplay.txt", text, 0, -1);
        assertFalse(first.toLowerCase().contains("too big"));
        assertTrue(first.contains("characters"));
        assertTrue(first.contains("chunk="));
        int total = (text.length() + WorkspaceReader.CHUNK_CHARS - 1) / WorkspaceReader.CHUNK_CHARS;
        assertTrue(total > 10);
        // Walk every chunk and rebuild the file exactly.
        StringBuilder rebuilt = new StringBuilder();
        for (int c = 1; c <= total; c++) {
            String w = WorkspaceReader.window("big", text, c, -1);
            assertTrue(w.contains("Chunk " + c + " of " + total));
            int nl = w.indexOf('\n');
            String body = w.substring(nl + 1);
            int tail = body.lastIndexOf("\n[More of this file remains.");
            if (tail < 0) tail = body.lastIndexOf("\n[End of file.]");
            rebuilt.append(body, 0, tail);
        }
        assertEquals(text, rebuilt.toString());
        String off = WorkspaceReader.window("big", text, 0, 2_500_000);
        assertTrue(off.contains("Showing characters 2500000"));
    }

    @Test public void toolsNoLongerRefuseBigFiles() throws Exception {
        String tools = src("Tools.java");
        assertFalse(tools.contains("too big to read as text"));
        assertFalse(tools.contains("400_000"));
        assertTrue(tools.contains("\"chunk\""));
        String main = src("MainActivity.java");
        assertFalse(main.contains("that file is over 2 MB"));
        assertFalse(main.contains("that audio is over 24 MB"));
    }

    @Test public void largeImageIsRecognizedAndMeasuredWithoutDecoding() throws Exception {
        File f = new File(tmpDir(), "photo-big.png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R'});
            o.write(new byte[]{0, 0, 0x17, 0x70, 0, 0, 0x0F, (byte) 0xA0});   // 6000 x 4000
            byte[] pad = new byte[1 << 20];
            for (int i = 0; i < 21; i++) o.write(pad);   // ~21 MB photo
        }
        assertTrue(f.length() > 20_000_000);
        assertEquals(WorkspaceReader.Type.IMAGE, WorkspaceReader.typeOf(f));
        assertArrayEquals(new int[]{6000, 4000}, WorkspaceReader.imageSize(f));
        File b = new File(tmpDir(), "scan.bmp");
        Files.write(b.toPath(), new byte[]{'B', 'M', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 40, 0, 0, 0, 100, 0, 0, 0, 50, 0, 0, 0});
        assertEquals(WorkspaceReader.Type.IMAGE, WorkspaceReader.typeOf(b));
        assertArrayEquals(new int[]{100, 50}, WorkspaceReader.imageSize(b));
    }

    @Test public void readingOrShowingImagesDisplaysThemAndAttachesVision() throws Exception {
        String tools = src("Tools.java");
        assertTrue(tools.contains("codeSink.showMediaInline(f, \"image\", rel)"));
        assertTrue(tools.contains("queueVision(f)"));
        assertTrue(tools.contains("case \"show_image\": return showImages("));
        String ai = src("AiClient.java");
        assertTrue(ai.contains("attachQueuedVision()"));
        assertTrue(ai.contains("static byte[] visionJpeg"));
        String main = src("MainActivity.java");
        assertTrue(main.contains("public void showMediaInline"));
        assertTrue(main.contains("\"video\".equals(e.kind) || \"audio\".equals(e.kind)"));
        assertTrue(main.contains("safeDecode(new File(e.extra), 900)"));
    }

    @Test public void docxAndXlsxTextExtraction() throws Exception {
        File d = new File(tmpDir(), "letter.docx");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(d))) {
            z.putNextEntry(new ZipEntry("word/document.xml"));
            z.write("<w:document><w:body><w:p><w:r><w:t>Dear sister &amp; friend</w:t></w:r></w:p><w:p><w:r><w:t>Second line</w:t></w:r></w:p></w:body></w:document>".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        assertEquals(WorkspaceReader.Type.DOCX, WorkspaceReader.typeOf(d));
        String t = WorkspaceReader.documentText(d, WorkspaceReader.Type.DOCX);
        assertTrue(t.contains("Dear sister & friend"));
        assertTrue(t.contains("Second line"));
        File x = new File(tmpDir(), "sheet.xlsx");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(x))) {
            z.putNextEntry(new ZipEntry("xl/sharedStrings.xml"));
            z.write("<sst><si><t>Name</t></si><si><t>Pay</t></si></sst>".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            z.write("<worksheet><sheetData><row><c t=\"s\"><v>0</v></c><c t=\"s\"><v>1</v></c></row><row><c><v>7</v></c><c><v>1200</v></c></row></sheetData></worksheet>".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        String xt = WorkspaceReader.documentText(x, WorkspaceReader.Type.XLSX);
        assertTrue(xt.contains("Name\tPay"));
        assertTrue(xt.contains("7\t1200"));
    }

    @Test public void pdfTextExtraction() throws Exception {
        String content = "BT /F1 12 Tf 72 720 Td (Hello from the PDF) Tj T* (Second line) Tj ET";
        String pdf = "%PDF-1.4\n1 0 obj\n<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream\nendobj\n%%EOF";
        File f = new File(tmpDir(), "doc.pdf");
        Files.write(f.toPath(), pdf.getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(WorkspaceReader.Type.PDF, WorkspaceReader.typeOf(f));
        String t = WorkspaceReader.pdfText(f);
        assertTrue(t, t.contains("Hello from the PDF"));
        assertTrue(t, t.contains("Second line"));
    }

    @Test public void veryLongImagePromptsAreNotTruncatedLocally() throws Exception {
        StringBuilder p = new StringBuilder();
        while (p.length() < 12000) p.append("A cinematic scene from the screenplay with detailed lighting, costumes and camera direction. ");
        String prompt = p.toString();
        assertTrue(prompt.length() > 10000);
        String ai = src("AiClient.java");
        assertTrue(ai.contains("put(\"prompt\", sentPrompt)"));
        assertTrue(ai.contains("String sentPrompt = prompt;"));
        assertFalse(ai.contains("prompt.substring(0"));
        String vf = src("VideoFix.java");
        assertFalse(vf.contains("clamp(prompt"));
        // Condensing only happens after a provider length error, and keeps start and end.
        assertTrue(AiClient.isPromptLengthError("HTTP 400: prompt is too long, maximum length is 32000 characters"));
        assertFalse(AiClient.isPromptLengthError("HTTP 400: model does not exist"));
        String c = AiClient.condensePrompt(prompt);
        assertTrue(c.length() < prompt.length());
        assertTrue(prompt.startsWith(c.substring(0, 50)));
        assertTrue(prompt.endsWith(c.substring(c.length() - 50)));
    }

    @Test public void memoryIndexPersistsImagesAndLearnedNotes() throws Exception {
        File dir = tmpDir();
        File imgs = new File(dir, "image-index.json"), notes = new File(dir, "learned-notes.json");
        MemoryIndex.noteImage(imgs, "media/photo-1.jpg", "A woman in a white dress standing by a lake", 1234);
        MemoryIndex.noteImage(imgs, "media/photo-2.jpg", "Two kids on a bicycle", 999);
        MemoryIndex.noteImage(imgs, "media/photo-1.jpg", "", 1234);   // re-seen without description keeps the old one
        assertEquals("A woman in a white dress standing by a lake", MemoryIndex.imageDesc(imgs, "media/photo-1.jpg"));
        MemoryIndex.addNote(notes, "User said: No, I meant my sister, not a stranger");
        MemoryIndex.addNote(notes, "User said: No, I meant my sister, not a stranger");
        assertEquals(1, MemoryIndex.notes(notes).size());
        // Simulated restart: read from disk again.
        String block = MemoryIndex.promptBlock(new File(dir, "image-index.json"), new File(dir, "learned-notes.json"), null,
                "\"Morning routine\" (say: start my day)", "You: show me them\n");
        assertTrue(block.contains("media/photo-1.jpg: A woman in a white dress"));
        assertTrue(block.contains("media/photo-2.jpg: Two kids on a bicycle"));
        assertTrue(block.contains("No, I meant my sister"));
        assertTrue(block.contains("Morning routine"));
        assertTrue(block.contains("show me them"));
        File ws = tmpDir();
        new File(ws, "media").mkdirs();
        Files.write(new File(ws, "media/photo-2.jpg").toPath(), new byte[]{1});
        assertEquals("media/photo-2.jpg", MemoryIndex.latestImage(imgs, ws));
    }

    @Test public void detectsTeachingAndCorrections() {
        assertNotNull(MemoryIndex.taughtFact("No, I meant my sister"));
        assertNotNull(MemoryIndex.taughtFact("From now on call me SJ"));
        assertNotNull(MemoryIndex.taughtFact("Remember that I like short answers"));
        assertNull(MemoryIndex.taughtFact("What is the weather today?"));
        assertNull(MemoryIndex.taughtFact("Do you remember what I said?"));
    }

    @Test public void memoryIsInjectedEveryTurnAndRestoredAfterRestart() throws Exception {
        String ai = src("AiClient.java");
        assertTrue(ai.contains("+ memoryNote()"));
        assertTrue(ai.contains("MemoryIndex.taughtFact(userText)"));
        String main = src("MainActivity.java");
        assertTrue(main.contains("ai.memorySource = this::memoryNote"));
        assertTrue(main.contains("restoreRecentConversation()"));
        assertTrue(main.contains("se.load()"));
        assertTrue(src("HistoryDb.java").contains("latestChat()"));
    }

    @Test public void photoEnhanceRequestsAreDetected() {
        assertTrue(PhotoEnhance.asksEnhance("enhance a regular phone photo of my sister"));
        assertTrue(PhotoEnhance.asksEnhance("Can you upscale this picture?"));
        assertTrue(PhotoEnhance.asksEnhance("restore this old photo"));
        assertTrue(PhotoEnhance.asksEdit("edit this photo to remove the background"));
        assertFalse(PhotoEnhance.asksEnhance("draw a picture of a castle"));
        assertFalse(PhotoEnhance.asksEdit("draw a dragon"));
    }

    @Test public void enhanceNeverFallsBackToTextToImage() throws Exception {
        String tools = src("Tools.java");
        int g = tools.indexOf("private String createImageGuarded");
        String guard = tools.substring(g, tools.indexOf("PhotoEnhance.Host enhanceHost", g));
        assertTrue(guard.contains("PhotoEnhance.run("));
        assertTrue(guard.contains("PhotoEnhance.asksEnhance(said)"));
        String pe = src("PhotoEnhance.java");
        assertFalse(pe.contains("images/generations"));
        assertFalse(pe.contains("createImage("));
        assertTrue(pe.contains("No source photo was found"));
        String ai = src("AiClient.java");
        assertTrue(ai.contains("/images/edits"));
        assertTrue(ai.contains("source.jpg"));
        assertTrue(pe.contains("Preserve the exact person, face, skin tone, hair, and identity"));
        String toolsSchema = tools.substring(tools.indexOf("fn(\"create_image\""), tools.indexOf("fn(\"look_around\""));
        assertTrue(toolsSchema.contains("source_path"));
    }

    @Test public void enhanceWithoutSourceRefusesInsteadOfDrawing() throws Exception {
        File ws = tmpDir();
        final boolean[] drew = {false};
        PhotoEnhance.Host host = new PhotoEnhance.Host() {
            public File workspace() { return ws; }
            public void show(File f, String caption) { drew[0] = true; }
            public byte[] aiEdit(File source, String prompt) { throw new AssertionError("no source, must not call AI"); }
            public String lastUserText() { return "enhance the photo of my sister"; }
            public void remember(String path, String desc) { }
        };
        String r = PhotoEnhance.run(host, new File(ws, "idx.json"), "", "enhance", "enhance the photo of my sister");
        assertTrue(r.contains("No source photo"));
        assertTrue(r.contains("Do NOT draw"));
        assertFalse(drew[0]);
        String r2 = PhotoEnhance.run(host, new File(ws, "idx.json"), "missing.jpg", "ai_edit", "make it brighter");
        assertTrue(r2.contains("No source photo"));
    }

    @Test public void declaredToolCountStaysWithinLimit() throws Exception {
        assertTrue(ToolLimitTest.declaredTools().size() <= 125);
        assertEquals(124, ToolLimitTest.declaredTools().size());
    }
}
