package com.snjackson.callvars;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * 4.0 Creative Studio frame renderer (on the phone, Canvas): 3D scenes with camera moves, 4D physics (3D + time), 5D-7D
 * projected geometry, image camera moves and depth parallax, layered VFX (particles, light leaks, grain, vignette, color
 * grade), titles and transitions. One instance per shot; frames are asked for in time order (it restarts if time goes back).
 * Media3 Transformer draws these frames over (or as) each shot when the movie is assembled.
 */
final class StudioRenderer {
    final JSONObject shot;
    final int w, h;
    final double duration;
    private final String kind;
    private Physics4D sim;
    private final Physics4D.Camera cam = new Physics4D.Camera();
    private NDGeometry nd;
    private Bitmap image, depth, scratch, accum;
    private int[] imgPx, depthPx, outPx;
    private int pw, ph;
    private double lastT = -1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random(11);
    private final boolean opaque;
    // Xfermodes (Paint.setBlendMode needs Android 10; the app supports Android 8).
    private static final PorterDuffXfermode ADD = new PorterDuffXfermode(PorterDuff.Mode.ADD), SCREEN = new PorterDuffXfermode(PorterDuff.Mode.SCREEN),
            SRC = new PorterDuffXfermode(PorterDuff.Mode.SRC);

    StudioRenderer(JSONObject shot, int w, int h) {
        this.shot = shot;
        this.w = w;
        this.h = h;
        this.duration = Math.max(0.5, shot.optDouble("duration", 4));
        this.kind = shot.optString("kind", "scene3d");
        this.opaque = kind.equals("scene3d") || kind.equals("physics") || kind.equals("ndim") || kind.equals("title_card") || kind.equals("image");
        reset();
    }

    boolean opaque() { return opaque; }

    private void reset() {
        lastT = -1;
        if (kind.equals("physics")) sim = new Physics4D(shot.optString("sim", "rigid"), shot.optLong("seed", 7));
        if (kind.equals("ndim") || hasVfx("ndim") || "hypercube".equals(shot.optString("transition"))) {
            nd = NDGeometry.of(shot.optString("shape", "cube"), shot.optInt("dims", kind.equals("ndim") ? 4 : 4));
        }
        if (kind.equals("image") && image == null) loadImage();
        cam.x = 0; cam.y = 2; cam.z = 7; cam.vx = cam.vy = cam.vz = 0;
        cam.shake = "handheld".equals(shot.optString("camera")) ? 0.05 : 0.012;
    }

    private boolean hasVfx(String name) {
        JSONArray v = shot.optJSONArray("vfx");
        if (v != null) for (int i = 0; i < v.length(); i++) if (v.optString(i).contains(name)) return true;
        return false;
    }

    private void loadImage() {
        String f = shot.optString("file", "");
        if (f.isEmpty()) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f, o);
        int scale = 1;
        while (o.outWidth / scale > 1600 || o.outHeight / scale > 1600) scale *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = scale;
        image = BitmapFactory.decodeFile(f, o);
        String d = shot.optString("depth_file", "");
        if (image != null && "parallax".equals(shot.optString("move"))) {
            // Work at a smaller size for the per-pixel parallax warp, then scale up when drawing.
            pw = Math.min(640, image.getWidth());
            ph = (int) ((long) pw * image.getHeight() / image.getWidth());
            Bitmap small = Bitmap.createScaledBitmap(image, pw, ph, true);
            imgPx = new int[pw * ph];
            small.getPixels(imgPx, 0, pw, 0, 0, pw, ph);
            depthPx = new int[pw * ph];
            Bitmap dm = d.isEmpty() ? null : BitmapFactory.decodeFile(d);
            if (dm != null) {
                Bitmap ds = Bitmap.createScaledBitmap(dm, pw, ph, true);
                ds.getPixels(depthPx, 0, pw, 0, 0, pw, ph);
                for (int i = 0; i < depthPx.length; i++) depthPx[i] = Color.red(depthPx[i]);          // bright = near
            } else {
                // No depth map: an estimated depth (lower in the frame = nearer, center slightly nearer).
                for (int y = 0; y < ph; y++) for (int x = 0; x < pw; x++) {
                    double cx = (x - pw / 2.0) / pw;
                    depthPx[y * pw + x] = (int) Math.max(0, Math.min(255, 255 * (0.25 + 0.6 * y / (double) ph - 0.3 * cx * cx)));
                }
            }
            outPx = new int[pw * ph];
            scratch = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        }
    }

    /** Draws the frame at local time t (seconds) onto c (w x h). */
    void draw(Canvas c, double t) {
        if (t < lastT - 1e-6) reset();
        lastT = t;
        if (opaque) c.drawColor(Color.BLACK); else c.drawColor(0, PorterDuff.Mode.CLEAR);
        boolean blur = shot.optBoolean("motion_blur", kind.equals("physics"));
        if (kind.equals("physics") && blur) motionBlurred(c, t);
        else base(c, t);
        overlays(c, t);
        title(c, t);
        transitions(c, t);
    }

    private void base(Canvas c, double t) {
        switch (kind) {
            case "scene3d": scene3d(c, t); break;
            case "physics": physics(c, t); break;
            case "ndim": ndim(c, t, 1f, true); break;
            case "image": imageMove(c, t); break;
            case "title_card": c.drawColor(0xFF07070C); break;
            default: break;   // video shots: only overlays
        }
        String g = shot.optString("grade", "");
        if (opaque && !g.isEmpty() && !"none".equals(g)) grade(c, g);
    }

    /** Real motion blur: several sub-frames inside the shutter interval (180 degrees at 30 fps), averaged. */
    private void motionBlurred(Canvas c, double t) {
        if (accum == null) { accum = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); scratch = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }
        int subs = 4;
        double shutter = 0.5 / 30.0;
        Canvas ac = new Canvas(accum), sc = new Canvas(scratch);
        Paint avg = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < subs; i++) {
            double ts = Math.max(0, t - shutter + shutter * (i + 1) / subs);
            sc.drawColor(Color.BLACK);
            physics(sc, ts);
            avg.setAlpha(255 / (i + 1));
            if (i == 0) ac.drawBitmap(scratch, 0, 0, null); else ac.drawBitmap(scratch, 0, 0, avg);
        }
        c.drawBitmap(accum, 0, 0, null);
        String g = shot.optString("grade", "");
        if (!g.isEmpty() && !"none".equals(g)) grade(c, g);
    }

    // ---------------------------------------------------------------- 3D camera and projection

    private double ex, ey, ez, fx, fy, fz, rx, ry, rz, ux, uy, uz, focal;

    private void lookAt(double eyeX, double eyeY, double eyeZ, double tx, double ty, double tz, double fovDeg) {
        ex = eyeX; ey = eyeY; ez = eyeZ;
        fx = tx - ex; fy = ty - ey; fz = tz - ez;
        double fl = Math.sqrt(fx * fx + fy * fy + fz * fz); fx /= fl; fy /= fl; fz /= fl;
        rx = fz; ry = 0; rz = -fx;                                   // right = forward x up(0,1,0)
        double rl = Math.sqrt(rx * rx + rz * rz); if (rl < 1e-9) { rx = 1; rl = 1; } rx /= rl; rz /= rl;
        ux = ry * fz - rz * fy; uy = rz * fx - rx * fz; uz = rx * fy - ry * fx;
        focal = (Math.min(w, h) / 2.0) / Math.tan(Math.toRadians(fovDeg) / 2);
    }

    /** Projects a world point; returns {sx, sy, depth}; depth &lt;= 0 means behind the camera. */
    private double[] proj(double x, double y, double z) {
        double dx = x - ex, dy = y - ey, dz = z - ez;
        double cz = dx * fx + dy * fy + dz * fz;
        double cx = dx * rx + dy * ry + dz * rz;
        double cy = dx * ux + dy * uy + dz * uz;
        if (cz < 0.05) return new double[]{0, 0, -1};
        return new double[]{w / 2.0 - cx * focal / cz, h / 2.0 - cy * focal / cz, cz};
    }

    /** Camera position for the shot's move at time t (target is the origin area). */
    private void cameraMove(double t, double radius, double height, double targetY) {
        String m = shot.optString("camera", "orbit");
        double u = t / duration;
        double tx, ty, tz;
        switch (m) {
            case "dolly": tx = 0; ty = height; tz = radius * (1.25 - 0.55 * u); break;
            case "push_in": tx = 0.3 * Math.sin(u * 2); ty = height * 0.8; tz = radius * (1.1 - 0.6 * ease(u)); break;
            case "crane": tx = radius * 0.4; ty = height * (0.3 + 1.4 * ease(u)); tz = radius; break;
            case "static": tx = radius * 0.5; ty = height; tz = radius * 0.85; break;
            case "handheld": tx = radius * 0.55; ty = height * 0.9; tz = radius * 0.8; break;
            default: { double ang = u * Math.PI * 0.9 + 0.3; tx = Math.sin(ang) * radius; ty = height; tz = Math.cos(ang) * radius; }
        }
        if (t == 0 || lastCamT < 0 || t < lastCamT) { cam.x = tx; cam.y = ty; cam.z = tz; cam.vx = cam.vy = cam.vz = 0; lastCamT = 0; }
        while (lastCamT < t) { cam.follow(tx, ty, tz, 1.0 / 120, lastCamT); lastCamT += 1.0 / 120; }
        lookAt(cam.x, cam.y, cam.z, 0, targetY, 0, shot.optDouble("fov", 50));
    }

    private double lastCamT = -1;

    private static double ease(double u) { u = Math.max(0, Math.min(1, u)); return u * u * (3 - 2 * u); }

    // ---------------------------------------------------------------- Faces

    private static final class Face {
        float[] xy; double depth; int color;
    }

    private final List<Face> faces = new ArrayList<>();

    private static final double LX = -0.45, LY = 0.8, LZ = 0.4;  // light direction (normalized below)

    private int shade(int color, double nx, double ny, double nz) {
        double ll = Math.sqrt(LX * LX + LY * LY + LZ * LZ);
        double d = Math.max(0, (nx * LX + ny * LY + nz * LZ) / ll);
        double k = 0.28 + 0.72 * d;
        return Color.argb(Color.alpha(color), (int) Math.min(255, Color.red(color) * k), (int) Math.min(255, Color.green(color) * k), (int) Math.min(255, Color.blue(color) * k));
    }

    private void quad(double[][] v, int color) {
        double[][] s = new double[4][];
        double depth = 0;
        for (int i = 0; i < 4; i++) { s[i] = proj(v[i][0], v[i][1], v[i][2]); if (s[i][2] <= 0) return; depth += s[i][2]; }
        // normal for shading and back-face culling
        double ax = v[1][0] - v[0][0], ay = v[1][1] - v[0][1], az = v[1][2] - v[0][2];
        double bx = v[3][0] - v[0][0], by = v[3][1] - v[0][1], bz = v[3][2] - v[0][2];
        double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1e-12) return;
        nx /= nl; ny /= nl; nz /= nl;
        double cx = (v[0][0] + v[2][0]) / 2 - ex, cy = (v[0][1] + v[2][1]) / 2 - ey, cz = (v[0][2] + v[2][2]) / 2 - ez;
        if (nx * cx + ny * cy + nz * cz > 0) { nx = -nx; ny = -ny; nz = -nz; }
        Face f = new Face();
        f.xy = new float[]{(float) s[0][0], (float) s[0][1], (float) s[1][0], (float) s[1][1], (float) s[2][0], (float) s[2][1], (float) s[3][0], (float) s[3][1]};
        f.depth = depth / 4;
        f.color = shade(color, nx, ny, nz);
        faces.add(f);
    }

    private void box(double x, double y, double z, double sx, double sy, double sz, double rotY, int color) {
        double[][] c = new double[8][3];
        for (int i = 0; i < 8; i++) {
            double lx = ((i & 1) == 0 ? -sx : sx) / 2, ly = ((i & 2) == 0 ? -sy : sy) / 2, lz = ((i & 4) == 0 ? -sz : sz) / 2;
            double cs = Math.cos(rotY), sn = Math.sin(rotY);
            c[i][0] = x + lx * cs - lz * sn; c[i][1] = y + ly; c[i][2] = z + lx * sn + lz * cs;
        }
        int[][] q = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};
        for (int[] f : q) quad(new double[][]{c[f[0]], c[f[1]], c[f[2]], c[f[3]]}, color);
    }

    private void sphere(double x, double y, double z, double r, int color, int seg) {
        for (int i = 0; i < seg; i++) for (int j = 0; j < seg / 2; j++) {
            double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
            double b0 = Math.PI * j / (seg / 2) - Math.PI / 2, b1 = Math.PI * (j + 1) / (seg / 2) - Math.PI / 2;
            double[][] v = {pt(x, y, z, r, a0, b0), pt(x, y, z, r, a1, b0), pt(x, y, z, r, a1, b1), pt(x, y, z, r, a0, b1)};
            quad(v, color);
        }
    }

    private static double[] pt(double x, double y, double z, double r, double a, double b) {
        return new double[]{x + r * Math.cos(b) * Math.cos(a), y + r * Math.sin(b), z + r * Math.cos(b) * Math.sin(a)};
    }

    private void flush(Canvas c) {
        Collections.sort(faces, (a, b) -> Double.compare(b.depth, a.depth));
        Path path = new Path();
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        fp.setStyle(Paint.Style.FILL);
        for (Face f : faces) {
            path.reset();
            path.moveTo(f.xy[0], f.xy[1]);
            for (int i = 2; i < f.xy.length; i += 2) path.lineTo(f.xy[i], f.xy[i + 1]);
            path.close();
            fp.setColor(f.color);
            c.drawPath(path, fp);
        }
        faces.clear();
    }

    private void sky(Canvas c, int top, int bottom) {
        p.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    private void groundGrid(Canvas c, int color, double size, double step) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, w / 900f));
        p.setColor(color);
        for (double v = -size; v <= size + 1e-9; v += step) {
            line3(c, v, 0, -size, v, 0, size);
            line3(c, -size, 0, v, size, 0, v);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void line3(Canvas c, double x0, double y0, double z0, double x1, double y1, double z1) {
        double[] a = proj(x0, y0, z0), b = proj(x1, y1, z1);
        if (a[2] <= 0 || b[2] <= 0) return;
        c.drawLine((float) a[0], (float) a[1], (float) b[0], (float) b[1], p);
    }

    // ---------------------------------------------------------------- 3D scenes

    private void scene3d(Canvas c, double t) {
        String s = shot.optString("scene", "city");
        switch (s) {
            case "tunnel": tunnel(c, t); return;
            case "planets": planets(c, t); return;
            case "terrain": terrain(c, t); return;
            case "turntable": turntable(c, t); return;
            default: city(c, t);
        }
    }

    private void city(Canvas c, double t) {
        sky(c, 0xFF0B1026, 0xFF3A2A5A);
        cameraMove(t, 9, 4, 0.8);
        groundGrid(c, 0x553D7BFF, 6, 1);
        Random r = new Random(3);
        for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
            double hgt = 0.5 + r.nextDouble() * 3;
            int col = Color.HSVToColor(new float[]{200 + r.nextInt(80), 0.45f, 0.95f});
            box(i * 1.5, hgt / 2, j * 1.5, 0.9, hgt, 0.9, 0, col);
        }
        flush(c);
    }

    private void tunnel(Canvas c, double t) {
        c.drawColor(0xFF04020A);
        lookAt(0, 0, 0, 0, 0, -1, 70);
        p.setStyle(Paint.Style.STROKE);
        double speed = 6;
        for (int i = 0; i < 40; i++) {
            double z = -((i * 1.2 - (t * speed) % 1.2) + 0.5);
            double twist = t * 0.6 + i * 0.12;
            int col = Color.HSVToColor((int) (255 * Math.max(0, 1 + z / 48)), new float[]{(float) ((280 + i * 9 + t * 40) % 360), 0.8f, 1f});
            p.setColor(col);
            p.setStrokeWidth((float) Math.max(1, 6 / -z));
            Path ring = new Path();
            for (int k = 0; k <= 6; k++) {
                double a = twist + k * Math.PI / 3;
                double[] s = proj(Math.cos(a) * 2, Math.sin(a) * 2, z);
                if (s[2] <= 0) continue;
                if (k == 0) ring.moveTo((float) s[0], (float) s[1]); else ring.lineTo((float) s[0], (float) s[1]);
            }
            c.drawPath(ring, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void planets(Canvas c, double t) {
        c.drawColor(0xFF020208);
        stars(c, 220);
        cameraMove(t, 10, 3, 0);
        sphere(0, 0, 0, 1.2, 0xFFFFC24A, 16);
        double[][] orbits = {{2.4, 0.9, 0.3, 0xFF4AA3FF}, {3.6, 0.55, 0.45, 0xFFFF6A4A}, {5.0, 0.35, 0.6, 0xFF7CFF8A}};
        for (double[] o : orbits) {
            double a = t * o[1] + o[0];
            sphere(Math.cos(a) * o[0], 0, Math.sin(a) * o[0], o[2], (int) (long) o[3], 12);
        }
        flush(c);
        glow(c, proj(0, 0, 0), 0xFFFFB020, 0.35f);
    }

    private void terrain(Canvas c, double t) {
        sky(c, 0xFF101830, 0xFFFF8A50);
        double fly = t * 2.5;
        lookAt(0, 2.2 + 0.3 * Math.sin(t * 0.7), 6 - fly, 0, 1.2, -4 - fly, 60);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, w / 700f));
        for (int zi = 0; zi < 40; zi++) {
            double z = Math.floor(-fly) - zi * 0.5 + 4;
            Path line = new Path();
            boolean started = false;
            for (int xi = -20; xi <= 20; xi++) {
                double x = xi * 0.5;
                double y = 0.6 * Math.sin(x * 0.7 + z * 0.3) * Math.cos(z * 0.4) + 0.3 * Math.sin(x * 1.9 - z * 0.8);
                double[] s = proj(x, y, z);
                if (s[2] <= 0) { started = false; continue; }
                if (!started) { line.moveTo((float) s[0], (float) s[1]); started = true; } else line.lineTo((float) s[0], (float) s[1]);
            }
            p.setColor(Color.argb((int) (220 * (1 - zi / 40.0)), 120, 220, 255));
            c.drawPath(line, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void turntable(Canvas c, double t) {
        sky(c, 0xFF15151C, 0xFF050507);
        cameraMove(t, 5, 1.6, 0.8);
        box(0, 0.15, 0, 2.2, 0.3, 2.2, t * 0.4, 0xFF2A2A33);
        flush(c);
        double[] center = proj(0, 1.2, 0);
        if (image == null && !shot.optString("file").isEmpty()) loadImage();
        if (image != null && center[2] > 0) {
            float size = (float) (1.6 * focal / center[2]);
            float aspect = image.getWidth() / (float) image.getHeight();
            float squash = (float) Math.abs(Math.cos(t * 0.8));          // the product card turns on the pedestal
            android.graphics.RectF r = new android.graphics.RectF((float) center[0] - size * aspect / 2 * Math.max(0.08f, squash), (float) center[1] - size / 2,
                    (float) center[0] + size * aspect / 2 * Math.max(0.08f, squash), (float) center[1] + size / 2);
            c.drawBitmap(image, null, r, new Paint(Paint.FILTER_BITMAP_FLAG));
        } else {
            sphere(0, 1.1, 0, 0.7, 0xFFE0E0EA, 18);
            flush(c);
        }
        glow(c, proj(0, 0.32, 0), 0xFF7AA8FF, 0.25f);
    }

    private void stars(Canvas c, int n) {
        Random r = new Random(5);
        p.setColor(Color.WHITE);
        for (int i = 0; i < n; i++) { p.setAlpha(60 + r.nextInt(190)); c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, 0.6f + r.nextFloat() * 1.6f, p); }
        p.setAlpha(255);
    }

    private void glow(Canvas c, double[] s, int color, float radiusFrac) {
        if (s[2] <= 0) return;
        float r = Math.min(w, h) * radiusFrac;
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient((float) s[0], (float) s[1], r, Color.argb(140, Color.red(color), Color.green(color), Color.blue(color)), 0, Shader.TileMode.CLAMP));
        g.setXfermode(SCREEN);
        c.drawCircle((float) s[0], (float) s[1], r, g);
    }

    // ---------------------------------------------------------------- 4D: physics

    private void physics(Canvas c, double t) {
        String s = sim.scene;
        boolean dark = s.equals("fire") || s.equals("sparks") || s.equals("smoke");
        sky(c, dark ? 0xFF05050A : 0xFF1B2333, dark ? 0xFF12100E : 0xFF404A5E);
        sim.advanceTo(t);
        cameraMove(t, s.equals("cloth") ? 6.5 : 7.5, s.equals("fire") || s.equals("smoke") ? 1.8 : 3.2, s.equals("cloth") ? 1.6 : 0.8);
        groundGrid(c, dark ? 0x33FFFFFF : 0x55FFFFFF, 4, 0.5);
        for (Physics4D.Body b : sim.bodies) {
            if (b.crate) box(b.x, b.y, b.z, b.r * 1.5, b.r * 1.5, b.r * 1.5, b.spin, b.color);
            else sphere(b.x, b.y, b.z, b.r, b.color, 12);
        }
        if (sim.cx != null) {
            int cw = sim.clothW;
            for (int j = 0; j + 1 < sim.clothH; j++) for (int i = 0; i + 1 < cw; i++) {
                int k = j * cw + i;
                quad(new double[][]{{sim.cx[k], sim.cy[k], sim.cz[k]}, {sim.cx[k + 1], sim.cy[k + 1], sim.cz[k + 1]},
                        {sim.cx[k + cw + 1], sim.cy[k + cw + 1], sim.cz[k + cw + 1]}, {sim.cx[k + cw], sim.cy[k + cw], sim.cz[k + cw]}},
                        ((i / 3 + j / 3) % 2 == 0) ? 0xFFD03A4A : 0xFFE8E2D8);
            }
            sphere(sim.sphereX, sim.sphereY, sim.sphereZ, sim.sphereR * 0.97, 0xFF6C7A90, 14);
        }
        flush(c);
        Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (Physics4D.Particle q : sim.fluid) {
            double[] sp = proj(q.x, q.y, q.z);
            if (sp[2] <= 0) continue;
            float r = (float) (q.size * focal / sp[2]);
            pp.setShader(new RadialGradient((float) sp[0] - r * 0.3f, (float) sp[1] - r * 0.3f, r * 1.2f, 0xFFB8E4FF, 0xFF1A6FD8, Shader.TileMode.CLAMP));
            c.drawCircle((float) sp[0], (float) sp[1], r, pp);
        }
        pp.setShader(null);
        particles(c, sim.particles);
    }

    private void particles(Canvas c, List<Physics4D.Particle> list) {
        Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (Physics4D.Particle q : list) {
            double[] sp = proj(q.x, q.y, q.z);
            if (sp[2] <= 0) continue;
            double life = q.age / q.life;
            float r = (float) Math.max(1, q.size * focal / sp[2]);
            int col;
            if (q.kind == 0) {          // fire: white-yellow -> orange -> dark red, additive
                int g = (int) (230 * (1 - life)), rr = 255, b = (int) (120 * Math.max(0, 1 - life * 3));
                col = Color.argb((int) (200 * (1 - life)), rr, g, b);
                pp.setXfermode(ADD);
            } else if (q.kind == 1) {   // smoke: grey, fades and grows
                int g = (int) (90 + 60 * life);
                col = Color.argb((int) (110 * (1 - life)), g, g, g);
                pp.setXfermode(null);
            } else {                    // sparks: streak along velocity
                pp.setXfermode(ADD);
                double[] tail = proj(q.x - q.vx * 0.03, q.y - q.vy * 0.03, q.z - q.vz * 0.03);
                pp.setStrokeWidth(Math.max(1.5f, r));
                pp.setColor(Color.argb((int) (255 * (1 - life)), 255, 200, 90));
                if (tail[2] > 0) c.drawLine((float) sp[0], (float) sp[1], (float) tail[0], (float) tail[1], pp);
                continue;
            }
            pp.setShader(new RadialGradient((float) sp[0], (float) sp[1], r, col, col & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle((float) sp[0], (float) sp[1], r, pp);
            pp.setShader(null);
        }
        pp.setXfermode(null);
    }

    // ---------------------------------------------------------------- 5D-7D: projected n-dimensional shapes

    private void ndim(Canvas c, double t, float scale, boolean background) {
        if (nd == null) nd = NDGeometry.of(shot.optString("shape", "cube"), shot.optInt("dims", 4));
        if (background) { c.drawColor(0xFF03030A); stars(c, 160); }
        double[][] v = nd.project3(t, shot.optDouble("speed", 0.6), 1.5 + Math.sqrt(nd.n));
        double ang = t * 0.25;
        lookAt(Math.sin(ang) * 7 / scale, 1.2 / scale, Math.cos(ang) * 7 / scale, 0, 0, 0, 45);
        Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
        lp.setStrokeCap(Paint.Cap.ROUND);
        lp.setXfermode(ADD);
        double[][] s = new double[v.length][];
        for (int i = 0; i < v.length; i++) s[i] = proj(v[i][0], v[i][1], v[i][2]);
        for (int[] e : nd.edges) {
            double[] a = s[e[0]], b = s[e[1]];
            if (a[2] <= 0 || b[2] <= 0) continue;
            double depthCue = (v[e[0]][3] + v[e[1]][3]) / 2;   // position along the extra dimensions -> hue
            float hue = (float) (190 + 150 * depthCue) % 360;
            int col = Color.HSVToColor(200, new float[]{hue, 0.75f, 1f});
            lp.setColor(col);
            lp.setStrokeWidth((float) Math.max(1.2, Math.min(w, h) / 260.0 * 6 / ((a[2] + b[2]) / 2)));
            c.drawLine((float) a[0], (float) a[1], (float) b[0], (float) b[1], lp);
        }
        lp.setStyle(Paint.Style.FILL);
        for (int i = 0; i < s.length; i++) {
            if (s[i][2] <= 0) continue;
            lp.setColor(Color.HSVToColor(230, new float[]{(float) (190 + 150 * v[i][3]) % 360, 0.4f, 1f}));
            c.drawCircle((float) s[i][0], (float) s[i][1], (float) Math.max(2, Math.min(w, h) / 120.0 * 5 / s[i][2]), lp);
        }
        if (background && shot.optBoolean("label", true)) {
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(0xAAFFFFFF);
            tp.setTextSize(Math.min(w, h) / 34f);
            String label = nd.n <= 4 ? nd.name + " \u00B7 " + (nd.n == 4 ? "4D shape projected to 3D" : "3D")
                    : nd.name + " \u00B7 projection of " + nd.n + "D space (visualization)";
            c.drawText(label, Math.min(w, h) / 30f, h - Math.min(w, h) / 24f, tp);
        }
    }

    // ---------------------------------------------------------------- Images: camera moves and depth parallax

    private void imageMove(Canvas c, double t) {
        if (image == null) { c.drawColor(0xFF202020); return; }
        double u = ease(t / duration);
        String m = shot.optString("move", "ken_burns");
        if ("parallax".equals(m) && imgPx != null) { parallax(c, t); return; }
        float base = Math.max(w / (float) image.getWidth(), h / (float) image.getHeight());
        float zoom = base * (float) ("push_in".equals(m) ? 1 + 0.25 * u : "pan".equals(m) ? 1.15 : 1.05 + 0.12 * u);
        float dx = (float) ("pan".equals(m) ? (u - 0.5) * 0.12 * w : (u - 0.5) * 0.04 * w);
        Matrix mx = new Matrix();
        mx.postTranslate(-image.getWidth() / 2f, -image.getHeight() / 2f);
        mx.postScale(zoom, zoom);
        mx.postTranslate(w / 2f + dx, h / 2f);
        c.drawBitmap(image, mx, new Paint(Paint.FILTER_BITMAP_FLAG));
    }

    /** 2.5D: every pixel shifts by its depth as the virtual camera moves (backward warp), so near things move more. */
    private void parallax(Canvas c, double t) {
        double u = t / duration;
        double camX = (u - 0.5) * 0.06 * pw, camY = Math.sin(u * Math.PI) * 0.02 * ph, zoom = 1.04 + 0.08 * ease(u);
        double cx = pw / 2.0, cy = ph / 2.0;
        for (int y = 0; y < ph; y++) {
            for (int x = 0; x < pw; x++) {
                double sx = cx + (x - cx) / zoom, sy = cy + (y - cy) / zoom;
                int si = Math.max(0, Math.min(pw - 1, (int) sx)) + Math.max(0, Math.min(ph - 1, (int) sy)) * pw;
                double d = depthPx[si] / 255.0;
                int fx2 = (int) (sx - camX * d), fy2 = (int) (sy - camY * d);
                fx2 = Math.max(0, Math.min(pw - 1, fx2));
                fy2 = Math.max(0, Math.min(ph - 1, fy2));
                outPx[y * pw + x] = imgPx[fy2 * pw + fx2];
            }
        }
        scratch.setPixels(outPx, 0, pw, 0, 0, pw, ph);
        float s = Math.max(w / (float) pw, h / (float) ph);
        android.graphics.RectF dst = new android.graphics.RectF(w / 2f - pw * s / 2, h / 2f - ph * s / 2, w / 2f + pw * s / 2, h / 2f + ph * s / 2);
        c.drawBitmap(scratch, null, dst, new Paint(Paint.FILTER_BITMAP_FLAG));
    }

    // ---------------------------------------------------------------- Layered VFX, grade, titles, transitions

    private Physics4D vfxSim;
    private double vfxT = -1;

    private void overlays(Canvas c, double t) {
        JSONArray v = shot.optJSONArray("vfx");
        if (v == null) return;
        for (int i = 0; i < v.length(); i++) {
            String fx = v.optString(i).toLowerCase(Locale.ROOT);
            if (fx.contains("fire") || fx.contains("sparks") || fx.contains("smoke") || fx.contains("embers")) {
                String scene = fx.contains("fire") ? "fire" : fx.contains("smoke") ? "smoke" : "sparks";
                if (vfxSim == null || !vfxSim.scene.equals(scene) || t < vfxT) { vfxSim = new Physics4D(scene, 3); }
                vfxT = t;
                vfxSim.advanceTo(t);
                lookAt(0, 1.0, 5.5, 0, 1.0, 0, 50);
                particles(c, vfxSim.particles);
            } else if (fx.contains("ndim") || fx.contains("hypercube")) {
                ndim(c, t, 1.4f, false);
            } else if (fx.contains("light_leak") || fx.contains("leak")) {
                Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.setXfermode(SCREEN);
                for (int k = 0; k < 2; k++) {
                    float x = (float) (w * (0.2 + 0.6 * (0.5 + 0.5 * Math.sin(t * 0.7 + k * 2)))), y = (float) (h * (0.3 + 0.4 * k));
                    float r = Math.max(w, h) * 0.6f;
                    g.setShader(new RadialGradient(x, y, r, Color.argb(90, 255, 140 - k * 40, 60), 0, Shader.TileMode.CLAMP));
                    c.drawCircle(x, y, r, g);
                }
            } else if (fx.contains("grain")) {
                Paint g = new Paint();
                Random r = new Random((long) (t * 30));
                g.setStrokeWidth(Math.max(1, w / 640f));
                for (int k = 0; k < w * h / 700; k++) { g.setColor(r.nextBoolean() ? 0x1CFFFFFF : 0x1C000000); c.drawPoint(r.nextInt(w), r.nextInt(h), g); }
            } else if (fx.contains("vignette")) {
                Paint g = new Paint();
                g.setShader(new RadialGradient(w / 2f, h / 2f, (float) Math.hypot(w, h) / 2f, new int[]{0, 0, 0xB0000000}, new float[]{0, 0.6f, 1}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, g);
            } else if (fx.contains("letterbox")) {
                Paint g = new Paint();
                g.setColor(Color.BLACK);
                float bar = h * 0.11f;
                c.drawRect(0, 0, w, bar, g);
                c.drawRect(0, h - bar, w, h, g);
            }
        }
    }

    private void grade(Canvas c, String g) {
        if (accum == null || accum.getWidth() != w) accum = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        // Copy the frame, then draw it back through a color matrix (Canvas has no direct read-back, so render-to-bitmap is used by the caller).
        ColorMatrix m = gradeMatrix(g);
        if (m == null) return;
        Paint gp = new Paint();
        gp.setColorFilter(new ColorMatrixColorFilter(m));
        gp.setXfermode(SRC);
        Bitmap target = frameTarget;
        if (target == null) return;
        Canvas ac = new Canvas(accum);
        ac.drawBitmap(target, 0, 0, null);
        c.drawBitmap(accum, 0, 0, gp);
    }

    /** The bitmap this renderer is drawing into (set by the overlay), needed for color grading. */
    Bitmap frameTarget;

    static ColorMatrix gradeMatrix(String g) {
        ColorMatrix m = new ColorMatrix();
        switch (g) {
            case "teal_orange": m.set(new float[]{1.15f, 0, 0, 0, 8, 0, 1.0f, 0.05f, 0, 0, 0, 0.1f, 0.95f, 0, 12, 0, 0, 0, 1, 0}); break;
            case "warm": m.set(new float[]{1.1f, 0, 0, 0, 12, 0, 1.03f, 0, 0, 4, 0, 0, 0.9f, 0, 0, 0, 0, 0, 1, 0}); break;
            case "cool": m.set(new float[]{0.92f, 0, 0, 0, 0, 0, 1.0f, 0, 0, 4, 0, 0, 1.12f, 0, 12, 0, 0, 0, 1, 0}); break;
            case "noir": m.setSaturation(0); ColorMatrix k = new ColorMatrix(new float[]{1.25f, 0, 0, 0, -25, 0, 1.25f, 0, 0, -25, 0, 0, 1.25f, 0, -25, 0, 0, 0, 1, 0}); m.postConcat(k); break;
            case "vivid": m.setSaturation(1.35f); break;
            default: return null;
        }
        return m;
    }

    private void title(Canvas c, double t) {
        JSONObject ti = shot.optJSONObject("title");
        String text = ti == null ? shot.optString("title_text", "") : ti.optString("text", "");
        if (text.isEmpty()) return;
        String sub = ti == null ? "" : ti.optString("sub", "");
        String style = ti == null ? "cinematic" : ti.optString("style", "cinematic");
        double in = Math.min(1, t / 0.8), out = Math.min(1, (duration - t) / 0.6);
        float alpha = (float) Math.max(0, Math.min(in, out));
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTextAlign(Paint.Align.CENTER);
        float size = Math.min(w, h) / (text.length() > 18 ? 13f : 9f);
        tp.setTextSize(size);
        tp.setTypeface("cinematic".equals(style) ? Typeface.create(Typeface.SERIF, Typeface.NORMAL) : Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tp.setLetterSpacing("cinematic".equals(style) ? 0.18f : 0.02f);
        float y = "lower".equals(ti == null ? "" : ti.optString("position")) ? h * 0.82f : h / 2f;
        y += (float) ((1 - in) * size * 0.3);
        if ("neon".equals(style)) {
            tp.setColor(Color.argb((int) (255 * alpha), 255, 80, 200));
            tp.setShadowLayer(size * 0.5f, 0, 0, Color.argb((int) (255 * alpha), 255, 40, 180));
        } else {
            tp.setColor(Color.argb((int) (255 * alpha), 255, 255, 255));
            tp.setShadowLayer(size * 0.15f, 0, size * 0.05f, Color.argb((int) (200 * alpha), 0, 0, 0));
        }
        c.drawText(text.toUpperCase(Locale.ROOT).equals(text) || "cinematic".equals(style) ? text.toUpperCase(Locale.ROOT) : text, w / 2f, y, tp);
        if (!sub.isEmpty()) {
            tp.setTextSize(size * 0.38f);
            tp.setLetterSpacing(0.1f);
            c.drawText(sub, w / 2f, y + size * 0.8f, tp);
        }
    }

    private void transitions(Canvas c, double t) {
        String tr = shot.optString("transition", "fade");
        double tin = shot.optDouble("transition_in", "none".equals(tr) ? 0 : 0.45), tout = shot.optDouble("transition_out", "none".equals(tr) ? 0 : 0.45);
        Paint b = new Paint();
        if ("flash".equals(tr) && t < 0.3) {
            b.setColor(Color.argb((int) (255 * (1 - t / 0.3)), 255, 255, 255));
            c.drawRect(0, 0, w, h, b);
        } else if ("hypercube".equals(tr) && t < 0.8) {
            double k = t / 0.8;
            b.setColor(Color.argb((int) (255 * (1 - k)), 0, 0, 0));
            c.drawRect(0, 0, w, h, b);
            int save = c.save();
            float s = (float) (0.4 + 2.6 * k);
            c.scale(s, s, w / 2f, h / 2f);
            ndim(c, t * 4, 1f, false);
            c.restoreToCount(save);
        } else if (tin > 0 && t < tin) {
            b.setColor(Color.argb((int) (255 * (1 - t / tin)), 0, 0, 0));
            c.drawRect(0, 0, w, h, b);
        }
        if (tout > 0 && duration - t < tout) {
            b.setColor(Color.argb((int) (255 * (1 - (duration - t) / tout)), 0, 0, 0));
            c.drawRect(0, 0, w, h, b);
        }
    }
}
