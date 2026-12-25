package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * v4.9.33: EUV Lithography Hub physics engine. Pure Java (no Android APIs) so every formula is unit-tested.
 * Real EUV lithography physics, wafer/reticle planning and yield math. This is an engineering calculator and a
 * physics-based software digital model, NOT control of any physical laser or cleanroom hardware.
 */
final class EuvEngine {
    private EuvEngine() {}

    // CODATA 2018 exact constants
    static final double H_PLANCK = 6.62607015e-34;      // J s
    static final double C_LIGHT = 299792458.0;          // m/s
    static final double E_CHARGE = 1.602176634e-19;     // C (J per eV)
    static final double EUV_NM = 13.5;
    static final double K1_SINGLE_EXPOSURE_LIMIT = 0.25;

    static final class Preset {
        final String id, name; final double lambdaNm, na;
        Preset(String id, String name, double l, double na) { this.id = id; this.name = name; this.lambdaNm = l; this.na = na; }
    }
    static final Preset[] PRESETS = {
            new Preset("193i", "193i ArF Immersion (193 nm, NA 1.35)", 193.0, 1.35),
            new Preset("nxe", "EUV Low-NA NXE (13.5 nm, NA 0.33)", 13.5, 0.33),
            new Preset("exe", "EUV High-NA EXE (13.5 nm, NA 0.55)", 13.5, 0.55),
            new Preset("hyper", "Hyper-NA Target (13.5 nm, NA 0.75)", 13.5, 0.75),
    };

    // ------------------------------------------------------------ Rayleigh optics

    /** Critical dimension / half-pitch resolution CD = k1 * lambda / NA (nm). */
    static double cdNm(double k1, double lambdaNm, double na) { return k1 * lambdaNm / na; }
    /** Minimum pitch for dense lines/spaces P = 2 * CD (nm). */
    static double pitchNm(double cdNm) { return 2.0 * cdNm; }
    /** Depth of focus DOF = k2 * lambda / NA^2 (nm). */
    static double dofNm(double k2, double lambdaNm, double na) { return k2 * lambdaNm / (na * na); }

    static String opticsReport(String label, double lambdaNm, double na, double k1, double k2) {
        double cd = cdNm(k1, lambdaNm, na), dof = dofNm(k2, lambdaNm, na);
        StringBuilder s = new StringBuilder();
        s.append(label).append('\n');
        s.append(String.format(Locale.US, "lambda = %.3f nm, NA = %.3f, k1 = %.3f, k2 = %.3f\n", lambdaNm, na, k1, k2));
        s.append(String.format(Locale.US, "Resolution CD = k1*lambda/NA = %.3f nm\n", cd));
        s.append(String.format(Locale.US, "Minimum pitch P = 2*CD = %.3f nm\n", pitchNm(cd)));
        s.append(String.format(Locale.US, "Depth of focus DOF = k2*lambda/NA^2 = %.3f nm\n", dof));
        s.append(String.format(Locale.US, "Single-exposure physical limit (k1 = 0.25): CD = %.3f nm, pitch %.3f nm\n",
                cdNm(0.25, lambdaNm, na), pitchNm(cdNm(0.25, lambdaNm, na))));
        if (k1 < K1_SINGLE_EXPOSURE_LIMIT)
            s.append("NOTE: k1 below 0.25 is not printable with a single exposure (Rayleigh limit); multi-patterning would be required.\n");
        else s.append("k1 >= 0.25: within the single-exposure Rayleigh limit.\n");
        return s.toString();
    }

    // ------------------------------------------------------------ photons / stochastics

    /** Photon energy E = h*c/lambda in joules. */
    static double photonEnergyJ(double lambdaNm) { return H_PLANCK * C_LIGHT / (lambdaNm * 1e-9); }
    static double photonEnergyEv(double lambdaNm) { return photonEnergyJ(lambdaNm) / E_CHARGE; }

    static final class Photons {
        double energyJ, energyEv, photonsPerNm2, incident, absorbed, relShotNoise, threeSigmaPct;
    }

    /**
     * doseMjCm2: resist dose. areaNm2: feature area. absorption: fraction of incident photons absorbed (0..1).
     * 1 mJ/cm^2 = 1e-3 J / 1e14 nm^2 = 1e-17 J/nm^2, so photons/nm^2 = dose * 1e-17 / E.
     */
    static Photons photons(double lambdaNm, double doseMjCm2, double areaNm2, double absorption) {
        Photons p = new Photons();
        p.energyJ = photonEnergyJ(lambdaNm);
        p.energyEv = photonEnergyEv(lambdaNm);
        p.photonsPerNm2 = (doseMjCm2 * 1e-3 * 1e-14) / p.energyJ;
        p.incident = p.photonsPerNm2 * areaNm2;
        double a = Math.max(0, Math.min(1, absorption));
        p.absorbed = p.incident * a;
        p.relShotNoise = p.absorbed > 0 ? 1.0 / Math.sqrt(p.absorbed) : Double.POSITIVE_INFINITY;
        p.threeSigmaPct = p.relShotNoise * 3.0 * 100.0;
        return p;
    }

    static String photonReport(double lambdaNm, double dose, double areaNm2, double absorption) {
        Photons p = photons(lambdaNm, dose, areaNm2, absorption);
        return String.format(Locale.US,
                "Photon energy E = h*c/lambda at %.2f nm = %.3f eV = %.5e J\n"
                        + "Resist dose D = %.2f mJ/cm^2, feature area A = %.1f nm^2, resist absorption = %.1f%%\n"
                        + "Incident photons per nm^2 = (D*1e-3*1e-14)/E = %.3f\n"
                        + "Incident photons in feature N = %.2f\n"
                        + "Absorbed photons N_abs = %.2f\n"
                        + "Poisson shot noise 1/sqrt(N_abs) = %.3f%% (relative)\n"
                        + "3-sigma relative dose uncertainty = %.3f%%\n"
                        + "Rule of thumb: stochastic defectivity rises sharply when N_abs is small (dose or absorption too low).",
                lambdaNm, p.energyEv, p.energyJ, dose, areaNm2, absorption * 100, p.photonsPerNm2, p.incident, p.absorbed,
                p.relShotNoise * 100, p.threeSigmaPct);
    }

    // ------------------------------------------------------------ throughput

    static double waferAreaCm2(double diameterMm) { double r = diameterMm / 20.0; return Math.PI * r * r; }
    static double mirrorTransmission(double reflectivity, int mirrors) { return Math.pow(reflectivity, mirrors); }
    static double pellicleDoublePass(double singlePass) { return singlePass * singlePass; }

    static final class Throughput {
        double mirrorChain, pellicle2, transmission, powerAtWaferW, energyPerWaferJ, exposureS, totalS, wph, costPerWafer;
        double waferAreaCm2;
    }

    static Throughput throughput(double sourceIfW, double mirrorR, int mirrors, double pellicleT, double doseMjCm2,
                                 double waferDiameterMm, double overheadS, double costPerHour) {
        Throughput t = new Throughput();
        t.mirrorChain = mirrorTransmission(mirrorR, mirrors);
        t.pellicle2 = pellicleDoublePass(pellicleT);
        t.transmission = t.mirrorChain * t.pellicle2;
        t.powerAtWaferW = sourceIfW * t.transmission;
        t.waferAreaCm2 = waferAreaCm2(waferDiameterMm);
        t.energyPerWaferJ = doseMjCm2 * 1e-3 * t.waferAreaCm2;
        t.exposureS = t.powerAtWaferW > 0 ? t.energyPerWaferJ / t.powerAtWaferW : Double.POSITIVE_INFINITY;
        t.totalS = t.exposureS + Math.max(0, overheadS);
        t.wph = t.totalS > 0 ? 3600.0 / t.totalS : 0;
        t.costPerWafer = costPerHour > 0 && t.wph > 0 ? costPerHour / t.wph : 0;
        return t;
    }

    static String throughputReport(double sourceIfW, double mirrorR, int mirrors, double pellicleT, double dose,
                                   double dia, double overhead, double costPerHour) {
        Throughput t = throughput(sourceIfW, mirrorR, mirrors, pellicleT, dose, dia, overhead, costPerHour);
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.US, "Source power at intermediate focus: %.1f W\n", sourceIfW));
        s.append(String.format(Locale.US, "Mirror chain: %d mirrors x %.1f%% -> R^n = %.4f%%\n", mirrors, mirrorR * 100, t.mirrorChain * 100));
        s.append(String.format(Locale.US, "Pellicle: %.1f%% single pass -> %.2f%% double pass (T^2)\n", pellicleT * 100, t.pellicle2 * 100));
        s.append(String.format(Locale.US, "Total optical transmission source->wafer: %.5f%%\n", t.transmission * 100));
        s.append(String.format(Locale.US, "Power delivered at wafer: %.4f W\n", t.powerAtWaferW));
        s.append(String.format(Locale.US, "Wafer area (%.0f mm): %.3f cm^2; dose %.2f mJ/cm^2 -> energy per wafer %.4f J\n", dia, t.waferAreaCm2, dose, t.energyPerWaferJ));
        s.append(String.format(Locale.US, "Exposure time per wafer: %.3f s + overhead %.2f s = %.3f s\n", t.exposureS, overhead, t.totalS));
        s.append(String.format(Locale.US, "Throughput: %.2f wafers per hour (WPH)\n", t.wph));
        if (costPerHour > 0) s.append(String.format(Locale.US, "Cost of ownership: %.2f per hour / WPH = %.2f per wafer\n", costPerHour, t.costPerWafer));
        s.append("(Idealized energy-limited model: assumes the dose is delivered over the full wafer area and ignores slit/scan dynamics.)");
        return s.toString();
    }

    // ------------------------------------------------------------ wafer / reticle die map

    static final class ReticleMode {
        final String id, name; final double fieldW, fieldH; final String mag;
        ReticleMode(String id, String name, double w, double h, String mag) { this.id = id; this.name = name; this.fieldW = w; this.fieldH = h; this.mag = mag; }
    }
    static final ReticleMode LOW_NA_FIELD = new ReticleMode("lowna", "Low-NA Full-Field 26 x 33 mm (4x)", 26.0, 33.0, "4x");
    static final ReticleMode HIGH_NA_FIELD = new ReticleMode("highna", "High-NA Anamorphic Half-Field 26 x 16.5 mm (4x/8x)", 26.0, 16.5, "4x / 8x anamorphic");

    static final class Die { int col, row; double x, y; }   // x,y = lower-left corner in mm, wafer centre = origin

    static final class WaferPlan {
        double diameterMm, edgeMm, usableR, dieW, dieH, scribeX, scribeY, offsetX, offsetY;
        ReticleMode mode;
        List<Die> dies = new ArrayList<>();
        int grossDies, diesPerShotX, diesPerShotY, diesPerShot, reticleShots;
        int stitchX = 1, stitchY = 1;
        boolean stitchingNeeded;
        double utilizationPct, waferAreaMm2;
        List<double[]> shotRects = new ArrayList<>();  // x, y, w, h (lower-left)
    }

    static boolean inside(double x, double y, double r) { return x * x + y * y <= r * r + 1e-9; }

    static List<Die> diesForOffset(double R, double dw, double dh, double px, double py, double ox, double oy) {
        List<Die> out = new ArrayList<>();
        int c0 = (int) Math.floor((-R - dw - ox) / px) - 1, c1 = (int) Math.ceil((R - ox) / px) + 1;
        int r0 = (int) Math.floor((-R - dh - oy) / py) - 1, r1 = (int) Math.ceil((R - oy) / py) + 1;
        for (int c = c0; c <= c1; c++) {
            double x = ox + c * px;
            if (x > R || x + dw < -R) continue;
            for (int r = r0; r <= r1; r++) {
                double y = oy + r * py;
                if (y > R || y + dh < -R) continue;
                if (inside(x, y, R) && inside(x + dw, y, R) && inside(x, y + dh, R) && inside(x + dw, y + dh, R)) {
                    Die d = new Die(); d.col = c; d.row = r; d.x = x; d.y = y; out.add(d);
                }
            }
        }
        return out;
    }

    /** How many dies of size d (pitch p) fit in a field of length f: n*d + (n-1)*scribe <= f. */
    static int fitCount(double field, double d, double scribe) {
        if (d <= 0 || d > field + 1e-9) return 0;
        return (int) Math.floor((field + scribe + 1e-9) / (d + scribe));
    }

    /**
     * Exact gross dies per wafer: every corner of each die (dieW x dieH, separated by scribe lanes) must lie inside the
     * usable radius R = D/2 - edge exclusion. The grid offset is searched over one pitch in each axis for the maximum count.
     */
    static WaferPlan planWafer(double diameterMm, double edgeMm, double dieW, double dieH, double scribeX, double scribeY, ReticleMode mode) {
        WaferPlan w = new WaferPlan();
        w.diameterMm = diameterMm; w.edgeMm = edgeMm; w.dieW = dieW; w.dieH = dieH; w.scribeX = scribeX; w.scribeY = scribeY; w.mode = mode;
        w.usableR = diameterMm / 2.0 - edgeMm;
        w.waferAreaMm2 = Math.PI * diameterMm * diameterMm / 4.0;
        if (dieW <= 0 || dieH <= 0 || w.usableR <= 0) return w;
        double px = dieW + Math.max(0, scribeX), py = dieH + Math.max(0, scribeY);
        // Offset search resolution: 0.025 mm (at most 400 steps per pitch for very large dies).
        int stepsX = (int) Math.min(400, Math.max(40, Math.ceil(px / 0.025)));
        int stepsY = (int) Math.min(400, Math.max(40, Math.ceil(py / 0.025)));
        double sx = px / stepsX, sy = py / stepsY;
        List<Die> best = null; double bx = 0, by = 0;
        for (int i = 0; i < stepsX; i++) {
            double ox = -px / 2 + i * sx;
            for (int j = 0; j < stepsY; j++) {
                double oy = -py / 2 + j * sy;
                List<Die> ds = diesForOffset(w.usableR, dieW, dieH, px, py, ox, oy);
                if (best == null || ds.size() > best.size()) { best = ds; bx = ox; by = oy; }
            }
        }
        // refine around the best offset
        double rx = bx, ry = by;
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) {
            double ox = rx + i * sx / 4, oy = ry + j * sy / 4;
            List<Die> ds = diesForOffset(w.usableR, dieW, dieH, px, py, ox, oy);
            if (ds.size() > best.size()) { best = ds; bx = ox; by = oy; }
        }
        w.dies = best; w.offsetX = bx; w.offsetY = by;
        w.grossDies = best.size();
        w.utilizationPct = w.waferAreaMm2 > 0 ? 100.0 * w.grossDies * dieW * dieH / w.waferAreaMm2 : 0;

        double fw = mode.fieldW, fh = mode.fieldH;
        w.diesPerShotX = fitCount(fw, dieW, scribeX);
        w.diesPerShotY = fitCount(fh, dieH, scribeY);
        w.stitchX = dieW > fw + 1e-9 ? (int) Math.ceil(dieW / fw - 1e-9) : 1;
        w.stitchY = dieH > fh + 1e-9 ? (int) Math.ceil(dieH / fh - 1e-9) : 1;
        w.stitchingNeeded = w.stitchX > 1 || w.stitchY > 1;
        w.diesPerShot = w.diesPerShotX * w.diesPerShotY;
        computeShots(w, px, py);
        return w;
    }

    /** Groups the placed dies into reticle exposure fields; oversized dies need stitchX*stitchY exposures each. */
    static void computeShots(WaferPlan w, double px, double py) {
        if (w.dies.isEmpty()) { w.reticleShots = 0; return; }
        int minC = Integer.MAX_VALUE, minR = Integer.MAX_VALUE;
        for (Die d : w.dies) { minC = Math.min(minC, d.col); minR = Math.min(minR, d.row); }
        int gx = Math.max(1, w.diesPerShotX), gy = Math.max(1, w.diesPerShotY);
        Set<Long> groups = new HashSet<>();
        java.util.Map<Long, double[]> boxes = new java.util.LinkedHashMap<>();
        for (Die d : w.dies) {
            int gcol = (d.col - minC) / gx, grow = (d.row - minR) / gy;
            long key = ((long) gcol << 32) ^ (grow & 0xffffffffL);
            groups.add(key);
            double[] b = boxes.get(key);
            if (b == null) { b = new double[]{d.x, d.y, d.x + w.dieW, d.y + w.dieH}; boxes.put(key, b); }
            else { b[0] = Math.min(b[0], d.x); b[1] = Math.min(b[1], d.y); b[2] = Math.max(b[2], d.x + w.dieW); b[3] = Math.max(b[3], d.y + w.dieH); }
        }
        w.reticleShots = groups.size() * w.stitchX * w.stitchY;
        for (double[] b : boxes.values()) w.shotRects.add(new double[]{b[0], b[1], b[2] - b[0], b[3] - b[1]});
    }

    static String waferReport(WaferPlan w) {
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.US, "Wafer %.0f mm, edge exclusion %.2f mm -> usable radius %.3f mm (usable area %.2f cm^2)\n",
                w.diameterMm, w.edgeMm, w.usableR, Math.PI * w.usableR * w.usableR / 100.0));
        s.append(String.format(Locale.US, "Die %.3f x %.3f mm, scribe %.3f / %.3f mm, pitch %.3f x %.3f mm\n",
                w.dieW, w.dieH, w.scribeX, w.scribeY, w.dieW + w.scribeX, w.dieH + w.scribeY));
        s.append("Reticle: ").append(w.mode.name).append(", reduction ").append(w.mode.mag).append('\n');
        s.append("Gross dies per wafer (all 4 corners inside usable circle): ").append(w.grossDies).append('\n');
        s.append(String.format(Locale.US, "Best grid offset: x %.3f mm, y %.3f mm\n", w.offsetX, w.offsetY));
        s.append(String.format(Locale.US, "Dies per reticle shot: %d (%d across x %d down)\n", w.diesPerShot, w.diesPerShotX, w.diesPerShotY));
        s.append("Reticle shots (exposure fields) per wafer: ").append(w.reticleShots).append('\n');
        if (w.stitchingNeeded)
            s.append(String.format(Locale.US, "STITCHING NEEDED: die is larger than the %s field (%d x %d exposures per die).\n", w.mode.name, w.stitchX, w.stitchY));
        else s.append("No stitching needed: each die fits inside one reticle field.\n");
        if (w.mode == HIGH_NA_FIELD && w.dieH > 16.5 + 1e-9)
            s.append("High-NA note: dies taller than 16.5 mm must be stitched from two or more half-field exposures.\n");
        s.append(String.format(Locale.US, "Silicon utilization (die area x gross dies / full wafer area): %.2f%%\n", w.utilizationPct));
        return s.toString();
    }

    // ------------------------------------------------------------ yield

    static double dieAreaCm2(double dieWmm, double dieHmm) { return dieWmm * dieHmm / 100.0; }
    static double poissonYield(double d0, double aCm2) { return Math.exp(-d0 * aCm2); }
    static double murphyYield(double d0, double aCm2) {
        double x = d0 * aCm2;
        if (x <= 0) return 1.0;
        return Math.pow((1 - Math.exp(-x)) / x, 2);
    }
    static double negBinomialYield(double d0, double aCm2, double alpha) {
        if (alpha <= 0) return poissonYield(d0, aCm2);
        return Math.pow(1 + d0 * aCm2 / alpha, -alpha);
    }

    static String yieldReport(int gross, double dieW, double dieH, double d0, double alpha) {
        double a = dieAreaCm2(dieW, dieH);
        double yp = poissonYield(d0, a), ym = murphyYield(d0, a), yn = negBinomialYield(d0, a, alpha);
        return String.format(Locale.US,
                "Die area A = %.4f cm^2, defect density D0 = %.4f /cm^2, cluster parameter alpha = %.3f\n"
                        + "Poisson yield  exp(-D0*A) = %.4f%%  -> GDPW %.1f\n"
                        + "Murphy yield   ((1-exp(-D0*A))/(D0*A))^2 = %.4f%%  -> GDPW %.1f\n"
                        + "Negative binomial (1 + D0*A/alpha)^(-alpha) = %.4f%%  -> GDPW %.1f\n"
                        + "Gross dies per wafer: %d",
                a, d0, alpha, yp * 100, gross * yp, ym * 100, gross * ym, yn * 100, gross * yn, gross);
    }

    // ------------------------------------------------------------ machine digital model

    /** LPP intermediate-focus power (W) = CO2 drive laser power (kW) * 1000 * conversion efficiency (fraction). */
    static double lppIfPowerW(double laserKw, double cePct) { return laserKw * 1000.0 * cePct / 100.0; }

    static final class Machine {
        String model = "NXE:3800E";
        double na = 0.33;
        double laserKw = 30, dropletKhz = 50, cePct = 5.5;
        double h2Pa = 5.0, mirrorReflPct = 69.0; int mirrors = 11;
        double scanSpeedMmS = 700; boolean anamorphic = false; double pelliclePct = 88.0;
        double doseMjCm2 = 30;
        double overheadS = 8;
    }

    static String machineOpticsLabel(Machine m) {
        return m.anamorphic ? "EXE High-NA 0.55, 4x/8x anamorphic" : "NXE Low-NA 0.33, 4x";
    }

    static String sourceReport(Machine m) {
        double ifW = lppIfPowerW(m.laserKw, m.cePct);
        double dropletsPerS = m.dropletKhz * 1000;
        return String.format(Locale.US,
                "LPP 13.5 nm SOURCE (digital model)\nCO2 drive laser: %.2f kW\nTin droplet rate: %.1f kHz (%.0f droplets/s)\n"
                        + "Conversion efficiency: %.2f%%\nIntermediate focus (IF) power = laser_kW x 1000 x CE = %.2f W\nIF energy per droplet: %.4f mJ",
                m.laserKw, m.dropletKhz, dropletsPerS, m.cePct, ifW, dropletsPerS > 0 ? ifW / dropletsPerS * 1000 : 0);
    }

    static String mirrorReport(Machine m) {
        double t = mirrorTransmission(m.mirrorReflPct / 100.0, m.mirrors);
        return String.format(Locale.US,
                "VACUUM & MIRROR TRAIN (digital model)\nH2 buffer gas pressure: %.2f Pa (debris mitigation, real scanners run low-pressure H2)\n"
                        + "Mo/Si multilayer Bragg mirrors: %d x %.2f%% reflectivity\nCumulative mirror transmission R^n = %.5f%%",
                m.h2Pa, m.mirrors, m.mirrorReflPct, t * 100);
    }

    static String reticleReport(Machine m) {
        double t2 = pellicleDoublePass(m.pelliclePct / 100.0);
        double maskSpeed = m.scanSpeedMmS * (m.anamorphic ? 4 : 4);
        return String.format(Locale.US,
                "RETICLE / MASK & PELLICLE STAGE (digital model)\n6-inch reflective mask: Mo/Si multilayer with TaBN absorber\n"
                        + "Projection: %s\nWafer scan speed: %.1f mm/s; reticle scan speed = 4 x wafer = %.1f mm/s%s\n"
                        + "Pellicle transmission: %.2f%% single pass -> %.3f%% double pass",
                machineOpticsLabel(m), m.scanSpeedMmS, maskSpeed, m.anamorphic ? " (cross-scan 8x on High-NA anamorphic optics)" : "",
                m.pelliclePct, t2 * 100);
    }

    static final String[] STAGES = {"Load", "Vacuum Pumpdown", "Alignment", "Step-and-Scan Exposure", "Unload"};

    /** Thermal budget: EUV energy incident on the wafer during exposure (J) and average power (W). */
    static double[] thermalBudget(double doseMjCm2, double diaMm, double exposureS) {
        double eJ = doseMjCm2 * 1e-3 * waferAreaCm2(diaMm);
        return new double[]{eJ, exposureS > 0 ? eJ / exposureS : 0};
    }

    static String exposureReport(Machine m, WaferPlan plan) {
        double ifW = lppIfPowerW(m.laserKw, m.cePct);
        Throughput t = throughput(ifW, m.mirrorReflPct / 100.0, m.mirrors, m.pelliclePct / 100.0, m.doseMjCm2, plan.diameterMm, m.overheadS, 0);
        double[] th = thermalBudget(m.doseMjCm2, plan.diameterMm, t.exposureS);
        double perShot = plan.reticleShots > 0 ? t.exposureS / plan.reticleShots : 0;
        return String.format(Locale.US,
                "WAFER STAGE & EXPOSURE (digital model, %s)\nIF power %.2f W x optics %.5f%% = %.4f W at wafer\nDose %.2f mJ/cm^2 over %.2f cm^2\n"
                        + "Exposure time per wafer: %.3f s\nReticle shots on this wafer map: %d (%.4f s exposure per shot)\n"
                        + "Overhead (load, pumpdown, alignment, unload): %.2f s\nThroughput: %.2f WPH\n"
                        + "Thermal budget: %.4f J incident EUV per wafer, average %.4f W during exposure",
                m.model, ifW, t.transmission * 100, t.powerAtWaferW, m.doseMjCm2, t.waferAreaCm2, t.exposureS, plan.reticleShots, perShot,
                m.overheadS, t.wph, th[0], th[1]);
    }

    // ------------------------------------------------------------ export

    static String csvEscape(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    static String processSheetCsv(String stamp, double lambdaNm, double na, double k1, double k2, double dose, double areaNm2, double absorption,
                                  WaferPlan w, double d0, double alpha) {
        StringBuilder s = new StringBuilder("section,parameter,value,unit\n");
        List<String[]> rows = sheetRows(lambdaNm, na, k1, k2, dose, areaNm2, absorption, w, d0, alpha);
        s.append("meta,timestamp,").append(csvEscape(stamp)).append(",\n");
        for (String[] r : rows) s.append(csvEscape(r[0])).append(',').append(csvEscape(r[1])).append(',').append(csvEscape(r[2])).append(',').append(csvEscape(r[3])).append('\n');
        return s.toString();
    }

    static List<String[]> sheetRows(double lambdaNm, double na, double k1, double k2, double dose, double areaNm2, double absorption,
                                    WaferPlan w, double d0, double alpha) {
        List<String[]> r = new ArrayList<>();
        double cd = cdNm(k1, lambdaNm, na);
        r.add(new String[]{"optics", "wavelength", f(lambdaNm), "nm"});
        r.add(new String[]{"optics", "NA", f(na), ""});
        r.add(new String[]{"optics", "k1", f(k1), ""});
        r.add(new String[]{"optics", "k2", f(k2), ""});
        r.add(new String[]{"optics", "CD_k1_lambda_over_NA", f(cd), "nm"});
        r.add(new String[]{"optics", "pitch_2CD", f(pitchNm(cd)), "nm"});
        r.add(new String[]{"optics", "DOF_k2_lambda_over_NA2", f(dofNm(k2, lambdaNm, na)), "nm"});
        Photons p = photons(lambdaNm, dose, areaNm2, absorption);
        r.add(new String[]{"stochastics", "photon_energy", f(p.energyEv), "eV"});
        r.add(new String[]{"stochastics", "dose", f(dose), "mJ/cm^2"});
        r.add(new String[]{"stochastics", "feature_area", f(areaNm2), "nm^2"});
        r.add(new String[]{"stochastics", "absorbed_photons", f(p.absorbed), "photons"});
        r.add(new String[]{"stochastics", "shot_noise_rel", f(p.relShotNoise * 100), "%"});
        r.add(new String[]{"stochastics", "three_sigma_rel", f(p.threeSigmaPct), "%"});
        r.add(new String[]{"wafer", "diameter", f(w.diameterMm), "mm"});
        r.add(new String[]{"wafer", "edge_exclusion", f(w.edgeMm), "mm"});
        r.add(new String[]{"wafer", "die_width", f(w.dieW), "mm"});
        r.add(new String[]{"wafer", "die_height", f(w.dieH), "mm"});
        r.add(new String[]{"wafer", "scribe_x", f(w.scribeX), "mm"});
        r.add(new String[]{"wafer", "scribe_y", f(w.scribeY), "mm"});
        r.add(new String[]{"wafer", "reticle_mode", w.mode.name, ""});
        r.add(new String[]{"wafer", "gross_dies_per_wafer", String.valueOf(w.grossDies), "dies"});
        r.add(new String[]{"wafer", "dies_per_reticle_shot", String.valueOf(w.diesPerShot), "dies"});
        r.add(new String[]{"wafer", "reticle_shots_per_wafer", String.valueOf(w.reticleShots), "shots"});
        r.add(new String[]{"wafer", "stitching_needed", String.valueOf(w.stitchingNeeded), ""});
        r.add(new String[]{"wafer", "silicon_utilization", f(w.utilizationPct), "%"});
        double a = dieAreaCm2(w.dieW, w.dieH);
        r.add(new String[]{"yield", "defect_density_D0", f(d0), "1/cm^2"});
        r.add(new String[]{"yield", "cluster_alpha", f(alpha), ""});
        r.add(new String[]{"yield", "poisson_yield", f(poissonYield(d0, a) * 100), "%"});
        r.add(new String[]{"yield", "poisson_GDPW", f(w.grossDies * poissonYield(d0, a)), "dies"});
        r.add(new String[]{"yield", "murphy_yield", f(murphyYield(d0, a) * 100), "%"});
        r.add(new String[]{"yield", "murphy_GDPW", f(w.grossDies * murphyYield(d0, a)), "dies"});
        r.add(new String[]{"yield", "neg_binomial_yield", f(negBinomialYield(d0, a, alpha) * 100), "%"});
        r.add(new String[]{"yield", "neg_binomial_GDPW", f(w.grossDies * negBinomialYield(d0, a, alpha)), "dies"});
        return r;
    }

    static String f(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return String.valueOf(v);
        return String.format(Locale.US, "%.6g", v).replaceAll("(\\.\\d*?)0+$", "$1").replaceAll("\\.$", "");
    }

    static String processSheetJson(String stamp, double lambdaNm, double na, double k1, double k2, double dose, double areaNm2, double absorption,
                                   WaferPlan w, double d0, double alpha) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "CallVarsAI214 EUV Lithography Hub");
        root.put("note", "Physics/planning calculation. Not control of physical lithography hardware.");
        root.put("timestamp", stamp);
        JSONObject sections = new JSONObject();
        for (String[] r : sheetRows(lambdaNm, na, k1, k2, dose, areaNm2, absorption, w, d0, alpha)) {
            JSONObject sec = sections.optJSONObject(r[0]);
            if (sec == null) { sec = new JSONObject(); sections.put(r[0], sec); }
            JSONObject v = new JSONObject();
            double d;
            try { d = Double.parseDouble(r[2]); v.put("value", d); } catch (Exception e) {
                if ("true".equals(r[2]) || "false".equals(r[2])) v.put("value", Boolean.parseBoolean(r[2])); else v.put("value", r[2]);
            }
            if (!r[3].isEmpty()) v.put("unit", r[3]);
            sec.put(r[1], v);
        }
        root.put("sections", sections);
        JSONArray dies = new JSONArray();
        for (Die d : w.dies) dies.put(new JSONArray().put(round3(d.x)).put(round3(d.y)));
        root.put("die_lower_left_mm", dies);
        return root.toString(2);
    }

    static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }

    // ------------------------------------------------------------ arXiv

    static final class Paper { String title, authors, date, summary, absUrl, pdfUrl; }

    static String arxivUrl(String keywords) {
        String k = keywords == null ? "" : keywords.trim();
        String q = "all:%22EUV%20lithography%22";
        if (!k.isEmpty() && !k.equalsIgnoreCase("EUV lithography")) {
            StringBuilder enc = new StringBuilder();
            for (String word : k.split("\\s+")) {
                if (enc.length() > 0) enc.append("%20");
                enc.append(urlEnc(word));
            }
            q = q + "%20AND%20all:%22" + enc + "%22";
            if (k.toLowerCase(Locale.ROOT).contains("euv lithography")) q = "all:%22" + enc + "%22";
        }
        return "https://export.arxiv.org/api/query?search_query=" + q + "&sortBy=submittedDate&sortOrder=descending&max_results=10";
    }

    static String urlEnc(String s) {
        try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    static String xmlText(String s) {
        return s.replaceAll("\\s+", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&").trim();
    }

    static List<Paper> parseArxiv(String xml) {
        List<Paper> out = new ArrayList<>();
        if (xml == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<entry>(.*?)</entry>", java.util.regex.Pattern.DOTALL).matcher(xml);
        while (m.find()) {
            String e = m.group(1);
            Paper p = new Paper();
            p.title = tag(e, "title");
            p.summary = tag(e, "summary");
            p.date = tag(e, "published");
            if (p.date.length() >= 10) p.date = p.date.substring(0, 10);
            StringBuilder au = new StringBuilder();
            java.util.regex.Matcher am = java.util.regex.Pattern.compile("<author>\\s*<name>(.*?)</name>", java.util.regex.Pattern.DOTALL).matcher(e);
            while (am.find()) { if (au.length() > 0) au.append(", "); au.append(xmlText(am.group(1))); }
            p.authors = au.toString();
            p.absUrl = tag(e, "id");
            java.util.regex.Matcher pm = java.util.regex.Pattern.compile("<link[^>]*title=\"pdf\"[^>]*href=\"([^\"]+)\"").matcher(e);
            if (!pm.find()) { pm = java.util.regex.Pattern.compile("<link[^>]*href=\"([^\"]+)\"[^>]*title=\"pdf\"").matcher(e); pm.find(); }
            try { p.pdfUrl = pm.group(1); } catch (Exception ex) { p.pdfUrl = p.absUrl.replace("/abs/", "/pdf/"); }
            out.add(p);
        }
        return out;
    }

    static String tag(String e, String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<" + t + "[^>]*>(.*?)</" + t + ">", java.util.regex.Pattern.DOTALL).matcher(e);
        return m.find() ? xmlText(m.group(1)) : "";
    }

    /** Chat/voice phrases that open the EUV hub. Returns tab id or null. */
    static String hubTabForPhrase(String heard) {
        String h = heard == null ? "" : heard.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (h.isEmpty()) return null;
        boolean euv = h.matches(".*\\b(euv|extreme ultraviolet|lithography hub|lithograph hub|euv lithograph|euv lithography)\\b.*");
        boolean wafer = h.matches(".*\\bwafer (die )?map\\b.*");
        boolean hna = h.matches(".*\\bhigh na\\b.*");
        boolean machine = h.matches(".*\\beuv (machine|scanner|console)\\b.*");
        if (!(euv || wafer || hna || machine)) return null;
        boolean openish = h.matches(".*\\b(open|show|show me|go to|launch|start|bring up|pull up|give me|load|display|i need|i want|where is)\\b.*");
        if (!openish && h.split(" ").length > 5) return null;
        if (machine) return "machine";
        if (wafer) return "wafer";
        if (h.matches(".*\\b(research|papers?|arxiv|patents?)\\b.*")) return "research";
        if (h.matches(".*\\b(export|process sheet)\\b.*")) return "export";
        return "optics";
    }
}
