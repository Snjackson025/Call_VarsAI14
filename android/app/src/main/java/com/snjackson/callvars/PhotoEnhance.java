package com.snjackson.callvars;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * v4.9.30: photo enhancement and editing that always works from the REAL source photo.
 * - On-device pixel enhancement (contrast, exposure, gray-world color balance, unsharp clarity, clean upscaling)
 *   keeps the exact person, face, skin tone and hair: no AI generation at all.
 * - AI edits go to an image-EDIT endpoint with the source photo attached, never to text-to-image.
 * - If there is no source photo, the request is refused with an explanation; it never falls back to text-to-image.
 */
final class PhotoEnhance {
    private PhotoEnhance() {}

    static final String IDENTITY = "Preserve the exact person, face, skin tone, hair, and identity from the input photo; "
            + "do not replace or change the person.";

    static final Pattern ENHANCE_WORDS = Pattern.compile(
            "(?i)\\b(enhance|enhanced|enhancement|upscale|upscaled|upscaling|restore|restoration|retouch|retouched|sharpen|sharpness|"
            + "fix (the |this |my )?(photo|picture|image|pic)|clean up (the |this |my )?(photo|picture|image|pic)|improve (the |this |my )?(photo|picture|image|pic|quality)|"
            + "make (the |this |my )?(photo|picture|image|pic) (better|clearer|sharper|higher)|higher resolution|hd)\\b");

    static final Pattern EDIT_WORDS = Pattern.compile(
            "(?i)\\b(edit|change|remove|replace|add|background|colorize|colour|crop|brighten|darken)\\b");

    static boolean asksEnhance(String text) { return text != null && ENHANCE_WORDS.matcher(text).find(); }

    static boolean asksEdit(String text) {
        if (text == null) return false;
        String t = text.toLowerCase(Locale.ROOT);
        boolean mentionsPicture = t.matches("(?s).*\\b(photo|picture|image|pic|portrait|selfie)\\b.*") || t.matches("(?s).*\\.(png|jpe?g|webp)\\b.*");
        return mentionsPicture && EDIT_WORDS.matcher(t).find() && !t.matches("(?s).*\\b(draw|generate|create an image|make an image|imagine)\\b.*");
    }

    interface Host {
        File workspace();
        /** Shows the result inline in chat. */
        void show(File f, String caption);
        /** AI image edit with the source photo attached. Throws when it fails. */
        byte[] aiEdit(File source, String prompt) throws Exception;
        String lastUserText();
        void remember(String path, String desc);
    }

    /** Decodes any size photo safely: huge photos are subsampled to about 4096 px on the long side to avoid running out of memory. */
    static Bitmap decode(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / s > 4096) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
    }

    /** Real pixel enhancement. Returns the enhanced bitmap. */
    static Bitmap enhancePixels(Bitmap src, boolean upscale) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);

        // Gray-world white balance + exposure from average luminance.
        double sr = 0, sg = 0, sb = 0, lum = 0;
        for (int p : px) {
            int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
            sr += r; sg += g; sb += b;
            lum += 0.299 * r + 0.587 * g + 0.114 * b;
        }
        int n = Math.max(1, px.length);
        double ar = sr / n, ag = sg / n, ab = sb / n, gray = (ar + ag + ab) / 3.0;
        double kr = ar > 1 ? clampGain(gray / ar) : 1, kg = ag > 1 ? clampGain(gray / ag) : 1, kb = ab > 1 ? clampGain(gray / ab) : 1;
        double meanLum = lum / n;
        double exposure = meanLum < 90 ? 1.0 + (90 - meanLum) / 180.0 : meanLum > 190 ? 1.0 - (meanLum - 190) / 400.0 : 1.0;
        double contrast = 1.12;

        int[] out = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            int a = (p >>> 24);
            double r = ((p >> 16) & 0xFF) * kr, g = ((p >> 8) & 0xFF) * kg, b = (p & 0xFF) * kb;
            r = ((r * exposure) - 128) * contrast + 128;
            g = ((g * exposure) - 128) * contrast + 128;
            b = ((b * exposure) - 128) * contrast + 128;
            out[i] = (a << 24) | (c(r) << 16) | (c(g) << 8) | c(b);
        }

        // Unsharp mask (3x3 blur subtracted), moderate amount so faces stay natural.
        int[] sharp = new int[out.length];
        float amount = 0.6f;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                int p = out[i];
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) { sharp[i] = p; continue; }
                int[] sum = new int[3];
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int q = out[(y + dy) * w + x + dx];
                    sum[0] += (q >> 16) & 0xFF; sum[1] += (q >> 8) & 0xFF; sum[2] += q & 0xFF;
                }
                int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                r = c(r + amount * (r - sum[0] / 9.0));
                g = c(g + amount * (g - sum[1] / 9.0));
                b = c(b + amount * (b - sum[2] / 9.0));
                sharp[i] = (p & 0xFF000000) | (r << 16) | (g << 8) | b;
            }
        }
        Bitmap res = Bitmap.createBitmap(sharp, w, h, Bitmap.Config.ARGB_8888);
        if (upscale && Math.max(w, h) * 2 <= 4096) {
            Bitmap big = Bitmap.createScaledBitmap(res, w * 2, h * 2, true);
            if (big != res) res.recycle();
            res = big;
        }
        return res;
    }

    static double clampGain(double g) { return Math.max(0.8, Math.min(1.25, g)); }
    static int c(double v) { return (int) Math.max(0, Math.min(255, Math.round(v))); }

    /** Finds the source photo: explicit path, a file name mentioned in the text, else the newest picture seen/shared. */
    static File findSource(Host host, String sourcePath, File index) {
        File ws = host.workspace();
        try {
            if (sourcePath != null && !sourcePath.trim().isEmpty()) {
                String p = sourcePath.trim().replaceFirst("^/+", "").replaceFirst("^(Workspace|workspace)/", "");
                File f = new File(ws, p).getCanonicalFile();
                if (f.isFile() && f.getPath().startsWith(ws.getCanonicalPath())) return f;
                // Maybe just a file name: search the workspace.
                File byName = findByName(ws, new File(p).getName(), 0);
                if (byName != null) return byName;
                return null;
            }
            String text = host.lastUserText();
            if (text != null) {
                java.util.regex.Matcher m = Pattern.compile("([\\w./ -]+\\.(?:png|jpe?g|webp|gif|bmp))", Pattern.CASE_INSENSITIVE).matcher(text);
                if (m.find()) {
                    File f = findByName(ws, new File(m.group(1).trim()).getName(), 0);
                    if (f != null) return f;
                }
            }
            String latest = MemoryIndex.latestImage(index, ws);
            if (latest != null) return new File(ws, latest);
            return newestImage(ws);
        } catch (Exception e) { return null; }
    }

    static File findByName(File dir, String name, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth > 6) return null;
        for (File k : kids) if (k.isFile() && k.getName().equalsIgnoreCase(name)) return k;
        for (File k : kids) if (k.isDirectory()) { File f = findByName(k, name, depth + 1); if (f != null) return f; }
        return null;
    }

    static File newestImage(File ws) {
        final File[] best = {null};
        walk(ws, 0, best);
        return best[0];
    }

    static void walk(File dir, int depth, File[] best) {
        File[] kids = dir.listFiles();
        if (kids == null || depth > 6) return;
        for (File k : kids) {
            if (k.isDirectory()) { if (!k.getName().equals("skills")) walk(k, depth + 1, best); }
            else if (WorkspaceReader.typeOf(k) == WorkspaceReader.Type.IMAGE && !k.getName().startsWith("enhanced-")) {
                if (best[0] == null || k.lastModified() > best[0].lastModified()) best[0] = k;
            }
        }
    }

    static String rel(File ws, File f) {
        try {
            String a = ws.getCanonicalPath(), b = f.getCanonicalPath();
            return b.startsWith(a) ? b.substring(a.length()).replaceFirst("^/", "") : f.getName();
        } catch (Exception e) { return f.getName(); }
    }

    /**
     * Enhance or edit a photo. mode: "enhance" (on-device pixels), "ai_edit" (image edit endpoint with the source),
     * or "auto". Never calls text-to-image.
     */
    static String run(Host host, File index, String sourcePath, String mode, String prompt) {
        File src = findSource(host, sourcePath, index);
        if (src == null) {
            return "No source photo was found to enhance or edit, so nothing was generated. Tell the user to share the photo "
                    + "(+ button) or say which Workspace picture to use. Do NOT draw a new picture with create_image instead: "
                    + "that would invent a different person.";
        }
        String srcRel = rel(host.workspace(), src);
        boolean ai = "ai_edit".equalsIgnoreCase(mode) || ("auto".equalsIgnoreCase(mode) && prompt != null && asksEdit(prompt) && !asksEnhance(prompt));
        String aiNote = "";
        if (ai) {
            try {
                byte[] edited = host.aiEdit(src, (prompt == null ? "" : prompt) + "\n" + IDENTITY);
                if (edited != null && edited.length > 0) {
                    File out = save(host.workspace(), edited, "edited-");
                    host.show(out, "Edited from " + srcRel);
                    String outRel = rel(host.workspace(), out);
                    host.remember(outRel, "AI edit of " + srcRel + (prompt == null ? "" : ": " + prompt));
                    return "Edited the real photo " + srcRel + " with AI image editing (the source photo was sent to the edit endpoint). "
                            + "Saved as " + outRel + " and shown in chat. Source kept unchanged.";
                }
                aiNote = "The AI edit returned nothing. ";
            } catch (Exception e) {
                aiNote = "The AI edit failed (" + e.getMessage() + "). ";
            }
        }
        try {
            Bitmap b = decode(src);
            if (b == null) return "Couldn't open the photo " + srcRel + ". Nothing was generated.";
            boolean up = prompt == null || !prompt.toLowerCase(Locale.ROOT).contains("no upscale");
            Bitmap e = enhancePixels(b, up || (prompt != null && prompt.toLowerCase(Locale.ROOT).contains("upscale")));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            e.compress(Bitmap.CompressFormat.PNG, 100, o);
            File out = save(host.workspace(), o.toByteArray(), "enhanced-");
            host.show(out, "Enhanced from " + srcRel);
            String outRel = rel(host.workspace(), out);
            host.remember(outRel, "Enhanced copy of " + srcRel + " (same person, on-device pixel enhancement)");
            return aiNote + "Enhanced the real photo " + srcRel + " on the phone (contrast, exposure, color balance, clarity"
                    + (e.getWidth() > b.getWidth() ? ", 2x upscale to " + e.getWidth() + "x" + e.getHeight() : "")
                    + "). The exact person, face, skin tone and hair are preserved because the original pixels were used. Saved as "
                    + outRel + " and shown in chat. Tell the user briefly.";
        } catch (Throwable t) {
            return aiNote + "Couldn't enhance " + srcRel + ": " + t.getMessage() + ". Nothing new was generated.";
        }
    }

    static File save(File ws, byte[] bytes, String prefix) throws Exception {
        File dir = new File(ws, "images");
        dir.mkdirs();
        File out = new File(dir, prefix + System.currentTimeMillis() + ".png");
        try (FileOutputStream o = new FileOutputStream(out)) { o.write(bytes); }
        return out;
    }
}
