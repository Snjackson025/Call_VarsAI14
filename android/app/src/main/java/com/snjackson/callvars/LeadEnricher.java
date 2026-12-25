package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v4.9.32: Lead Contact Enrichment. Finds local businesses (OpenStreetMap Nominatim + Overpass) and, for every lead
 * missing a phone or email, reads the lead's public website (homepage + contact/about pages) and extracts real public
 * phone numbers and emails. Falls back to a targeted web search. Never invents contact details. Leads with verified
 * phone/email are sorted to the top.
 */
final class LeadEnricher {
    static final class Lead {
        String name = "", city = "", website = "", phone = "", email = "", address = "", source = "";
        boolean phoneFromSite, emailFromSite;
        int score() { return (phone.isEmpty() ? 0 : 2) + (email.isEmpty() ? 0 : 2) + (website.isEmpty() ? 0 : 1); }
    }

    static final Pattern MAILTO = Pattern.compile("(?i)mailto:([^\"'?>\\s]+)");
    static final Pattern TEL = Pattern.compile("(?i)tel:([^\"'>]+)");
    static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    static final Pattern PHONE = Pattern.compile("(?<![\\d])(?:\\+?1[\\s.-]?)?\\(?([2-9]\\d{2})\\)?[\\s.-]?(\\d{3})[\\s.-]?(\\d{4})(?![\\d])");
    static final Pattern INTL = Pattern.compile("\\+\\d[\\d\\s().-]{7,17}\\d");

    static boolean junkEmail(String e) {
        String l = e.toLowerCase(Locale.ROOT);
        if (l.matches(".*\\.(png|jpe?g|gif|svg|webp|css|js|ico|bmp|tiff?)$")) return true;
        for (String bad : new String[]{"example.com", "example.org", "domain.com", "yourdomain", "email.com", "wixpress.com", "sentry.io", "sentry-next",
                "noreply@", "no-reply@", "donotreply@", "@sentry", "godaddy.com", "squarespace.com", "@2x", "yourname@", "name@", "user@", "username@", "test@", "john.doe@", "johndoe@"})
            if (l.contains(bad)) return true;
        return l.length() > 80;
    }

    static List<String> emails(String html) {
        Set<String> out = new LinkedHashSet<>();
        if (html == null) return new ArrayList<>();
        String h = decode(html);
        Matcher m = MAILTO.matcher(h);
        while (m.find()) {
            String e = m.group(1).trim();
            try { e = java.net.URLDecoder.decode(e, "UTF-8"); } catch (Exception ignored) { }
            if (EMAIL.matcher(e).matches() && !junkEmail(e)) out.add(e.toLowerCase(Locale.ROOT));
        }
        m = EMAIL.matcher(h.replaceAll("<[^>]+>", " ") + " " + h);
        while (m.find()) {
            String e = m.group();
            if (!junkEmail(e)) out.add(e.toLowerCase(Locale.ROOT));
        }
        // cloudflare email protection
        Matcher cf = Pattern.compile("data-cfemail=\"([0-9a-fA-F]+)\"").matcher(h);
        while (cf.find()) {
            String d = cfDecode(cf.group(1));
            if (EMAIL.matcher(d).matches() && !junkEmail(d)) out.add(d.toLowerCase(Locale.ROOT));
        }
        return new ArrayList<>(out);
    }

    static String cfDecode(String hex) {
        try {
            int k = Integer.parseInt(hex.substring(0, 2), 16);
            StringBuilder sb = new StringBuilder();
            for (int i = 2; i + 1 < hex.length(); i += 2) sb.append((char) (Integer.parseInt(hex.substring(i, i + 2), 16) ^ k));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    static String decode(String h) {
        return h.replace("&#64;", "@").replace("&#064;", "@").replace("&commat;", "@").replace("%40", "@").replace("[at]", "@").replace("&#46;", ".");
    }

    static String cleanPhone(String raw) {
        if (raw == null) return "";
        String d = raw.replaceAll("[^\\d+]", "");
        boolean plus = d.startsWith("+");
        String digits = d.replace("+", "");
        if (digits.length() == 11 && digits.startsWith("1")) digits = digits.substring(1);
        if (digits.length() == 10 && "23456789".indexOf(digits.charAt(0)) >= 0) {
            if (digits.charAt(3) < '2') return "";   // exchange can't start with 0/1
            if (digits.matches("(\\d)\\1{9}")) return "";
            return "(" + digits.substring(0, 3) + ") " + digits.substring(3, 6) + "-" + digits.substring(6);
        }
        if (plus && digits.length() >= 8 && digits.length() <= 15) return "+" + digits;
        return "";
    }

    static List<String> phones(String html) {
        Set<String> out = new LinkedHashSet<>();
        if (html == null) return new ArrayList<>();
        Matcher m = TEL.matcher(html);
        while (m.find()) {
            String p = m.group(1);
            try { p = java.net.URLDecoder.decode(p, "UTF-8"); } catch (Exception ignored) { }
            String c = cleanPhone(p);
            if (!c.isEmpty()) out.add(c);
        }
        String text = html.replaceAll("(?is)<script.*?</script>", " ").replaceAll("(?is)<style.*?</style>", " ").replaceAll("<[^>]+>", " ");
        m = PHONE.matcher(text);
        while (m.find()) { String c = cleanPhone(m.group()); if (!c.isEmpty()) out.add(c); }
        m = INTL.matcher(text);
        while (m.find()) { String c = cleanPhone(m.group()); if (!c.isEmpty()) out.add(c); }
        return new ArrayList<>(out);
    }

    static String fetch(String url, int timeoutMs) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CallVarsAI214/4.9.32");
            c.setRequestProperty("Accept", "text/html,application/json,*/*");
            int code = c.getResponseCode();
            if (code >= 400) { c.disconnect(); return ""; }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) > 0 && total < 1_500_000) { bo.write(buf, 0, n); total += n; }
            in.close();
            c.disconnect();
            return bo.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    static String base(String site) {
        if (site == null) return "";
        String s = site.trim();
        if (s.isEmpty()) return "";
        if (!s.matches("(?i)^https?://.*")) s = "https://" + s;
        try {
            URL u = new URL(s);
            return u.getProtocol() + "://" + u.getHost();
        } catch (Exception e) { return s; }
    }

    /** Enriches one lead from its website, then web search if still missing. */
    static void enrich(Lead l) {
        if (!l.website.isEmpty()) {
            String b = base(l.website);
            List<String> pages = new ArrayList<>();
            pages.add(fetch(l.website.matches("(?i)^https?://.*") ? l.website : "https://" + l.website, 6000));
            String home = pages.get(0);
            for (String path : new String[]{"/contact", "/contact-us", "/contact-us/", "/about"}) {
                if (!l.phone.isEmpty() && !l.email.isEmpty() && pages.size() > 1) break;
                // follow a contact link from the homepage if present
                pages.add(fetch(b + path, 5000));
                if (pages.size() >= 3) break;
            }
            Matcher link = Pattern.compile("(?i)href=[\"']([^\"']*contact[^\"']*)[\"']").matcher(home);
            if (link.find()) {
                String h = link.group(1);
                if (h.startsWith("/")) h = b + h;
                if (h.startsWith("http")) pages.add(fetch(h, 5000));
            }
            for (String p : pages) {
                if (p == null || p.isEmpty()) continue;
                if (l.phone.isEmpty()) { List<String> ph = phones(p); if (!ph.isEmpty()) { l.phone = ph.get(0); l.phoneFromSite = true; } }
                if (l.email.isEmpty()) { List<String> em = emails(p); if (!em.isEmpty()) { l.email = em.get(0); l.emailFromSite = true; } }
            }
        }
        if (l.phone.isEmpty() || l.email.isEmpty() || l.website.isEmpty()) {
            try {
                String q = "\"" + l.name + "\" " + (l.city.isEmpty() ? "" : "\"" + l.city + "\" ") + "phone email";
                String html = fetch("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(q, "UTF-8"), 7000);
                String text = html.replaceAll("<[^>]+>", " ");
                if (l.phone.isEmpty()) { List<String> ph = phones(text); if (!ph.isEmpty()) { l.phone = ph.get(0); l.phoneFromSite = true; } }
                if (l.email.isEmpty()) { List<String> em = emails(text); if (!em.isEmpty()) { l.email = em.get(0); l.emailFromSite = true; } }
                if (l.website.isEmpty()) {
                    Matcher m = Pattern.compile("uddg=([^&\"]+)").matcher(html);
                    while (m.find()) {
                        String u = java.net.URLDecoder.decode(m.group(1), "UTF-8");
                        String low = u.toLowerCase(Locale.ROOT);
                        if (low.contains("facebook.") || low.contains("yelp.") || low.contains("duckduckgo.") || low.contains("yellowpages.") || low.contains("instagram.") || low.contains("linkedin.")) continue;
                        l.website = u;
                        break;
                    }
                    if (!l.website.isEmpty() && (l.phone.isEmpty() || l.email.isEmpty())) {
                        String p = fetch(l.website, 6000);
                        if (l.phone.isEmpty()) { List<String> ph = phones(p); if (!ph.isEmpty()) { l.phone = ph.get(0); l.phoneFromSite = true; } }
                        if (l.email.isEmpty()) { List<String> em = emails(p); if (!em.isEmpty()) { l.email = em.get(0); l.emailFromSite = true; } }
                    }
                }
            } catch (Exception ignored) { }
        }
    }

    static void enrichAll(List<Lead> leads) {
        ExecutorService ex = Executors.newFixedThreadPool(6);
        List<Future<?>> fs = new ArrayList<>();
        for (Lead l : leads) fs.add(ex.submit(() -> { if (l.phone.isEmpty() || l.email.isEmpty()) enrich(l); }));
        long deadline = System.currentTimeMillis() + 45_000;
        for (Future<?> f : fs) {
            long left = deadline - System.currentTimeMillis();
            try { if (left > 0) f.get(left, TimeUnit.MILLISECONDS); else f.cancel(true); } catch (Exception ignored) { }
        }
        ex.shutdownNow();
        sort(leads);
    }

    static void sort(List<Lead> leads) {
        leads.sort((x, y) -> Integer.compare(y.score(), x.score()));
    }

    /** Finds businesses of a kind near a place via OpenStreetMap, then enriches contacts. */
    static List<Lead> find(String what, String where, int limit) throws Exception {
        List<Lead> out = new ArrayList<>();
        String geo = fetch("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" + URLEncoder.encode(where, "UTF-8"), 10000);
        JSONArray g = new JSONArray(geo.isEmpty() ? "[]" : geo);
        if (g.length() == 0) return out;
        double lat = g.getJSONObject(0).getDouble("lat"), lon = g.getJSONObject(0).getDouble("lon");
        String w = what.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").trim();
        String tag = osmTag(w);
        String q = "[out:json][timeout:20];(nwr(around:15000," + lat + "," + lon + ")" + tag + ";nwr(around:15000," + lat + "," + lon + ")[\"name\"~\"" + w.replace(" ", ".*") + "\",i];);out center tags 80;";
        String res = post("https://overpass-api.de/api/interpreter", "data=" + URLEncoder.encode(q, "UTF-8"), 25000);
        JSONArray els = new JSONObject(res.isEmpty() ? "{}" : res).optJSONArray("elements");
        Set<String> seen = new LinkedHashSet<>();
        if (els != null) for (int i = 0; i < els.length() && out.size() < limit; i++) {
            JSONObject t = els.getJSONObject(i).optJSONObject("tags");
            if (t == null) continue;
            String name = t.optString("name", "").trim();
            if (name.isEmpty() || !seen.add(name.toLowerCase(Locale.ROOT))) continue;
            Lead l = new Lead();
            l.name = name;
            l.city = where;
            l.website = first(t, "website", "contact:website", "url");
            l.phone = cleanPhone(first(t, "phone", "contact:phone", "contact:mobile", "mobile"));
            l.email = first(t, "email", "contact:email").toLowerCase(Locale.ROOT);
            if (!l.email.isEmpty() && junkEmail(l.email)) l.email = "";
            l.address = (t.optString("addr:housenumber", "") + " " + t.optString("addr:street", "") + " " + t.optString("addr:city", "")).trim().replaceAll("\\s+", " ");
            l.source = "OpenStreetMap";
            out.add(l);
        }
        enrichAll(out);
        return out;
    }

    static String osmTag(String w) {
        String[][] map = {{"restaurant", "[\"amenity\"=\"restaurant\"]"}, {"cafe", "[\"amenity\"=\"cafe\"]"}, {"coffee", "[\"amenity\"=\"cafe\"]"},
                {"bar", "[\"amenity\"=\"bar\"]"}, {"hotel", "[\"tourism\"=\"hotel\"]"}, {"dentist", "[\"amenity\"=\"dentist\"]"}, {"doctor", "[\"amenity\"=\"doctors\"]"},
                {"pharmacy", "[\"amenity\"=\"pharmacy\"]"}, {"gym", "[\"leisure\"=\"fitness_centre\"]"}, {"salon", "[\"shop\"=\"hairdresser\"]"}, {"barber", "[\"shop\"=\"hairdresser\"]"},
                {"plumber", "[\"craft\"=\"plumber\"]"}, {"electrician", "[\"craft\"=\"electrician\"]"}, {"lawyer", "[\"office\"=\"lawyer\"]"}, {"attorney", "[\"office\"=\"lawyer\"]"},
                {"car repair", "[\"shop\"=\"car_repair\"]"}, {"auto", "[\"shop\"=\"car_repair\"]"}, {"bakery", "[\"shop\"=\"bakery\"]"}, {"supermarket", "[\"shop\"=\"supermarket\"]"},
                {"real estate", "[\"office\"=\"estate_agent\"]"}, {"realtor", "[\"office\"=\"estate_agent\"]"}, {"insurance", "[\"office\"=\"insurance\"]"}, {"church", "[\"amenity\"=\"place_of_worship\"]"}};
        for (String[] m : map) if (w.contains(m[0])) return m[1];
        return "[\"shop\"]";
    }

    static String first(JSONObject t, String... keys) { for (String k : keys) { String v = t.optString(k, "").trim(); if (!v.isEmpty()) return v.split(";")[0].trim(); } return ""; }

    static String post(String url, String body, int timeoutMs) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            c.setRequestProperty("User-Agent", "CallVarsAI214/4.9.32");
            c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return bo.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    static String format(String what, String where, List<Lead> leads) {
        if (leads.isEmpty()) return "I couldn't find " + what + " leads near " + where + " from public map data. Try a nearby bigger city or a different business type.";
        int withContact = 0;
        StringBuilder sb = new StringBuilder("Leads: " + what + " near " + where + " (" + leads.size() + " found, leads with phone or email first)\n");
        int i = 1;
        for (Lead l : leads) {
            boolean c = !l.phone.isEmpty() || !l.email.isEmpty();
            if (c) withContact++;
            sb.append(i++).append(". ").append(l.name);
            if (!l.phone.isEmpty()) sb.append(" | Phone: ").append(l.phone);
            if (!l.email.isEmpty()) sb.append(" | Email: ").append(l.email);
            if (!l.website.isEmpty()) sb.append(" | Web: ").append(l.website);
            if (!l.address.isEmpty()) sb.append(" | ").append(l.address);
            if (!c) sb.append(" | no public phone or email found");
            sb.append('\n');
        }
        sb.append(withContact).append(" of ").append(leads.size()).append(" leads have a real public phone number or email.");
        return sb.toString().trim();
    }

    /** "find leads: plumbers in Dallas" / "find me 10 dentists near Austin". Returns {what, where} or null. */
    static String[] request(String heard) {
        if (heard == null) return null;
        String h = heard.toLowerCase(Locale.ROOT).replace('\u2019', '\'').trim();
        if (!h.matches(".*\\b(leads?|prospects?|businesses|companies)\\b.*") || !h.matches(".*\\b(find|get|search|look for|generate|pull|give me|list)\\b.*")) return null;
        Matcher m = Pattern.compile("(?:leads?|prospects?|businesses|companies)\\s*(?:for|of|:)?\\s*(?:\\d+\\s+)?(.+?)\\s+(?:in|near|around|close to)\\s+(.+)$").matcher(h);
        if (m.find()) return new String[]{clean(m.group(1)), clean(m.group(2))};
        m = Pattern.compile("(?:find|get|search|look for|generate|pull|give me|list)\\s+(?:me\\s+)?(?:\\d+\\s+)?(.+?)\\s+(?:leads?|prospects?)\\s+(?:in|near|around)\\s+(.+)$").matcher(h);
        if (m.find()) return new String[]{clean(m.group(1)), clean(m.group(2))};
        m = Pattern.compile("(?:find|get|search|look for|give me|list)\\s+(?:me\\s+)?(?:\\d+\\s+)?(.+?)\\s+(?:in|near|around)\\s+(.+)$").matcher(h);
        if (m.find() && h.contains("lead")) return new String[]{clean(m.group(1)), clean(m.group(2))};
        return null;
    }

    static String clean(String s) { return s.replaceAll("[?.!]+$", "").replaceAll("^(some|local|new)\\s+", "").trim(); }
}
