package com.snjackson.callvars;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** v4.9.28 Pack 2: Creditless Video scene logic, Meme Maker layout, Media Machine indexing, showcase HTML, Cloudinary validation. */
public class Pack2MediaMachineTest {
    static File tmp() throws Exception { return Files.createTempDirectory("pack2").toFile(); }

    @Test public void sceneScriptSplitting() {
        List<String> a = CreditlessVideo.splitScript("The city wakes up.\n\nA train rolls in.\nPeople step off.\n\n\nNight falls.");
        assertEquals(Arrays.asList("The city wakes up.", "A train rolls in. People step off.", "Night falls."), a);
        List<String> b = CreditlessVideo.splitScript("1. First scene\n2) Second scene\n- Third scene");
        assertEquals(Arrays.asList("First scene", "Second scene", "Third scene"), b);
        assertTrue(CreditlessVideo.splitScript("   ").isEmpty());
        assertTrue(CreditlessVideo.splitScript(null).isEmpty());
    }

    @Test public void sceneTimingAndKenBurns() {
        List<CreditlessVideo.Scene> s = CreditlessVideo.buildScenes("Caption one\n\nCaption two\n\nExtra card", Arrays.asList("/p/a.jpg", "/p/b.jpg"), 3);
        assertEquals(3, s.size());
        assertEquals("/p/a.jpg", s.get(0).image);
        assertEquals("Caption one", s.get(0).text);
        assertEquals("", s.get(2).image);
        assertEquals("Extra card", s.get(2).text);
        assertEquals(9.0, CreditlessVideo.totalSeconds(s), 1e-9);
        assertArrayEquals(new double[]{0, 3, 6}, CreditlessVideo.starts(s), 1e-9);
        assertEquals(72, CreditlessVideo.framesFor(3));
        assertEquals(4.0, CreditlessVideo.clampSeconds(-2), 0);
        assertEquals(30.0, CreditlessVideo.clampSeconds(99), 0);
        double[] k0 = CreditlessVideo.kenBurns(0, 0), k1 = CreditlessVideo.kenBurns(0, 1);
        assertTrue(k1[0] > k0[0]);                 // zoom in on even scenes
        assertTrue(CreditlessVideo.kenBurns(1, 1)[0] < CreditlessVideo.kenBurns(1, 0)[0]); // zoom out on odd scenes
        assertArrayEquals(new int[]{1280, 720}, CreditlessVideo.size("16:9"));
        assertArrayEquals(new int[]{720, 1280}, CreditlessVideo.size("9:16"));
        assertArrayEquals(new int[]{1080, 1080}, CreditlessVideo.size("1:1"));
        assertEquals("neon_cyan", CreditlessVideo.theme("Neon Cyan").id);
        assertEquals("obsidian_gold", CreditlessVideo.theme("unknown").id);
    }

    @Test public void audioMixKeepsLengthAndMusic() {
        short[] voice = new short[CreditlessVideo.RATE]; // 1 s of voice
        Arrays.fill(voice, (short) 8000);
        short[] mix = CreditlessVideo.mixAudio(4, true, Arrays.asList(voice, null), new double[]{1, 2});
        assertEquals(4 * CreditlessVideo.RATE, mix.length);
        int voiced = 0, musicOnly = 0;
        for (int i = (int) (1.2 * CreditlessVideo.RATE); i < (int) (1.8 * CreditlessVideo.RATE); i++) voiced += Math.abs(mix[i]);
        for (int i = (int) (2.5 * CreditlessVideo.RATE); i < (int) (3.1 * CreditlessVideo.RATE); i++) musicOnly += Math.abs(mix[i]);
        assertTrue("voice louder than bed", voiced > musicOnly * 2);
        assertTrue("music bed present", musicOnly > 0);
        short[] silent = CreditlessVideo.mixAudio(2, false, null, null);
        for (short x : silent) assertEquals(0, x);
    }

    static final CreditlessVideo.Measure MONO = s -> s.length() * 10f;

    @Test public void memeTextWrappingAndLayout() {
        List<String> lines = CreditlessVideo.wrap("WHEN THE CODE COMPILES ON THE FIRST TRY", 150, MONO);
        assertTrue(lines.size() >= 3);
        for (String l : lines) assertTrue(l, MONO.width(l) <= 150);
        assertEquals("WHEN THE CODE COMPILES ON THE FIRST TRY", String.join(" ", lines));
        List<String> lng = CreditlessVideo.wrap("SUPERCALIFRAGILISTICEXPIALIDOCIOUS", 100, MONO);
        assertTrue(lng.size() > 1);
        for (String l : lng) assertTrue(MONO.width(l) <= 100);
        assertArrayEquals(new int[]{1080, 1080}, MemeMaker.outputSize(4000, 3000, true));
        assertArrayEquals(new int[]{1080, 1080}, MemeMaker.outputSize(0, 0, false));
        assertArrayEquals(new int[]{1080, 810}, MemeMaker.outputSize(4000, 3000, false));
        assertArrayEquals(new int[]{608, 1080}, MemeMaker.outputSize(1080, 1920, false));
        float[] small = MemeMaker.layout(1080, 1080, 0), huge = MemeMaker.layout(1080, 1080, 3);
        assertTrue(huge[0] > small[0]);
        assertTrue(small[1] > small[0]);
        assertEquals(6, MemeMaker.BACKDROPS.length);
        assertEquals("WHEN", MemeMaker.upper("  when "));
    }

    @Test public void showcaseHtmlEscapesAndEmbeds() {
        String html = MediaMachine.showcaseHtml("Saul's <Best> & \"Brightest\"", Arrays.asList("creditless-1.mp4", "meme-<x>.png", "voice.wav"), Arrays.asList("video", "image", "audio"));
        assertTrue(html.contains("<title>Saul&#39;s &lt;Best&gt; &amp; &quot;Brightest&quot;</title>"));
        assertFalse(html.contains("<Best>"));
        assertTrue(html.contains("<video controls playsinline"));
        assertTrue(html.contains("src=\"creditless-1.mp4\""));
        assertTrue(html.contains("meme-&lt;x&gt;.png"));
        assertTrue(html.contains("<audio controls"));
        assertTrue(html.contains("viewport"));
        assertEquals("my-show", MediaMachine.slug("My Show!"));
        assertEquals("callvars-media", MediaMachine.slug(""));
        assertEquals("a-b.png", MediaMachine.safeName("a b?.png"));
    }

    @Test public void showcaseSiteFolder() throws Exception {
        File ws = tmp();
        File m = new File(ws, "media"); m.mkdirs();
        File v = new File(m, "creditless-1.mp4"); Files.write(v.toPath(), new byte[]{1, 2, 3});
        File d = new File(ws, "memes"); d.mkdirs();
        File p = new File(d, "meme-1.png"); Files.write(p.toPath(), new byte[]{4});
        File site = MediaMachine.buildShowcaseSite(ws, Arrays.asList(v, p), "Demo");
        assertTrue(new File(site, "index.html").isFile());
        assertTrue(new File(site, "creditless-1.mp4").isFile());
        assertTrue(new File(site, "meme-1.png").isFile());
        String html = new String(Files.readAllBytes(new File(site, "index.html").toPath()), StandardCharsets.UTF_8);
        assertTrue(html.contains("<h1>Demo</h1>"));
        try { MediaMachine.buildShowcaseSite(ws, new ArrayList<>(), "x"); fail("empty selection must fail"); } catch (Exception e) { assertTrue(e.getMessage().contains("Select")); }
    }

    @Test public void cloudinaryEndpointAndValidation() throws Exception {
        assertEquals("https://api.cloudinary.com/v1_1/demo-cloud/auto/upload", MediaMachine.cloudinaryEndpoint(" demo-cloud "));
        try { MediaMachine.cloudinaryEndpoint(""); fail(); } catch (Exception e) { assertTrue(e.getMessage().contains("cloud name")); }
        try { MediaMachine.cloudinaryEndpoint("bad/name"); fail(); } catch (Exception e) { assertTrue(e.getMessage().contains("unexpected")); }
        try { MediaMachine.validateCloudinary("demo", " "); fail(); } catch (Exception e) { assertTrue(e.getMessage().contains("preset")); }
        MediaMachine.validateCloudinary("demo", "unsigned_preset");
        assertEquals("video/mp4", MediaMachine.mimeOf("a.MP4"));
        assertEquals("image/png", MediaMachine.mimeOf("m.png"));
    }

    @Test public void mediaShelfIndexing() throws Exception {
        File ws = tmp();
        File media = new File(ws, "media"); media.mkdirs();
        File memes = new File(ws, "memes"); memes.mkdirs();
        File studio = new File(ws, "studio/scene"); studio.mkdirs();
        File iv = new File(ws, "interviews"); iv.mkdirs();
        File other = new File(ws, "skills"); other.mkdirs();
        File a = new File(media, "creditless-1.mp4"); Files.write(a.toPath(), new byte[]{1});
        File b = new File(memes, "meme-1.png"); Files.write(b.toPath(), new byte[]{1});
        File c = new File(studio, "take.mp4"); Files.write(c.toPath(), new byte[]{1});
        File d = new File(iv, "report.wav"); Files.write(d.toPath(), new byte[]{1});
        Files.write(new File(media, "notes.txt").toPath(), new byte[]{1});
        Files.write(new File(media, "x.mp4.video.tmp.mp4").toPath(), new byte[]{1});
        Files.write(new File(media, "empty.mp4").toPath(), new byte[0]);
        Files.write(new File(other, "skill.png").toPath(), new byte[]{1});
        a.setLastModified(1000); b.setLastModified(4000); c.setLastModified(3000); d.setLastModified(2000);
        List<MediaMachine.Item> items = MediaMachine.index(ws);
        List<String> rels = new ArrayList<>();
        for (MediaMachine.Item it : items) rels.add(it.rel);
        assertEquals(Arrays.asList("memes/meme-1.png", "studio/scene/take.mp4", "interviews/report.wav", "media/creditless-1.mp4"), rels);
        assertEquals("image", items.get(0).kind);
        assertEquals("video", items.get(1).kind);
        assertEquals("audio", items.get(2).kind);
    }
}
