package com.snjackson.callvars;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.FaceDetector;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * An animated face: breathes, blinks, nods, glances up while thinking and
 * lip-syncs while speaking. Uses a photo when one is set, else draws a face.
 */
final class FaceView extends View {
    static final int IDLE = 0, LISTENING = 1, THINKING = 2, SPEAKING = 3;

    // Landmarks as fractions of the photo (same meaning as face.ini).
    double eyeLx = 0.496, eyeLy = 0.345, eyeLrx = 0.0625, eyeLry = 0.0201;
    double eyeRx = 0.750, eyeRy = 0.342, eyeRrx = 0.0417, eyeRry = 0.0172;
    double mouthX = 0.6417, mouthY = 0.5776, mouthHalfWidth = 0.0917;
    double chinY = 0.747, jawHalfWidth = 0.14, jawDrop = 0.026;

    private Bitmap photo;
    private boolean preset;                 // 4.2: the built-in 3D character, landmarks measured by hand
    private volatile boolean fx = true;     // 4.2: 3D head motion + VFX (halo, rim light, particles, light sweep)
    private final Camera cam3d = new Camera();
    private final Matrix m3d = new Matrix();
    private final float[][] motes = new float[40][4];   // x, y, speed, size (fractions)
    private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile int mood = IDLE;
    private volatile long nodStart = -100000;
    private volatile String word = "";
    private volatile long wordStart;
    private volatile boolean talking;
    private float mouthNow;
    private long nextBlink, blinkStart = -100000;
    private final Random rnd = new Random();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    FaceView(Context c) {
        super(c);
        setBackgroundColor(Color.rgb(6, 10, 28));
        for (float[] p : motes) { p[0] = rnd.nextFloat(); p[1] = rnd.nextFloat(); p[2] = 0.01f + rnd.nextFloat() * 0.03f; p[3] = 0.5f + rnd.nextFloat() * 1.8f; }
    }

    void setEffects(boolean on) { fx = on; invalidate(); }

    /** 4.2: the built-in 3D-rendered character (848 x 1264), with its eyes and mouth placed by hand. */
    void setPreset3D(Bitmap b) {
        photo = b;
        preset = true;
        eyeLx = 0.342; eyeLy = 0.384; eyeLrx = 0.053; eyeLry = 0.0135;
        eyeRx = 0.654; eyeRy = 0.382; eyeRrx = 0.053; eyeRry = 0.0135;
        mouthX = 0.501; mouthY = 0.607; mouthHalfWidth = 0.12;
        chinY = 0.716; jawHalfWidth = 0.20; jawDrop = 0.024;
        invalidate();
    }

    void setMood(int m) { mood = m; }
    void nod() { nodStart = SystemClock.uptimeMillis(); }
    void setTalking(boolean t) { talking = t; if (!t) word = ""; }
    void setWord(String w) { word = w == null ? "" : w; wordStart = SystemClock.uptimeMillis(); }

    void setPhoto(Bitmap b) {
        photo = b;
        preset = false;
        if (b != null) findLandmarks(b);
        invalidate();
    }

    /** Places the eyes and mouth with Android's face detector; keeps the preset if none is found. */
    private void findLandmarks(Bitmap b) {
        if (preset || (b.getWidth() == 1200 && b.getHeight() == 1740)) return;  // the preset photo
        try {
            Bitmap even = Bitmap.createScaledBitmap(b, b.getWidth() & ~1, b.getHeight(), true)
                    .copy(Bitmap.Config.RGB_565, false);
            FaceDetector.Face[] faces = new FaceDetector.Face[1];
            if (new FaceDetector(even.getWidth(), even.getHeight(), 1).findFaces(even, faces) < 1 || faces[0] == null) return;
            PointF mid = new PointF();
            faces[0].getMidPoint(mid);
            double d = faces[0].eyesDistance(), w = even.getWidth(), h = even.getHeight();
            eyeLx = (mid.x - d / 2) / w; eyeRx = (mid.x + d / 2) / w;
            eyeLy = eyeRy = mid.y / h;
            eyeLrx = eyeRrx = d * 0.22 / w;
            eyeLry = eyeRry = d * 0.09 / h;
            mouthX = mid.x / w;
            mouthY = (mid.y + d * 1.15) / h;
            mouthHalfWidth = d * 0.36 / w;
            chinY = (mid.y + d * 1.75) / h;
            jawHalfWidth = d * 0.6 / w;
            jawDrop = d * 0.13 / h;
        } catch (Throwable ignored) {
        }
    }

    /** Mouth opening for the letter being spoken, as a stand-in for visemes. */
    private float targetMouth(long now) {
        if (!talking) return 0f;
        String w = word;
        if (w.isEmpty()) return 0.25f + 0.25f * (float) Math.abs(Math.sin(now / 90.0));
        int i = (int) ((now - wordStart) / 70);
        if (i >= w.length()) return 0.05f;
        char c = Character.toLowerCase(w.charAt(i));
        switch (c) {
            case 'a': return 1.0f;
            case 'o': return 0.8f;
            case 'e': return 0.65f;
            case 'i': case 'y': return 0.45f;
            case 'u': case 'w': return 0.35f;
            case 'm': case 'b': case 'p': return 0f;
            case 'f': case 'v': return 0.15f;
            case 's': case 'z': case 't': case 'd': case 'n': return 0.25f;
            case 'h': case 'r': case 'l': case 'k': case 'g': return 0.45f;
            default: return 0.3f;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        int w = getWidth(), h = getHeight();
        double t = now / 1000.0;
        double breathe = Math.sin(t * 2 * Math.PI / 4.2) * 2.0 * getResources().getDisplayMetrics().density;
        double nodT = (now - nodStart) / 450.0;
        double nod = (nodT >= 0 && nodT < 1) ? Math.sin(nodT * Math.PI) * 9.0 * getResources().getDisplayMetrics().density : 0;
        int m = mood;
        double lean = m == LISTENING ? 4.0 : 0;
        double think = m == THINKING ? -4.0 + Math.sin(t * 3) * 1.5 : 0;
        mouthNow += (targetMouth(now) - mouthNow) * 0.45f;

        if (now >= nextBlink) { blinkStart = now; nextBlink = now + 2500 + rnd.nextInt(3500); }
        double bt = (now - blinkStart) / 150.0;
        double lid = (bt >= 0 && bt < 2) ? (bt < 1 ? bt : 2 - bt) : 0;

        if (fx) {
            // 4.2: real 3D head motion: a slow turn, a tilt on nods and while thinking, seen through a perspective camera.
            float yaw = (float) (Math.sin(t * 0.45) * 4.5 + (m == LISTENING ? 1.5 : 0));
            float pitch = (float) (-nod * 0.35 / getResources().getDisplayMetrics().density + (m == THINKING ? -3 : 0) + Math.sin(t * 0.31) * 1.2);
            cam3d.save();
            cam3d.setLocation(0, 0, -14);
            cam3d.rotateY(yaw);
            cam3d.rotateX(pitch);
            cam3d.getMatrix(m3d);
            cam3d.restore();
            m3d.preTranslate(-w / 2f, -h * 0.42f);
            m3d.postTranslate(w / 2f, h * 0.42f);
            canvas.save();
            canvas.concat(m3d);
        }
        if (photo != null) drawPhoto(canvas, w, h, lean, breathe + nod + think, lid);
        else drawCartoon(canvas, w, h, lean, breathe + nod + think, lid, m);
        if (fx) { canvas.restore(); drawFx(canvas, w, h, t, m); }
        postInvalidateOnAnimation();
    }

    private void drawPhoto(Canvas c, int w, int h, double dx, double dy, double lid) {
        int pw = photo.getWidth(), ph = photo.getHeight();
        // With effects on, fill the screen (a little over) so the 3D turn never shows the photo's edges.
        float scale = fx ? Math.max((float) w / pw, (float) h / ph) * 1.08f : Math.min((float) w / pw, (float) h / ph);
        float ox = (w - pw * scale) / 2f + (float) dx, oy = (h - ph * scale) / 2f + (float) dy;
        c.drawBitmap(photo, null, new RectF(ox, oy, ox + pw * scale, oy + ph * scale), paint);

        int drop = (int) (jawDrop * ph * mouthNow);
        if (drop > 0) {
            int jx0 = (int) ((mouthX - jawHalfWidth) * pw), jx1 = (int) ((mouthX + jawHalfWidth) * pw);
            int my = (int) (mouthY * ph), cy = (int) (chinY * ph), feather = (int) (0.06 * ph);
            jx0 = Math.max(0, jx0); jx1 = Math.min(pw, jx1);
            cy = Math.min(cy, ph - feather - 1);
            c.save();
            Path clip = new Path();
            clip.addOval(new RectF(ox + jx0 * scale, oy + (float) (my - (cy - my) * 0.4) * scale,
                    ox + jx1 * scale, oy + (cy + feather) * scale), Path.Direction.CW);
            c.clipPath(clip);
            int gap = Math.max(drop, (int) (0.012 * ph));
            blit(c, jx0, my - gap, jx1, my, ox, oy, scale, my - gap, my + drop);
            blit(c, jx0, my, jx1, cy, ox, oy, scale, my + drop, cy + drop);
            blit(c, jx0, cy, jx1, cy + feather, ox, oy, scale, cy + drop, cy + feather);
            c.restore();

            double hw = mouthHalfWidth * (0.78 - 0.12 * mouthNow);
            double mx0 = (mouthX - hw) * pw, mx1 = (mouthX + hw) * pw;
            Path mouth = new Path();
            for (int i = 0; i <= 20; i++) {
                double tt = i / 20.0, x = mx0 + (mx1 - mx0) * tt, bulge = Math.sin(tt * Math.PI);
                float px = ox + (float) x * scale, py = oy + (float) (my - drop * 0.12 * bulge) * scale;
                if (i == 0) mouth.moveTo(px, py); else mouth.lineTo(px, py);
            }
            for (int i = 20; i >= 0; i--) {
                double tt = i / 20.0, x = mx0 + (mx1 - mx0) * tt, bulge = Math.pow(Math.sin(tt * Math.PI), 0.8);
                mouth.lineTo(ox + (float) x * scale, oy + (float) (my + drop * 1.05 * bulge) * scale);
            }
            mouth.close();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.rgb(52, 20, 22));
            c.drawPath(mouth, p);
            if (mouthNow > 0.45f) {
                Path teeth = new Path();
                for (int i = 4; i <= 16; i++) {
                    double tt = i / 20.0, x = mx0 + (mx1 - mx0) * tt, bulge = Math.sin(tt * Math.PI);
                    float px = ox + (float) x * scale, py = oy + (float) (my - drop * 0.12 * bulge) * scale;
                    if (i == 4) teeth.moveTo(px, py); else teeth.lineTo(px, py);
                }
                for (int i = 16; i >= 4; i--) {
                    double tt = i / 20.0, x = mx0 + (mx1 - mx0) * tt, bulge = Math.sin(tt * Math.PI);
                    teeth.lineTo(ox + (float) x * scale, oy + (float) (my + drop * 0.28 * bulge) * scale);
                }
                teeth.close();
                p.setColor(Color.rgb(222, 216, 205));
                c.drawPath(teeth, p);
            }
        }

        if (lid > 0.02) {
            double[][] eyes = {{eyeLx, eyeLy, eyeLrx, eyeLry}, {eyeRx, eyeRy, eyeRrx, eyeRry}};
            Paint lash = new Paint(Paint.ANTI_ALIAS_FLAG);
            lash.setColor(Color.rgb(25, 15, 12));
            lash.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
            for (double[] e : eyes) {
                int sx0 = (int) ((e[0] - e[2]) * pw), sx1 = (int) ((e[0] + e[2]) * pw);
                int sy0 = (int) ((e[1] - e[3] * 1.15) * ph), sy1 = (int) ((e[1] + e[3] * 1.15) * ph);
                int k = Math.max(4, (int) ((sy1 - sy0) * 0.3));
                if (sy0 - k < 0) continue;
                RectF eye = new RectF(ox + sx0 * scale, oy + sy0 * scale, ox + sx1 * scale, oy + sy1 * scale);
                float bottom = eye.top + (float) (eye.height() * lid);
                c.save();
                Path clip = new Path();
                clip.addOval(eye, Path.Direction.CW);
                c.clipPath(clip);
                c.drawBitmap(photo, new Rect(sx0, sy0 - k, sx1, sy0), new RectF(eye.left, eye.top, eye.right, bottom), paint);
                c.drawLine(eye.left, bottom, eye.right, bottom, lash);
                c.restore();
            }
        }
    }

    /** 4.2 VFX: mood-colored halo and rim light, drifting light motes, a slow light sweep, and a vignette. */
    private void drawFx(Canvas c, int w, int h, double t, int m) {
        float d = getResources().getDisplayMetrics().density;
        int tint = m == THINKING ? 0xFF9B5CFF : m == SPEAKING || talking ? 0xFF5CF2E0 : m == LISTENING ? 0xFF38C8FF : 0xFF6E8BFF;
        float pulse = (float) (0.55 + 0.25 * Math.sin(t * 2.2) + 0.5 * mouthNow);
        float cx = w / 2f, cy = h * 0.40f, r = Math.min(w, h) * 0.62f;
        fxPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        // halo ring
        fxPaint.setStyle(Paint.Style.STROKE);
        fxPaint.setStrokeWidth(3 * d);
        fxPaint.setShader(null);
        fxPaint.setColor(tint);
        fxPaint.setAlpha((int) (70 * pulse));
        c.drawCircle(cx, cy, r * 0.82f, fxPaint);
        fxPaint.setStrokeWidth(14 * d);
        fxPaint.setAlpha((int) (22 * pulse));
        c.drawCircle(cx, cy, r * 0.82f, fxPaint);
        fxPaint.setStyle(Paint.Style.FILL);
        // rim light from both sides
        int a = (int) (60 * pulse);
        fxPaint.setShader(new LinearGradient(0, 0, w * 0.35f, 0, (tint & 0x00FFFFFF) | (a << 24), 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w * 0.35f, h, fxPaint);
        fxPaint.setShader(new LinearGradient(w, 0, w * 0.65f, 0, 0x009B5CFF | (a << 24), 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(w * 0.65f, 0, w, h, fxPaint);
        // light sweep, every ~7 s
        double sweep = (t % 7.0) / 7.0;
        if (sweep < 0.45) {
            float y = (float) (h * (sweep / 0.45) * 1.2 - h * 0.1);
            fxPaint.setShader(new LinearGradient(0, y - 40 * d, 0, y + 40 * d,
                    new int[]{0x00FFFFFF, 0x1AFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, y - 40 * d, w, y + 40 * d, fxPaint);
        }
        // drifting motes
        fxPaint.setShader(null);
        for (float[] p : motes) {
            p[1] -= p[2] / 60f;
            if (p[1] < -0.02f) { p[1] = 1.02f; p[0] = rnd.nextFloat(); }
            float x = p[0] * w + (float) Math.sin(t + p[0] * 9) * 6 * d;
            fxPaint.setColor(p[0] < 0.5f ? 0xFF38C8FF : 0xFFB18CFF);
            fxPaint.setAlpha((int) (90 + 80 * Math.sin(t * 2 + p[3] * 5)));
            c.drawCircle(x, p[1] * h, p[3] * d, fxPaint);
        }
        fxPaint.setXfermode(null);
        // vignette
        fxPaint.setShader(new RadialGradient(cx, h * 0.45f, Math.max(w, h) * 0.75f,
                new int[]{0x00000000, 0x00000000, 0x99000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fxPaint);
        fxPaint.setShader(null);
    }

    private void blit(Canvas c, int sx0, int sy0, int sx1, int sy1, float ox, float oy, float scale, int dy0, int dy1) {
        if (sy1 <= sy0 || dy1 <= dy0 || sy0 < 0 || sy1 > photo.getHeight()) return;
        c.drawBitmap(photo, new Rect(sx0, sy0, sx1, sy1),
                new RectF(ox + sx0 * scale, oy + dy0 * scale, ox + sx1 * scale, oy + dy1 * scale), paint);
    }

    private void drawCartoon(Canvas c, int w, int h, double dx, double dy, double lid, int m) {
        float cx = w / 2f + (float) dx, cy = h / 2f + (float) dy, r = Math.min(w, h) / 3f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(141, 85, 60));
        c.drawOval(new RectF(cx - r, cy - r * 1.2f, cx + r, cy + r * 1.2f), p);
        for (int side = -1; side <= 1; side += 2) {
            float ex = cx + side * r * 0.4f, ey = cy - r / 4, er = r / 7;
            float open = (float) (er * (1.0 - lid));
            p.setColor(Color.rgb(245, 245, 240));
            c.drawOval(new RectF(ex - er, ey - open, ex + er, ey + open + 1), p);
            if (open > 2) {
                p.setColor(Color.rgb(30, 20, 18));
                float up = m == THINKING ? -er / 3 : 0;
                c.drawCircle(ex, ey + up, er / 2, p);
            }
        }
        float mw = r / 2, mh = 2 + r / 3 * mouthNow;
        p.setColor(Color.rgb(30, 20, 18));
        c.drawOval(new RectF(cx - mw, cy + r / 2 - mh / 2, cx + mw, cy + r / 2 + mh / 2 + 2), p);
    }
}
