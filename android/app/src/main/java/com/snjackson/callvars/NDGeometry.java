package com.snjackson.callvars;

import java.util.ArrayList;
import java.util.List;

/**
 * 4.0 Creative Studio: mathematically exact n-dimensional shapes (n = 3..7): the n-cube (hypercube), n-simplex and
 * n-orthoplex (cross-polytope). Vertices live in R^n, rotate in any coordinate plane (i, j) of R^n, and are projected
 * with perspective from n to n-1 dimensions repeatedly until 3D, then the 3D camera puts them on screen. These are
 * visualizations of extra spatial dimensions (projections), the way physics and geometry describe them, not a video format.
 */
final class NDGeometry {
    final int n;
    final double[][] verts;
    final int[][] edges;
    final String name;

    private NDGeometry(String name, int n, double[][] verts, int[][] edges) {
        this.name = name; this.n = n; this.verts = verts; this.edges = edges;
    }

    /** {-1,1}^n: 2^n vertices, n*2^(n-1) edges (vertices that differ in exactly one coordinate). */
    static NDGeometry cube(int n) {
        int count = 1 << n;
        double[][] v = new double[count][n];
        for (int i = 0; i < count; i++) for (int d = 0; d < n; d++) v[i][d] = ((i >> d) & 1) == 1 ? 1 : -1;
        List<int[]> e = new ArrayList<>();
        for (int i = 0; i < count; i++) for (int d = 0; d < n; d++) { int j = i ^ (1 << d); if (j > i) e.add(new int[]{i, j}); }
        return new NDGeometry(n + "-cube", n, v, e.toArray(new int[0][]));
    }

    /** n+1 equidistant vertices (standard simplex in R^(n+1), centered and rotated into R^n), every pair joined. */
    static NDGeometry simplex(int n) {
        // Start from e_0..e_n in R^(n+1), subtract the centroid, then express in an orthonormal basis of the hyperplane (Gram-Schmidt).
        int m = n + 1;
        double[][] p = new double[m][m];
        for (int i = 0; i < m; i++) for (int j = 0; j < m; j++) p[i][j] = (i == j ? 1 : 0) - 1.0 / m;
        double[][] basis = new double[n][];
        int b = 0;
        for (int i = 0; i < m && b < n; i++) {
            double[] u = p[i].clone();
            for (int k = 0; k < b; k++) { double dot = dot(u, basis[k]); for (int j = 0; j < m; j++) u[j] -= dot * basis[k][j]; }
            double len = Math.sqrt(dot(u, u));
            if (len < 1e-9) continue;
            for (int j = 0; j < m; j++) u[j] /= len;
            basis[b++] = u;
        }
        double[][] v = new double[m][n];
        for (int i = 0; i < m; i++) for (int k = 0; k < n; k++) v[i][k] = dot(p[i], basis[k]) * 1.6;
        List<int[]> e = new ArrayList<>();
        for (int i = 0; i < m; i++) for (int j = i + 1; j < m; j++) e.add(new int[]{i, j});
        return new NDGeometry(n + "-simplex", n, v, e.toArray(new int[0][]));
    }

    /** ±e_i: 2n vertices, every pair joined except opposite ones. */
    static NDGeometry orthoplex(int n) {
        double[][] v = new double[2 * n][n];
        for (int i = 0; i < n; i++) { v[2 * i][i] = 1.4; v[2 * i + 1][i] = -1.4; }
        List<int[]> e = new ArrayList<>();
        for (int i = 0; i < 2 * n; i++) for (int j = i + 1; j < 2 * n; j++) if (i / 2 != j / 2) e.add(new int[]{i, j});
        return new NDGeometry(n + "-orthoplex", n, v, e.toArray(new int[0][]));
    }

    static NDGeometry of(String shape, int n) {
        n = Math.max(3, Math.min(7, n));
        String s = shape == null ? "" : shape.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("simplex")) return simplex(n);
        if (s.contains("ortho") || s.contains("cross")) return orthoplex(n);
        return cube(n);
    }

    private static double dot(double[] a, double[] b) { double s = 0; for (int i = 0; i < a.length; i++) s += a[i] * b[i]; return s; }

    /**
     * Rotates every vertex at time t (seconds) in all planes (i, j) with i &lt; j, each at its own rate, then projects to 3D.
     * Returns xyz for each vertex plus, in [3], the normalized depth in the extra dimensions (0..1) for coloring.
     */
    double[][] project3(double t, double speed, double viewDistance) {
        double[][] out = new double[verts.length][4];
        for (int vi = 0; vi < verts.length; vi++) {
            double[] p = verts[vi].clone();
            int plane = 0;
            for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
                // Rotations that involve the extra axes (j >= 3) are the "higher-dimensional" motion; 3D planes turn slower.
                double rate = speed * (j >= 3 ? 0.55 + 0.17 * ((plane * 7) % 5) : 0.18 + 0.05 * plane);
                double ang = t * rate;
                double c = Math.cos(ang), s = Math.sin(ang);
                double a = p[i], b = p[j];
                p[i] = a * c - b * s;
                p[j] = a * s + b * c;
                plane++;
            }
            double extraDepth = 0;
            int dims = n;
            while (dims > 3) {
                double w = p[dims - 1];
                extraDepth += w;
                double k = viewDistance / (viewDistance - w);
                for (int d = 0; d < dims - 1; d++) p[d] *= k;
                dims--;
            }
            out[vi][0] = p[0]; out[vi][1] = p[1]; out[vi][2] = p[2];
            out[vi][3] = n > 3 ? Math.max(0, Math.min(1, 0.5 + extraDepth / (2.8 * (n - 3)))) : 0.5;
        }
        return out;
    }

    String describe() {
        return name + ": " + verts.length + " vertices and " + edges.length + " edges in " + n + " dimensions, rotating in " + (n * (n - 1) / 2)
                + " planes, projected " + (n == 3 ? "3D \u2192 screen" : n == 4 ? "4D \u2192 3D \u2192 screen" : n + "D \u2192 " + (n - 1) + "D \u2192 \u2026 \u2192 3D \u2192 screen");
    }
}
