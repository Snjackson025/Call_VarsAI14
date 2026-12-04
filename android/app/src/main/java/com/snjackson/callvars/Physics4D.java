package com.snjackson.callvars;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 4.0 Creative Studio "4D" = 3D space + time, simulated with real physics at a fixed time step (1/240 s): rigid bodies under
 * gravity with collisions (impulses, restitution, friction), particles (fire, smoke, sparks), cloth (Verlet mass-spring grid),
 * fluid (position-based SPH approximation) and a physical camera (spring-damper with handheld shake). Deterministic for a seed.
 */
final class Physics4D {
    static final double G = -9.81, DT = 1.0 / 240;

    // ---------- Rigid bodies (spheres; "crates" collide by their bounding sphere and tumble from their spin) ----------
    static final class Body {
        double x, y, z, vx, vy, vz, r, mass, restitution = 0.55, spin, spinV;
        boolean crate;
        int color;
    }

    final List<Body> bodies = new ArrayList<>();

    // ---------- Particles ----------
    static final class Particle {
        double x, y, z, vx, vy, vz, life, age, size;
        int kind;  // 0 fire, 1 smoke, 2 spark, 3 fluid
    }

    final List<Particle> particles = new ArrayList<>();

    // ---------- Cloth ----------
    int clothW, clothH;
    double[] cx, cy, cz, px, py, pz;
    boolean[] pinned;
    double rest;

    // ---------- Fluid ----------
    final List<Particle> fluid = new ArrayList<>();

    final Random rnd;
    double time;
    final String scene;
    double wind = 1.5;
    double sphereX = 0, sphereY = 1.1, sphereZ = 0, sphereR = 0.9;  // collider for cloth / fluid demo

    Physics4D(String scene, long seed) {
        this.scene = scene == null ? "rigid" : scene;
        this.rnd = new Random(seed);
        switch (this.scene) {
            case "cloth": initCloth(); break;
            case "fluid": initFluid(); break;
            case "fire": case "smoke": case "sparks": break;
            default: initRigid();
        }
    }

    private void initRigid() {
        int[] colors = {0xFFFF5E3A, 0xFF34C759, 0xFF2D7FF9, 0xFFFFCC00, 0xFFAF52DE, 0xFFFF2D55};
        for (int i = 0; i < 14; i++) {
            Body b = new Body();
            b.r = 0.25 + rnd.nextDouble() * 0.3;
            b.mass = b.r * b.r * b.r * 4;
            b.x = (rnd.nextDouble() - 0.5) * 3; b.z = (rnd.nextDouble() - 0.5) * 3; b.y = 2.5 + i * 0.7;
            b.vx = (rnd.nextDouble() - 0.5) * 1.5; b.vz = (rnd.nextDouble() - 0.5) * 1.5;
            b.crate = i % 3 == 0;
            b.restitution = b.crate ? 0.3 : 0.6;
            b.color = colors[i % colors.length];
            bodies.add(b);
        }
    }

    private void initCloth() {
        clothW = 22; clothH = 16;
        int n = clothW * clothH;
        cx = new double[n]; cy = new double[n]; cz = new double[n]; px = new double[n]; py = new double[n]; pz = new double[n]; pinned = new boolean[n];
        rest = 3.2 / (clothW - 1);
        for (int j = 0; j < clothH; j++) for (int i = 0; i < clothW; i++) {
            int k = j * clothW + i;
            cx[k] = px[k] = -1.6 + i * rest; cy[k] = py[k] = 3.2; cz[k] = pz[k] = -1.2 + j * rest;
            pinned[k] = j == 0 && (i == 0 || i == clothW - 1 || i == clothW / 2);
        }
    }

    private void initFluid() {
        for (int i = 0; i < 360; i++) {
            Particle p = new Particle();
            p.x = -1.4 + (i % 9) * 0.16; p.y = 1.5 + (i / 81) * 0.16; p.z = -0.7 + ((i / 9) % 9) * 0.16;
            p.kind = 3; p.size = 0.09;
            fluid.add(p);
        }
    }

    /** Advances the simulation to time t (seconds) in fixed steps. */
    void advanceTo(double t) {
        while (time + DT <= t) { step(); time += DT; }
    }

    private void step() {
        if (!bodies.isEmpty()) stepRigid();
        if (cx != null) stepCloth();
        if (!fluid.isEmpty()) stepFluid();
        emit();
        stepParticles();
    }

    private void stepRigid() {
        for (Body b : bodies) {
            b.vy += G * DT;
            b.vx *= 0.9995; b.vz *= 0.9995;
            b.x += b.vx * DT; b.y += b.vy * DT; b.z += b.vz * DT;
            b.spin += b.spinV * DT;
            if (b.y - b.r < 0) {                                  // ground: bounce with restitution, rolling friction
                b.y = b.r;
                if (b.vy < 0) b.vy = -b.vy * b.restitution;
                if (Math.abs(b.vy) < 0.15) b.vy = 0;
                b.vx *= 0.985; b.vz *= 0.985;
                b.spinV = Math.sqrt(b.vx * b.vx + b.vz * b.vz) / b.r;
            }
            for (int axis = 0; axis < 2; axis++) {                // invisible walls keep the shot framed
                double lim = 2.6;
                if (axis == 0 && Math.abs(b.x) + b.r > lim) { b.x = Math.signum(b.x) * (lim - b.r); b.vx = -b.vx * b.restitution; }
                if (axis == 1 && Math.abs(b.z) + b.r > lim) { b.z = Math.signum(b.z) * (lim - b.r); b.vz = -b.vz * b.restitution; }
            }
        }
        for (int i = 0; i < bodies.size(); i++) for (int j = i + 1; j < bodies.size(); j++) {
            Body a = bodies.get(i), b = bodies.get(j);
            double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
            double d2 = dx * dx + dy * dy + dz * dz, rr = a.r + b.r;
            if (d2 >= rr * rr || d2 < 1e-12) continue;
            double d = Math.sqrt(d2), nx = dx / d, ny = dy / d, nz = dz / d;
            double overlap = rr - d, im = 1 / a.mass + 1 / b.mass;
            a.x -= nx * overlap * (1 / a.mass) / im; a.y -= ny * overlap * (1 / a.mass) / im; a.z -= nz * overlap * (1 / a.mass) / im;
            b.x += nx * overlap * (1 / b.mass) / im; b.y += ny * overlap * (1 / b.mass) / im; b.z += nz * overlap * (1 / b.mass) / im;
            double rv = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny + (b.vz - a.vz) * nz;
            if (rv > 0) continue;
            double e = Math.min(a.restitution, b.restitution);
            double jimp = -(1 + e) * rv / im;                     // impulse along the contact normal
            a.vx -= jimp * nx / a.mass; a.vy -= jimp * ny / a.mass; a.vz -= jimp * nz / a.mass;
            b.vx += jimp * nx / b.mass; b.vy += jimp * ny / b.mass; b.vz += jimp * nz / b.mass;
            a.spinV += jimp * 0.5; b.spinV -= jimp * 0.5;
        }
    }

    private void stepCloth() {
        int n = clothW * clothH;
        double gust = wind * (0.6 + 0.4 * Math.sin(time * 1.7) * Math.sin(time * 0.6));
        for (int k = 0; k < n; k++) {
            if (pinned[k]) continue;
            double vx = (cx[k] - px[k]) * 0.995, vy = (cy[k] - py[k]) * 0.995, vz = (cz[k] - pz[k]) * 0.995;
            px[k] = cx[k]; py[k] = cy[k]; pz[k] = cz[k];
            cx[k] += vx; cy[k] += vy + G * DT * DT; cz[k] += vz + gust * DT * DT * (0.5 + 0.5 * Math.sin(k * 0.37 + time * 3));
        }
        for (int it = 0; it < 6; it++) {
            for (int j = 0; j < clothH; j++) for (int i = 0; i < clothW; i++) {
                int k = j * clothW + i;
                if (i + 1 < clothW) satisfy(k, k + 1, rest);
                if (j + 1 < clothH) satisfy(k, k + clothW, rest);
                if (i + 1 < clothW && j + 1 < clothH) satisfy(k, k + clothW + 1, rest * Math.sqrt(2));
            }
            for (int k = 0; k < n; k++) {                         // collide with the sphere and the floor
                double dx = cx[k] - sphereX, dy = cy[k] - sphereY, dz = cz[k] - sphereZ, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d < sphereR + 0.03 && d > 1e-9) { double s = (sphereR + 0.03) / d; cx[k] = sphereX + dx * s; cy[k] = sphereY + dy * s; cz[k] = sphereZ + dz * s; }
                if (cy[k] < 0.01) cy[k] = 0.01;
            }
        }
    }

    private void satisfy(int a, int b, double len) {
        double dx = cx[b] - cx[a], dy = cy[b] - cy[a], dz = cz[b] - cz[a];
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 1e-9) return;
        double diff = (d - len) / d;
        double wa = pinned[a] ? 0 : (pinned[b] ? 1 : 0.5), wb = pinned[b] ? 0 : (pinned[a] ? 1 : 0.5);
        cx[a] += dx * diff * wa; cy[a] += dy * diff * wa; cz[a] += dz * diff * wa;
        cx[b] -= dx * diff * wb; cy[b] -= dy * diff * wb; cz[b] -= dz * diff * wb;
    }

    private void stepFluid() {
        // Position-based fluid approximation: gravity, then pairwise density pressure in a spatial hash, then box walls.
        double h = 0.22, h2 = h * h;
        for (Particle p : fluid) { p.vy += G * DT; p.x += p.vx * DT; p.y += p.vy * DT; p.z += p.vz * DT; }
        java.util.HashMap<Long, List<Particle>> grid = new java.util.HashMap<>();
        for (Particle p : fluid) grid.computeIfAbsent(cell(p, h), k -> new ArrayList<>()).add(p);
        for (Particle p : fluid) {
            long gx = (long) Math.floor(p.x / h), gy = (long) Math.floor(p.y / h), gz = (long) Math.floor(p.z / h);
            for (long ox = -1; ox <= 1; ox++) for (long oy = -1; oy <= 1; oy++) for (long oz = -1; oz <= 1; oz++) {
                List<Particle> l = grid.get(key(gx + ox, gy + oy, gz + oz));
                if (l == null) continue;
                for (Particle q : l) {
                    if (q == p) continue;
                    double dx = q.x - p.x, dy = q.y - p.y, dz = q.z - p.z, d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 >= h2 || d2 < 1e-12) continue;
                    double d = Math.sqrt(d2), push = (h - d) / h;
                    double nx = dx / d, ny = dy / d, nz = dz / d;
                    p.x -= nx * push * 0.02; p.y -= ny * push * 0.02; p.z -= nz * push * 0.02;
                    p.vx -= nx * push * 0.35; p.vy -= ny * push * 0.35; p.vz -= nz * push * 0.35;
                }
            }
        }
        for (Particle p : fluid) {
            if (p.y < 0.05) { p.y = 0.05; p.vy = -p.vy * 0.2; p.vx *= 0.98; p.vz *= 0.98; }
            if (Math.abs(p.x) > 1.8) { p.x = Math.signum(p.x) * 1.8; p.vx = -p.vx * 0.3; }
            if (Math.abs(p.z) > 1.0) { p.z = Math.signum(p.z) * 1.0; p.vz = -p.vz * 0.3; }
            double dx = p.x - sphereX * 0, dy = p.y - 0.5, dz = p.z;  // a rock in the pool
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 0.45 && d > 1e-9) { double s = 0.45 / d; p.x = dx * s; p.y = 0.5 + dy * s; p.z = dz * s; }
            p.vx *= 0.998; p.vy *= 0.998; p.vz *= 0.998;
            double sp = Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz);
            if (sp > 6) { p.vx *= 6 / sp; p.vy *= 6 / sp; p.vz *= 6 / sp; }
        }
    }

    private static long cell(Particle p, double h) { return key((long) Math.floor(p.x / h), (long) Math.floor(p.y / h), (long) Math.floor(p.z / h)); }
    private static long key(long x, long y, long z) { return (x & 0x1FFFFF) | ((y & 0x1FFFFF) << 21) | ((z & 0x1FFFFF) << 42); }

    private double emitAcc;

    private void emit() {
        int kind;
        double rate;
        switch (scene) {
            case "fire": kind = 0; rate = 900; break;
            case "smoke": kind = 1; rate = 160; break;
            case "sparks": kind = 2; rate = 260; break;
            default: return;
        }
        emitAcc += rate * DT;
        while (emitAcc >= 1) {
            emitAcc -= 1;
            Particle p = new Particle();
            p.kind = kind;
            double a = rnd.nextDouble() * Math.PI * 2, r = rnd.nextDouble() * (kind == 1 ? 0.5 : 0.35);
            p.x = Math.cos(a) * r; p.z = Math.sin(a) * r; p.y = kind == 2 ? 0.8 : 0.05;
            if (kind == 0) { p.vy = 1.2 + rnd.nextDouble() * 1.5; p.life = 0.5 + rnd.nextDouble() * 0.6; p.size = 0.18; }
            else if (kind == 1) { p.vy = 0.6 + rnd.nextDouble() * 0.5; p.life = 3 + rnd.nextDouble() * 2; p.size = 0.25; }
            else { double sp = 3 + rnd.nextDouble() * 3; p.vx = Math.cos(a) * sp * 0.5; p.vz = Math.sin(a) * sp * 0.5; p.vy = 2 + rnd.nextDouble() * 3; p.life = 1.2 + rnd.nextDouble(); p.size = 0.03; }
            particles.add(p);
        }
    }

    private void stepParticles() {
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.age += DT;
            if (p.age > p.life) { particles.remove(i); continue; }
            double turb = Math.sin(p.y * 3.1 + time * 2.3) * Math.cos(p.x * 2.7 - time * 1.3);
            if (p.kind == 0) { p.vy += 2.0 * DT; p.vx += turb * 2.2 * DT; p.vz += Math.cos(p.z * 3 + time) * 1.5 * DT; }   // buoyancy + turbulence
            else if (p.kind == 1) { p.vy += 0.3 * DT; p.vx += (turb * 0.8 + wind * 0.25) * DT; p.size += 0.25 * DT; p.vx *= 0.995; p.vy *= 0.995; }
            else { p.vy += G * DT; if (p.y < 0) { p.y = 0; p.vy = -p.vy * 0.4; p.vx *= 0.7; p.vz *= 0.7; } }
            p.x += p.vx * DT; p.y += p.vy * DT; p.z += p.vz * DT;
        }
    }

    // ---------- Physical camera ----------

    /** A camera body pulled toward a target by a spring-damper (inertia, overshoot) plus handheld shake. */
    static final class Camera {
        double x, y, z, vx, vy, vz;
        double k = 6, damping = 4.5, shake = 0.02;

        void follow(double tx, double ty, double tz, double dt, double t) {
            double ax = k * (tx - x) - damping * vx, ay = k * (ty - y) - damping * vy, az = k * (tz - z) - damping * vz;
            vx += ax * dt; vy += ay * dt; vz += az * dt;
            x += vx * dt; y += vy * dt; z += vz * dt;
            x += shake * (Math.sin(t * 7.3) * 0.6 + Math.sin(t * 13.1) * 0.4) * dt * 10;
            y += shake * (Math.sin(t * 5.9 + 1) * 0.6 + Math.sin(t * 11.7) * 0.4) * dt * 10;
        }
    }
}
