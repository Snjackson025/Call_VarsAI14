package com.snjackson.callvars;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Locale;

/** v4.9.28 Pack 2: Meme Maker. Real full-resolution PNG memes drawn on the phone, no API credits. */
final class MemeMaker {
    static final String[] BACKDROPS = {"Classic Dark", "Viral Yellow", "Gold Luxury", "Cyber Neon", "Comic Split", "Breaking News Bar"};
    static final String[] STYLES = {"Classic Impact (bold white, thick black outline)", "Modern Top Caption Bar"};
    static final String[] SIZES = {"Small", "Medium", "Large", "Huge"};

    static final class Spec {
        String top = "", bottom = "", watermark = "";
        int backdrop = 0;       // index into BACKDROPS (used when image is empty)
        String image = "";      // source image path, optional
        int style = 0;          // 0 classic, 1 modern caption bar
        int size = 1;           // index into SIZES
        boolean square = false; // force 1080x1080
    }

    static float sizeFactor(int size) {
        switch (size) { case 0: return 0.07f; case 2: return 0.115f; case 3: return 0.14f; default: return 0.09f; }
    }

    /** Output size: 1080x1080 when square or no image; otherwise source aspect with the long side 1080. */
    static int[] outputSize(int srcW, int srcH, boolean square) {
        if (square || srcW <= 0 || srcH <= 0) return new int[]{1080, 1080};
        if (srcW >= srcH) return new int[]{1080, Math.max(2, Math.round(1080f * srcH / srcW))};
        return new int[]{Math.max(2, Math.round(1080f * srcW / srcH)), 1080};
    }

    static String upper(String s) { return s == null ? "" : s.trim().toUpperCase(Locale.ROOT); }

    /** Layout numbers for meme text: {textSize, lineHeight, margin}. */
    static float[] layout(int w, int h, int size) {
        float base = Math.min(w, h);
        float ts = base * sizeFactor(size);
        return new float[]{ts, ts * 1.12f, base * 0.04f};
    }

    static Bitmap render(Spec sp) {
        Bitmap src = sp.image == null || sp.image.isEmpty() ? null : CreditlessVideo.loadPhoto(sp.image, 2160);
        int[] wh = outputSize(src == null ? 0 : src.getWidth(), src == null ? 0 : src.getHeight(), sp.square);
        int w = wh[0], h = wh[1];
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (src != null) {
            float cover = Math.max(w / (float) src.getWidth(), h / (float) src.getHeight());
            float dw = src.getWidth() * cover, dh = src.getHeight() * cover;
            c.drawBitmap(src, null, new RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
        } else drawBackdrop(c, w, h, sp.backdrop);
        float[] L = layout(w, h, sp.size);
        if (sp.style == 1) drawModern(c, w, h, sp, L); else drawClassic(c, w, h, sp, L);
        if (sp.watermark != null && !sp.watermark.trim().isEmpty()) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            p.setTextSize(Math.min(w, h) * 0.032f);
            String t = sp.watermark.trim();
            float tw = p.measureText(t), pad = p.getTextSize() * 0.4f;
            float x = w - tw - pad * 2 - L[2] / 2, y = h / 2f;
            if (sp.style == 0 && !sp.bottom.trim().isEmpty()) y = h * 0.5f;
            Paint bg = new Paint(); bg.setColor(0x99000000);
            c.drawRoundRect(new RectF(x - pad, y - p.getTextSize() - pad / 2, x + tw + pad, y + pad), pad, pad, bg);
            p.setColor(Color.WHITE);
            c.drawText(t, x, y, p);
        }
        return out;
    }

    static void drawBackdrop(Canvas c, int w, int h, int which) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        switch (which) {
            case 1: // Viral Yellow
                p.setShader(new LinearGradient(0, 0, w, h, 0xFFFDE047, 0xFFF59E0B, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w * 0.03f); p.setColor(0xFF111111);
                c.drawRect(w * 0.03f, h * 0.03f, w * 0.97f, h * 0.97f, p);
                break;
            case 2: // Gold Luxury
                p.setShader(new LinearGradient(0, 0, w, h, 0xFF050505, 0xFF2A2108, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w * 0.012f); p.setColor(0xFFD4AF37);
                c.drawRect(w * 0.05f, h * 0.05f, w * 0.95f, h * 0.95f, p);
                p.setStrokeWidth(w * 0.004f);
                c.drawRect(w * 0.07f, h * 0.07f, w * 0.93f, h * 0.93f, p);
                break;
            case 3: // Cyber Neon
                p.setShader(new LinearGradient(0, 0, w, h, 0xFF020617, 0xFF1E0A3C, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null); p.setStrokeWidth(2); p.setColor(0x5522D3EE);
                for (int i = 0; i <= 12; i++) { c.drawLine(i * w / 12f, 0, i * w / 12f, h, p); c.drawLine(0, i * h / 12f, w, i * h / 12f, p); }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w * 0.015f); p.setColor(0xFF22D3EE);
                c.drawRect(w * 0.04f, h * 0.04f, w * 0.96f, h * 0.96f, p);
                p.setColor(0xFFF472B6); p.setStrokeWidth(w * 0.006f);
                c.drawRect(w * 0.065f, h * 0.065f, w * 0.935f, h * 0.935f, p);
                break;
            case 4: // Comic Split
                p.setColor(0xFFFFF7D6); c.drawRect(0, 0, w, h / 2f, p);
                p.setColor(0xFF38BDF8); c.drawRect(0, h / 2f, w, h, p);
                p.setColor(0x22000000);
                for (int y = 0; y < h; y += 28) for (int x = (y / 28) % 2 == 0 ? 0 : 14; x < w; x += 28) c.drawCircle(x, y, 4, p);
                p.setColor(0xFF111111); c.drawRect(0, h / 2f - h * 0.012f, w, h / 2f + h * 0.012f, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w * 0.025f); c.drawRect(0, 0, w, h, p);
                break;
            case 5: // Breaking News Bar
                p.setShader(new LinearGradient(0, 0, 0, h, 0xFF0B1B3A, 0xFF1E3A8A, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null); p.setColor(0xFFDC2626); c.drawRect(0, h * 0.40f, w, h * 0.50f, p);
                p.setColor(Color.WHITE); p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)); p.setTextSize(h * 0.06f);
                String bn = "BREAKING NEWS";
                c.drawText(bn, (w - p.measureText(bn)) / 2f, h * 0.475f, p);
                p.setColor(0xFFFACC15); c.drawRect(0, h * 0.50f, w, h * 0.515f, p);
                break;
            default: // Classic Dark
                p.setShader(new LinearGradient(0, 0, 0, h, 0xFF1F2937, 0xFF000000, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
        }
    }

    static Typeface impact() {
        Typeface t = Typeface.create("sans-serif-black", Typeface.BOLD);
        return t == null ? Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) : t;
    }

    static void outlined(Canvas c, String line, float x, float y, Paint fill, int outline) {
        Paint s = new Paint(fill);
        s.setStyle(Paint.Style.STROKE); s.setStrokeJoin(Paint.Join.ROUND); s.setStrokeWidth(fill.getTextSize() * 0.16f); s.setColor(outline);
        c.drawText(line, x, y, s);
        c.drawText(line, x, y, fill);
    }

    static void drawClassic(Canvas c, int w, int h, Spec sp, float[] L) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(impact());
        float ts = L[0];
        p.setTextSize(ts);
        String top = upper(sp.top), bot = upper(sp.bottom);
        List<String> tl = CreditlessVideo.wrap(top, w * 0.92f, p::measureText);
        List<String> bl = CreditlessVideo.wrap(bot, w * 0.92f, p::measureText);
        while ((tl.size() > 3 || bl.size() > 3) && ts > Math.min(w, h) * 0.04f) {
            ts *= 0.9f; p.setTextSize(ts);
            tl = CreditlessVideo.wrap(top, w * 0.92f, p::measureText);
            bl = CreditlessVideo.wrap(bot, w * 0.92f, p::measureText);
        }
        float lh = ts * 1.12f;
        p.setColor(Color.WHITE);
        float y = L[2] + ts;
        for (String line : tl) { outlined(c, line, (w - p.measureText(line)) / 2f, y, p, Color.BLACK); y += lh; }
        y = h - L[2] - lh * (bl.size() - 1) - ts * 0.15f;
        for (String line : bl) { outlined(c, line, (w - p.measureText(line)) / 2f, y, p, Color.BLACK); y += lh; }
    }

    static void drawModern(Canvas c, int w, int h, Spec sp, float[] L) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        float ts = L[0] * 0.85f;
        p.setTextSize(ts);
        String top = sp.top == null ? "" : sp.top.trim();
        List<String> tl = CreditlessVideo.wrap(top, w * 0.9f, p::measureText);
        float lh = ts * 1.2f, pad = ts * 0.5f;
        if (!tl.isEmpty()) {
            float barH = pad * 2 + lh * tl.size();
            Paint bg = new Paint(); bg.setColor(Color.WHITE);
            c.drawRect(0, 0, w, barH, bg);
            p.setColor(0xFF111111);
            float y = pad + ts;
            for (String line : tl) { c.drawText(line, (w - p.measureText(line)) / 2f, y, p); y += lh; }
        }
        String bot = sp.bottom == null ? "" : sp.bottom.trim();
        List<String> bl = CreditlessVideo.wrap(bot, w * 0.9f, p::measureText);
        if (!bl.isEmpty()) {
            float barH = pad * 2 + lh * bl.size();
            Paint bg = new Paint(); bg.setColor(0xE6000000);
            c.drawRect(0, h - barH, w, h, bg);
            p.setColor(Color.WHITE);
            float y = h - barH + pad + ts;
            for (String line : bl) { c.drawText(line, (w - p.measureText(line)) / 2f, y, p); y += lh; }
        }
    }

    static File savePng(Bitmap b, File f) throws Exception {
        f.getParentFile().mkdirs();
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        if (f.exists()) //noinspection ResultOfMethodCallIgnored
            f.delete();
        if (!tmp.renameTo(f)) throw new Exception("Could not save " + f.getName());
        return f;
    }
}
