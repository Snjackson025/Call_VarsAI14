package com.snjackson.callvars;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * v4.9.29 Pack 3: Full Astrology Reader. Real astronomical calculation: Julian Day, geocentric ecliptic longitudes of
 * Sun, Moon, Mercury, Venus, Mars, Jupiter and Saturn (JPL approximate Keplerian elements for the planets, a truncated
 * lunar theory for the Moon), Ascendant, whole-sign and equal houses, major aspects, and current-day transits.
 */
final class AstrologyEngine {
    private AstrologyEngine() {}

    static final String[] SIGNS = {"Aries", "Taurus", "Gemini", "Cancer", "Leo", "Virgo", "Libra", "Scorpio", "Sagittarius", "Capricorn", "Aquarius", "Pisces"};
    static final String[] PLANETS = {"Sun", "Moon", "Mercury", "Venus", "Mars", "Jupiter", "Saturn"};

    /** City presets: name, latitude, longitude (east positive), standard UTC offset. */
    static final Object[][] CITIES = {
            {"New York, USA", 40.7128, -74.0060, -5.0}, {"Atlanta, USA", 33.7490, -84.3880, -5.0}, {"Miami, USA", 25.7617, -80.1918, -5.0},
            {"Chicago, USA", 41.8781, -87.6298, -6.0}, {"Houston, USA", 29.7604, -95.3698, -6.0}, {"Denver, USA", 39.7392, -104.9903, -7.0},
            {"Los Angeles, USA", 34.0522, -118.2437, -8.0}, {"London, UK", 51.5074, -0.1278, 0.0}, {"Paris, France", 48.8566, 2.3522, 1.0},
            {"Lagos, Nigeria", 6.5244, 3.3792, 1.0}, {"Johannesburg, South Africa", -26.2041, 28.0473, 2.0}, {"Dubai, UAE", 25.2048, 55.2708, 4.0},
            {"Mumbai, India", 19.0760, 72.8777, 5.5}, {"Tokyo, Japan", 35.6762, 139.6503, 9.0}, {"Sydney, Australia", -33.8688, 151.2093, 10.0},
            {"Kingston, Jamaica", 17.9712, -76.7936, -5.0}, {"Port of Spain, Trinidad", 10.6549, -61.5019, -4.0},
    };

    static double norm360(double d) { d %= 360.0; if (d < 0) d += 360.0; return d; }
    static double rad(double d) { return Math.toRadians(d); }
    static double deg(double r) { return Math.toDegrees(r); }

    /** Julian Day for a Gregorian (or Julian, before 1582-10-15) calendar date; hourUt may be fractional. */
    static double julianDay(int y, int m, int d, double hourUt) {
        int Y = y, M = m;
        if (M <= 2) { Y -= 1; M += 12; }
        double B;
        boolean gregorian = y > 1582 || (y == 1582 && (m > 10 || (m == 10 && d >= 15)));
        if (gregorian) { int A = Math.floorDiv(Y, 100); B = 2 - A + Math.floorDiv(A, 4); } else B = 0;
        return Math.floor(365.25 * (Y + 4716)) + Math.floor(30.6001 * (M + 1)) + d + B - 1524.5 + hourUt / 24.0;
    }

    // JPL Table 1 (1800-2050): a, e, I, L, long.peri, long.node and rates per century.
    static final double[][] EL = {
            {0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593, 0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081},
            {0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255, 0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418},
            {1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0, 0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0},
            {1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891, 0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343},
            {5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909, -0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106},
            {9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448, -0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794},
    };

    /** Heliocentric ecliptic rectangular coordinates (J2000) of planet index in EL. */
    static double[] heliocentric(int idx, double jd) {
        double T = (jd - 2451545.0) / 36525.0;
        double[] e0 = EL[idx];
        double a = e0[0] + e0[6] * T, e = e0[1] + e0[7] * T, I = e0[2] + e0[8] * T;
        double L = e0[3] + e0[9] * T, peri = e0[4] + e0[10] * T, node = e0[5] + e0[11] * T;
        double w = peri - node;
        double M = (L - peri) % 360.0;
        if (M > 180) M -= 360; if (M < -180) M += 360;
        double Mr = rad(M), E = Mr + e * Math.sin(Mr);
        for (int i = 0; i < 30; i++) {
            double dM = Mr - (E - e * Math.sin(E));
            double dE = dM / (1 - e * Math.cos(E));
            E += dE;
            if (Math.abs(dE) < 1e-12) break;
        }
        double xp = a * (Math.cos(E) - e);
        double yp = a * Math.sqrt(1 - e * e) * Math.sin(E);
        double cw = Math.cos(rad(w)), sw = Math.sin(rad(w)), cn = Math.cos(rad(node)), sn = Math.sin(rad(node)), ci = Math.cos(rad(I)), si = Math.sin(rad(I));
        double x = (cw * cn - sw * sn * ci) * xp + (-sw * cn - cw * sn * ci) * yp;
        double y = (cw * sn + sw * cn * ci) * xp + (-sw * sn + cw * cn * ci) * yp;
        double z = (sw * si) * xp + (cw * si) * yp;
        return new double[]{x, y, z};
    }

    /** Apparent geocentric ecliptic longitude of the Sun (degrees), low precision with aberration/nutation correction. */
    static double sunLongitude(double jd) {
        double T = (jd - 2451545.0) / 36525.0;
        double L0 = 280.46646 + 36000.76983 * T + 0.0003032 * T * T;
        double M = 357.52911 + 35999.05029 * T - 0.0001537 * T * T;
        double C = (1.914602 - 0.004817 * T - 0.000014 * T * T) * Math.sin(rad(M)) + (0.019993 - 0.000101 * T) * Math.sin(rad(2 * M)) + 0.000289 * Math.sin(rad(3 * M));
        double omega = 125.04 - 1934.136 * T;
        return norm360(L0 + C - 0.00569 - 0.00478 * Math.sin(rad(omega)));
    }

    /** Geocentric ecliptic longitude of the Moon (degrees), truncated ELP series (about 0.05 degree). */
    static double moonLongitude(double jd) {
        double T = (jd - 2451545.0) / 36525.0;
        double Lp = 218.3164477 + 481267.88123421 * T - 0.0015786 * T * T;
        double D = 297.8501921 + 445267.1114034 * T - 0.0018819 * T * T;
        double M = 357.5291092 + 35999.0502909 * T - 0.0001536 * T * T;
        double Mp = 134.9633964 + 477198.8675055 * T + 0.0087414 * T * T;
        double F = 93.2720950 + 483202.0175233 * T - 0.0036539 * T * T;
        double l = 6.288774 * Math.sin(rad(Mp)) + 1.274027 * Math.sin(rad(2 * D - Mp)) + 0.658314 * Math.sin(rad(2 * D))
                + 0.213618 * Math.sin(rad(2 * Mp)) - 0.185116 * Math.sin(rad(M)) - 0.114332 * Math.sin(rad(2 * F))
                + 0.058793 * Math.sin(rad(2 * D - 2 * Mp)) + 0.057066 * Math.sin(rad(2 * D - M - Mp)) + 0.053322 * Math.sin(rad(2 * D + Mp))
                + 0.045758 * Math.sin(rad(2 * D - M)) - 0.040923 * Math.sin(rad(M - Mp)) - 0.034720 * Math.sin(rad(D))
                - 0.030383 * Math.sin(rad(M + Mp)) + 0.015327 * Math.sin(rad(2 * D - 2 * F)) - 0.012528 * Math.sin(rad(Mp + 2 * F))
                + 0.010980 * Math.sin(rad(Mp - 2 * F)) + 0.010675 * Math.sin(rad(4 * D - Mp)) + 0.010034 * Math.sin(rad(3 * Mp))
                + 0.008548 * Math.sin(rad(4 * D - 2 * Mp)) - 0.007888 * Math.sin(rad(2 * D + M - Mp)) - 0.006766 * Math.sin(rad(2 * D + M))
                - 0.005163 * Math.sin(rad(D - Mp)) + 0.004987 * Math.sin(rad(D + M)) + 0.004036 * Math.sin(rad(2 * D - M + Mp))
                + 0.003994 * Math.sin(rad(2 * D + 2 * Mp)) + 0.003861 * Math.sin(rad(4 * D)) + 0.003665 * Math.sin(rad(2 * D - 3 * Mp));
        return norm360(Lp + l);
    }

    /** Geocentric ecliptic longitude of a planet (Mercury..Saturn) from JPL elements. idx: 0 Mercury,1 Venus,3 Mars,4 Jupiter,5 Saturn. */
    static double planetLongitude(int idx, double jd) {
        double[] p = heliocentric(idx, jd);
        double[] e = heliocentric(2, jd);
        return norm360(deg(Math.atan2(p[1] - e[1], p[0] - e[0])));
    }

    static double[] longitudes(double jd) {
        return new double[]{sunLongitude(jd), moonLongitude(jd), planetLongitude(0, jd), planetLongitude(1, jd), planetLongitude(3, jd), planetLongitude(4, jd), planetLongitude(5, jd)};
    }

    static double obliquity(double jd) {
        double T = (jd - 2451545.0) / 36525.0;
        return 23.4392911 - 0.0130042 * T;
    }

    /** Greenwich mean sidereal time in degrees. */
    static double gmst(double jd) {
        double T = (jd - 2451545.0) / 36525.0;
        return norm360(280.46061837 + 360.98564736629 * (jd - 2451545.0) + 0.000387933 * T * T - T * T * T / 38710000.0);
    }

    /** Ascendant ecliptic longitude for local sidereal angle and geographic latitude (degrees). */
    static double ascendant(double jd, double lat, double lonEast) {
        double ramc = rad(norm360(gmst(jd) + lonEast));
        double eps = rad(obliquity(jd));
        double asc = deg(Math.atan2(Math.cos(ramc), -(Math.sin(ramc) * Math.cos(eps) + Math.tan(rad(lat)) * Math.sin(eps))));
        return norm360(asc);
    }

    static int signIndex(double lon) { return (int) Math.floor(norm360(lon) / 30.0) % 12; }
    static String sign(double lon) { return SIGNS[signIndex(lon)]; }

    static String fmt(double lon) {
        double l = norm360(lon);
        int s = signIndex(l);
        double in = l - s * 30.0;
        int d = (int) Math.floor(in);
        int m = (int) Math.round((in - d) * 60.0);
        if (m == 60) { m = 0; d++; }
        if (d == 30) { d = 0; s = (s + 1) % 12; }
        return SIGNS[s] + " " + d + "\u00B0" + String.format(Locale.US, "%02d", m) + "'";
    }

    static final String[] ASPECT_NAMES = {"Conjunction", "Sextile", "Square", "Trine", "Opposition"};
    static final double[] ASPECT_ANGLES = {0, 60, 90, 120, 180};
    static final double[] ASPECT_ORBS = {8, 6, 7, 8, 8};

    static double separation(double a, double b) { double d = Math.abs(norm360(a) - norm360(b)) % 360.0; return d > 180 ? 360 - d : d; }

    /** Aspect name between two longitudes, or null. */
    static String aspect(double a, double b) {
        double s = separation(a, b);
        for (int i = 0; i < ASPECT_NAMES.length; i++) if (Math.abs(s - ASPECT_ANGLES[i]) <= ASPECT_ORBS[i]) return ASPECT_NAMES[i];
        return null;
    }

    static final class Chart {
        double jd, lat, lon, asc;
        double[] natal, transit;
        double transitJd;
        String wholeSign, equal;
        String birthLabel;
    }

    static int[] parseDate(String s) {
        String t = s == null ? "" : s.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").matcher(t);
        if (!m.matches()) {
            m = java.util.regex.Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(\\d{4})$").matcher(t);
            if (!m.matches()) throw new IllegalArgumentException("Birth date must look like 1990-07-15 or 07/15/1990.");
            int mo = Integer.parseInt(m.group(1)), d = Integer.parseInt(m.group(2)), y = Integer.parseInt(m.group(3));
            checkDate(y, mo, d);
            return new int[]{y, mo, d};
        }
        int y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
        checkDate(y, mo, d);
        return new int[]{y, mo, d};
    }

    static void checkDate(int y, int m, int d) {
        if (y < 1800 || y > 2050) throw new IllegalArgumentException("Birth year must be between 1800 and 2050 for this ephemeris.");
        if (m < 1 || m > 12 || d < 1 || d > 31) throw new IllegalArgumentException("That date is not valid.");
    }

    /** Returns local hours as fraction; blank = 12:00 (noon). */
    static double parseTime(String s) {
        String t = s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return 12.0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?$").matcher(t);
        if (!m.matches()) throw new IllegalArgumentException("Birth time must look like 14:30 or 2:30 PM.");
        int h = Integer.parseInt(m.group(1)), mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        String ap = m.group(3);
        if (ap != null) { if (h < 1 || h > 12) throw new IllegalArgumentException("Hour must be 1-12 with AM/PM."); if (ap.equals("pm") && h != 12) h += 12; if (ap.equals("am") && h == 12) h = 0; }
        if (h > 23 || mi > 59) throw new IllegalArgumentException("That time is not valid.");
        return h + mi / 60.0;
    }

    static Chart compute(String date, String time, double lat, double lonEast, double utcOffsetHours, long nowMs) {
        int[] d = parseDate(date);
        double local = parseTime(time);
        if (lat < -90 || lat > 90) throw new IllegalArgumentException("Latitude must be between -90 and 90.");
        if (lonEast < -180 || lonEast > 180) throw new IllegalArgumentException("Longitude must be between -180 and 180.");
        Chart c = new Chart();
        c.jd = julianDay(d[0], d[1], d[2], local - utcOffsetHours);
        c.lat = lat; c.lon = lonEast;
        c.natal = longitudes(c.jd);
        c.asc = ascendant(c.jd, lat, lonEast);
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.setTimeInMillis(nowMs);
        c.transitJd = julianDay(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0);
        c.transit = longitudes(c.transitJd);
        c.birthLabel = String.format(Locale.US, "%04d-%02d-%02d %02d:%02d local (UTC%+.1f)", d[0], d[1], d[2], (int) local, (int) Math.round((local - (int) local) * 60), utcOffsetHours);
        return c;
    }

    static String reading(Chart c) {
        StringBuilder b = new StringBuilder();
        b.append("NATAL CHART\nBirth: ").append(c.birthLabel).append(String.format(Locale.US, "\nPlace: latitude %.4f, longitude %.4f\nJulian Day (UT): %.5f\n\n", c.lat, c.lon, c.jd));
        int ascSign = signIndex(c.asc);
        for (int i = 0; i < PLANETS.length; i++) {
            int whole = ((signIndex(c.natal[i]) - ascSign) % 12 + 12) % 12 + 1;
            int equal = (int) Math.floor(norm360(c.natal[i] - c.asc) / 30.0) + 1;
            b.append(String.format(Locale.US, "%-8s %s   (whole-sign house %d, equal house %d)\n", PLANETS[i], fmt(c.natal[i]), whole, equal));
        }
        b.append(String.format(Locale.US, "%-8s %s\n", "Rising", fmt(c.asc)));
        b.append("\nWHOLE-SIGN HOUSES\n");
        for (int h = 0; h < 12; h++) b.append("House ").append(h + 1).append(": ").append(SIGNS[(ascSign + h) % 12]).append("\n");
        b.append("\nEQUAL HOUSES (cusps)\n");
        for (int h = 0; h < 12; h++) b.append("House ").append(h + 1).append(": ").append(fmt(c.asc + h * 30.0)).append("\n");
        b.append("\nNATAL ASPECTS\n");
        int n = 0;
        for (int i = 0; i < PLANETS.length; i++) for (int j = i + 1; j < PLANETS.length; j++) {
            String asp = aspect(c.natal[i], c.natal[j]);
            if (asp != null) { b.append(PLANETS[i]).append(" ").append(asp).append(" ").append(PLANETS[j])
                    .append(String.format(Locale.US, " (%.1f\u00B0 apart)\n", separation(c.natal[i], c.natal[j]))); n++; }
        }
        if (n == 0) b.append("No major aspects within orb.\n");
        b.append("\nTODAY'S TRANSITS\n");
        for (int i = 0; i < PLANETS.length; i++) b.append(String.format(Locale.US, "%-8s %s\n", PLANETS[i], fmt(c.transit[i])));
        b.append("\nTRANSITS TO NATAL PLANETS\n");
        n = 0;
        for (int i = 0; i < PLANETS.length; i++) for (int j = 0; j < PLANETS.length; j++) {
            String asp = aspect(c.transit[i], c.natal[j]);
            if (asp != null) { b.append("Transiting ").append(PLANETS[i]).append(" ").append(asp.toLowerCase(Locale.ROOT)).append(" natal ").append(PLANETS[j]).append("\n"); n++; }
        }
        if (n == 0) b.append("No major transit aspects within orb today.\n");
        b.append("\nPositions are computed on this device from astronomical formulas (accurate to a small fraction of a degree). Astrology readings are for reflection and entertainment.");
        return b.toString();
    }

    static String synthesisPrompt(Chart c) { return "Here is a computed natal chart and today's transits. Write a warm, detailed, well-organized astrology reading "
            + "(Sun, Moon, Rising, personal planets, houses, key aspects, and today's transits). Do not change any positions.\n\n" + reading(c); }
}
