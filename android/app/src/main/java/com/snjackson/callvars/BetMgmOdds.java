package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v4.9.31: BetMGM Odds & Line Scanner. BetMGM has no public API for placing bets and prohibits automated betting,
 * so this only reads live BetMGM odds (The Odds API or TheRundown), compares them with other books and Kalshi,
 * and the user places any wager manually in the BetMGM app.
 */
final class BetMgmOdds {
    private BetMgmOdds() {}

    static final String K_ODDS_KEY = "odds_api_key";
    static final String K_PROVIDER = "odds_provider";     // auto | oddsapi | rundown | rundown_rapid
    static final String K_ALERTS = "betmgm_watch_alerts";
    static final String K_ALERT_LOG = "betmgm_alert_log";
    static final String K_SNAPSHOT = "betmgm_snapshot_";
    static final int BETMGM_AFFILIATE = 22;

    static String key(Context c) { return SecureStore.get(c).getString(K_ODDS_KEY, "").trim(); }

    static final class Resp { int code; String body = ""; String error; Map<String, String> headers = new HashMap<>(); }

    static Resp get(String url, Map<String, String> headers) {
        Resp r = new Resp();
        try {
            HttpURLConnection h = Net.open(url);
            h.setConnectTimeout(15000); h.setReadTimeout(25000);
            h.setRequestProperty("Accept", "application/json");
            h.setRequestProperty("User-Agent", "CallVarsAI214");
            if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) h.setRequestProperty(e.getKey(), e.getValue());
            r.code = h.getResponseCode();
            for (Map.Entry<String, List<String>> e : h.getHeaderFields().entrySet()) if (e.getKey() != null && !e.getValue().isEmpty()) r.headers.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue().get(0));
            InputStream in = r.code >= 400 ? h.getErrorStream() : h.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while (in != null && (n = in.read(buf)) > 0) b.write(buf, 0, n);
            r.body = b.toString("UTF-8");
            h.disconnect();
        } catch (Exception e) { r.error = e.getClass().getSimpleName() + ": " + e.getMessage(); }
        return r;
    }

    // ------------------------------------------------------------------ math

    /** American odds -> implied probability (includes the book's vig). */
    static double implied(double american) {
        if (american == 0) return Double.NaN;
        return american > 0 ? 100.0 / (american + 100.0) : (-american) / ((-american) + 100.0);
    }

    static double decimal(double american) {
        if (american == 0) return Double.NaN;
        return american > 0 ? 1 + american / 100.0 : 1 + 100.0 / (-american);
    }

    static double toAmerican(double prob) {
        if (prob <= 0 || prob >= 1) return Double.NaN;
        return prob >= 0.5 ? -100.0 * prob / (1 - prob) : 100.0 * (1 - prob) / prob;
    }

    /** Removes vig from a two-way market. Returns fair probability of side a. */
    static double devig(double probA, double probB) {
        double s = probA + probB;
        return s <= 0 ? Double.NaN : probA / s;
    }

    /** Expected profit per $1 staked at BetMGM if the fair probability is fairProb. Positive = +EV. */
    static double ev(double betmgmAmerican, double fairProb) { return fairProb * decimal(betmgmAmerican) - 1; }

    /** Edge of a Kalshi contract priced at kalshiProb (0..1) against a fair probability. Positive = Kalshi is cheaper than fair. */
    static double kalshiEdge(double fairProb, double kalshiProb) { return fairProb - kalshiProb; }

    /** Two-way arbitrage margin: > 0 means betting both sides at the best prices locks a profit. */
    static double arbMargin(double bestAmericanA, double bestAmericanB) {
        return 1 - (1 / decimal(bestAmericanA) + 1 / decimal(bestAmericanB));
    }

    static String pct(double p) { return Double.isNaN(p) ? "-" : String.format(Locale.US, "%.1f%%", p * 100); }
    static String am(double a) { return Double.isNaN(a) || a == 0 ? "-" : (a > 0 ? "+" : "") + String.valueOf((long) Math.round(a)); }

    // ------------------------------------------------------------------ normalized odds

    static final class Quote { String book; double price; Double point; }
    static final class Outcome { String market; String name; Double point; List<Quote> quotes = new ArrayList<>(); Quote betmgm; }
    static final class Game {
        String id, sport, home, away, start;
        List<Outcome> outcomes = new ArrayList<>();
        String title() { return away + " @ " + home; }
        Outcome find(String market, String name) {
            for (Outcome o : outcomes) if (o.market.equals(market) && o.name.equalsIgnoreCase(name)) return o;
            return null;
        }
    }

    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

    /** The Odds API: /v4/sports/{sport}/odds */
    static List<Game> parseOddsApi(String json) throws Exception {
        List<Game> out = new ArrayList<>();
        JSONArray arr = new JSONArray(json);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject e = arr.getJSONObject(i);
            Game g = new Game();
            g.id = e.optString("id"); g.sport = e.optString("sport_title", e.optString("sport_key"));
            g.home = e.optString("home_team"); g.away = e.optString("away_team"); g.start = e.optString("commence_time");
            JSONArray books = e.optJSONArray("bookmakers");
            Map<String, Outcome> idx = new LinkedHashMap<>();
            if (books != null) for (int b = 0; b < books.length(); b++) {
                JSONObject bk = books.getJSONObject(b);
                String bkey = bk.optString("key"), btitle = bk.optString("title", bkey);
                JSONArray mk = bk.optJSONArray("markets");
                if (mk == null) continue;
                for (int m = 0; m < mk.length(); m++) {
                    JSONObject mo = mk.getJSONObject(m);
                    String market = mo.optString("key");
                    JSONArray oc = mo.optJSONArray("outcomes");
                    if (oc == null) continue;
                    for (int k = 0; k < oc.length(); k++) {
                        JSONObject o = oc.getJSONObject(k);
                        String name = o.optString("name");
                        if (market.equals("totals")) name = name; // Over / Under
                        String id = market + "|" + name.toLowerCase(Locale.ROOT);
                        Outcome x = idx.get(id);
                        if (x == null) { x = new Outcome(); x.market = market; x.name = name; idx.put(id, x); g.outcomes.add(x); }
                        Quote q = new Quote();
                        q.book = btitle; q.price = o.optDouble("price", 0);
                        if (o.has("point")) q.point = o.optDouble("point");
                        if (q.price == 0) continue;
                        x.quotes.add(q);
                        if (bkey.equalsIgnoreCase("betmgm")) { x.betmgm = q; x.point = q.point; }
                    }
                }
            }
            out.add(g);
        }
        return out;
    }

    /** TheRundown V2: events[].markets[].participants[].lines[].prices{affiliate_id} */
    static List<Game> parseRundown(String json, Map<String, String> affiliateNames) throws Exception {
        List<Game> out = new ArrayList<>();
        JSONObject root = new JSONObject(json);
        JSONArray evs = root.optJSONArray("events");
        if (evs == null) return out;
        for (int i = 0; i < evs.length(); i++) {
            JSONObject e = evs.getJSONObject(i);
            Game g = new Game();
            g.id = e.optString("event_id"); g.sport = String.valueOf(e.optInt("sport_id")); g.start = e.optString("event_date");
            JSONArray teams = e.optJSONArray("teams");
            if (teams != null && teams.length() >= 2) { g.away = teamName(teams.getJSONObject(0)); g.home = teamName(teams.getJSONObject(1)); }
            else { g.away = "?"; g.home = "?"; }
            JSONArray mk = e.optJSONArray("markets");
            if (mk != null) for (int m = 0; m < mk.length(); m++) {
                JSONObject mo = mk.getJSONObject(m);
                int mid = mo.optInt("market_id");
                if (mo.optInt("period_id", 0) != 0) continue;
                String market = mid == 1 ? "h2h" : mid == 2 ? "spreads" : mid == 3 ? "totals" : "market" + mid;
                JSONArray parts = mo.optJSONArray("participants");
                if (parts == null) continue;
                for (int p = 0; p < parts.length(); p++) {
                    JSONObject po = parts.getJSONObject(p);
                    String name = po.optString("name", "");
                    if (name.isEmpty()) name = po.optJSONObject("team") != null ? teamName(po.optJSONObject("team")) : String.valueOf(po.opt("id"));
                    JSONArray lines = po.optJSONArray("lines");
                    if (lines == null) continue;
                    for (int l = 0; l < lines.length(); l++) {
                        JSONObject ln = lines.getJSONObject(l);
                        JSONObject prices = ln.optJSONObject("prices");
                        if (prices == null) continue;
                        Outcome x = new Outcome();
                        x.market = market; x.name = name;
                        String val = ln.optString("value", "");
                        if (!val.isEmpty()) try { x.point = Double.parseDouble(val); } catch (Exception ignored) { }
                        Iterator<String> it = prices.keys();
                        while (it.hasNext()) {
                            String aff = it.next();
                            JSONObject pr = prices.optJSONObject(aff);
                            if (pr == null) continue;
                            if (pr.has("closed_at") && !pr.isNull("closed_at") && !pr.optString("closed_at").isEmpty()) continue;
                            double price = pr.optDouble("price", 0);
                            if (price == 0 || Math.abs(price) < 100 && price != 0 && Math.abs(price) < 1) continue; // sentinel
                            Quote q = new Quote();
                            q.book = affiliateNames != null && affiliateNames.containsKey(aff) ? affiliateNames.get(aff) : "Book " + aff;
                            q.price = price; q.point = x.point;
                            x.quotes.add(q);
                            if (String.valueOf(BETMGM_AFFILIATE).equals(aff)) x.betmgm = q;
                        }
                        if (!x.quotes.isEmpty()) g.outcomes.add(x);
                    }
                }
            }
            out.add(g);
        }
        return out;
    }

    static String teamName(JSONObject t) {
        String n = t.optString("name", "");
        String mascot = t.optString("mascot", "");
        if (!mascot.isEmpty() && !n.contains(mascot)) n = (n + " " + mascot).trim();
        return n.isEmpty() ? t.optString("team_name", "?") : n;
    }

    static Map<String, String> rundownAffiliates() {
        Map<String, String> m = new HashMap<>();
        try {
            Resp r = get("https://therundown.io/api/v2/affiliates", null);
            if (r.code == 200) {
                JSONArray a = new JSONObject(r.body).optJSONArray("affiliates");
                if (a != null) for (int i = 0; i < a.length(); i++) m.put(String.valueOf(a.getJSONObject(i).optInt("affiliate_id")), a.getJSONObject(i).optString("affiliate_name"));
            }
        } catch (Exception ignored) { }
        return m;
    }

    // ------------------------------------------------------------------ fetching

    static final String[][] ODDS_API_SPORTS = {
            {"americanfootball_nfl", "NFL"}, {"americanfootball_ncaaf", "NCAA Football"}, {"basketball_nba", "NBA"},
            {"basketball_ncaab", "NCAA Basketball"}, {"baseball_mlb", "MLB"}, {"icehockey_nhl", "NHL"},
            {"mma_mixed_martial_arts", "MMA / UFC"}, {"soccer_epl", "EPL Soccer"}, {"soccer_usa_mls", "MLS Soccer"}};
    static final String[][] RUNDOWN_SPORTS = {
            {"2", "NFL"}, {"1", "NCAA Football"}, {"4", "NBA"}, {"5", "NCAA Basketball"}, {"3", "MLB"}, {"6", "NHL"},
            {"7", "MMA / UFC"}, {"11", "EPL Soccer"}, {"10", "MLS Soccer"}};

    static final class Fetch { String provider; List<Game> games; String note = ""; }

    static Fetch fetch(Context c, int sportIdx, String date) throws Exception {
        String k = key(c);
        if (k.isEmpty()) throw new Exception("Add your TheRundown / Odds API key in My Keys & Health (or in this tab) first. Both have free tiers.");
        String pref = SecureStore.get(c).getString(K_PROVIDER, "auto");
        List<String> errs = new ArrayList<>();
        if (pref.equals("auto") || pref.equals("oddsapi")) {
            String sport = ODDS_API_SPORTS[Math.max(0, Math.min(sportIdx, ODDS_API_SPORTS.length - 1))][0];
            Resp r = get("https://api.the-odds-api.com/v4/sports/" + sport + "/odds/?apiKey=" + enc(k) + "&regions=us&markets=h2h,spreads,totals&oddsFormat=american&dateFormat=iso", null);
            if (r.code == 200) { Fetch f = new Fetch(); f.provider = "The Odds API"; f.games = parseOddsApi(r.body); f.note = "Requests remaining: " + r.headers.getOrDefault("x-requests-remaining", "?"); return f; }
            errs.add("The Odds API: " + (r.error != null ? r.error : "HTTP " + r.code + " " + shortMsg(r.body)));
            if (pref.equals("oddsapi")) throw new Exception(errs.get(0));
        }
        if (pref.equals("auto") || pref.startsWith("rundown")) {
            String sport = RUNDOWN_SPORTS[Math.max(0, Math.min(sportIdx, RUNDOWN_SPORTS.length - 1))][0];
            String path = "/api/v2/sports/" + sport + "/events/" + date + "?market_ids=1,2,3&line_scope=main";
            Resp r;
            if (pref.equals("rundown_rapid")) {
                Map<String, String> h = new HashMap<>(); h.put("X-RapidAPI-Key", k); h.put("X-RapidAPI-Host", "therundown-therundown-v1.p.rapidapi.com");
                r = get("https://therundown-therundown-v1.p.rapidapi.com/api/v2/sports/" + sport + "/events/" + date + "?market_ids=1,2,3", h);
            } else {
                Map<String, String> h = new HashMap<>(); h.put("X-TheRundown-Key", k);
                r = get("https://therundown.io" + path, h);
                if (r.code == 401 || r.code == 403) {
                    Map<String, String> h2 = new HashMap<>(); h2.put("X-RapidAPI-Key", k); h2.put("X-RapidAPI-Host", "therundown-therundown-v1.p.rapidapi.com");
                    Resp rr = get("https://therundown-therundown-v1.p.rapidapi.com/api/v2/sports/" + sport + "/events/" + date + "?market_ids=1,2,3", h2);
                    if (rr.code == 200) r = rr;
                }
            }
            if (r.code == 200) { Fetch f = new Fetch(); f.provider = "TheRundown"; f.games = parseRundown(r.body, rundownAffiliates()); return f; }
            errs.add("TheRundown: " + (r.error != null ? r.error : "HTTP " + r.code + " " + shortMsg(r.body)));
        }
        throw new Exception(String.join("\n", errs));
    }

    static String shortMsg(String s) { if (s == null) return ""; s = s.replaceAll("\\s+", " ").trim(); return s.length() > 200 ? s.substring(0, 200) : s; }

    // ------------------------------------------------------------------ analysis

    static String marketName(String m) { return m.equals("h2h") ? "Moneyline" : m.equals("spreads") ? "Spread" : m.equals("totals") ? "Total" : m; }

    /** Consensus fair probability for an outcome: average of devigged two-way probabilities from the OTHER books. */
    static double consensusFair(Game g, Outcome o) {
        // find the opposite outcome in the same market
        Outcome opp = null;
        for (Outcome x : g.outcomes) {
            if (x == o || !x.market.equals(o.market)) continue;
            if (o.market.equals("totals")) { if (!x.name.equalsIgnoreCase(o.name)) { opp = x; break; } }
            else if (!x.name.equalsIgnoreCase(o.name)) { opp = x; break; }
        }
        double sum = 0; int n = 0;
        for (Quote q : o.quotes) {
            if (o.betmgm != null && q == o.betmgm) continue;
            double p = implied(q.price);
            if (opp != null) {
                for (Quote q2 : opp.quotes) if (q2.book.equals(q.book)) {
                    if (o.point != null && q.point != null && q2.point != null && !o.market.equals("h2h") && Math.abs(Math.abs(q.point) - Math.abs(q2.point)) > 0.01) break;
                    p = devig(p, implied(q2.price)); break;
                }
            }
            if (!Double.isNaN(p)) { sum += p; n++; }
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    static Quote best(Outcome o) {
        Quote b = null;
        for (Quote q : o.quotes) if (b == null || decimal(q.price) > decimal(b.price)) b = q;
        return b;
    }

    /** Full scan text with +EV lines, arbitrage and line moves vs the previous scan. */
    static String analyze(Context c, Fetch f, String sportLabel) {
        StringBuilder b = new StringBuilder();
        b.append("BETMGM ODDS SCAN - ").append(sportLabel).append(" via ").append(f.provider).append('\n');
        if (!f.note.isEmpty()) b.append(f.note).append('\n');
        b.append(f.games.size()).append(" games. BetMGM lines are compared with the other books (vig removed).\n\n");
        JSONObject prev = new JSONObject();
        String snapKey = K_SNAPSHOT + sportLabel.replaceAll("\\W", "");
        try { prev = new JSONObject(SecureStore.get(c).getString(snapKey, "{}")); } catch (Exception ignored) { }
        JSONObject now = new JSONObject();
        int evCount = 0, arbCount = 0, moves = 0, withMgm = 0;
        for (Game g : f.games) {
            StringBuilder gb = new StringBuilder();
            gb.append("== ").append(g.title()).append("  (").append(g.start.replace("T", " ").replace("Z", " UTC")).append(")\n");
            boolean any = false;
            for (Outcome o : g.outcomes) {
                if (o.betmgm == null) continue;
                any = true; withMgm++;
                double mgmImp = implied(o.betmgm.price);
                double fair = consensusFair(g, o);
                double e = Double.isNaN(fair) ? Double.NaN : ev(o.betmgm.price, fair);
                String pt = o.betmgm.point != null && !o.market.equals("h2h") ? " " + (o.betmgm.point > 0 && !o.market.equals("totals") ? "+" : "") + trim(o.betmgm.point) : "";
                gb.append("  ").append(marketName(o.market)).append(" ").append(o.name).append(pt).append(": BetMGM ").append(am(o.betmgm.price))
                        .append(" (implied ").append(pct(mgmImp)).append(")");
                Quote best = best(o);
                if (best != null) gb.append("  best ").append(am(best.price)).append(" @ ").append(best.book);
                if (!Double.isNaN(fair)) gb.append("  fair ").append(pct(fair));
                if (!Double.isNaN(e)) {
                    gb.append("  EV ").append(String.format(Locale.US, "%+.1f%%", e * 100));
                    if (e > 0.01) { gb.append("  << +EV"); evCount++; }
                }
                String sk = g.id + "|" + o.market + "|" + o.name;
                try {
                    now.put(sk, o.betmgm.price);
                    if (prev.has(sk) && prev.getDouble(sk) != o.betmgm.price) {
                        gb.append("  MOVED from ").append(am(prev.getDouble(sk)));
                        moves++;
                    }
                } catch (Exception ignored) { }
                gb.append('\n');
            }
            // arbitrage: BetMGM side vs best opposite elsewhere
            for (Outcome o : g.outcomes) {
                if (o.betmgm == null || !o.market.equals("h2h")) continue;
                for (Outcome x : g.outcomes) {
                    if (x == o || !x.market.equals("h2h")) continue;
                    Quote bx = best(x);
                    if (bx == null) continue;
                    double m = arbMargin(o.betmgm.price, bx.price);
                    if (m > 0) { gb.append("  ARBITRAGE: BetMGM ").append(o.name).append(' ').append(am(o.betmgm.price)).append(" + ").append(bx.book).append(' ').append(x.name).append(' ').append(am(bx.price)).append(String.format(Locale.US, " locks %.2f%%", m * 100)).append('\n'); arbCount++; }
                }
            }
            if (any) b.append(gb).append('\n');
        }
        if (withMgm == 0) b.append("No BetMGM lines were returned for this sport/date.\n");
        SecureStore.get(c).edit().putString(snapKey, now.toString()).apply();
        b.append("Summary: ").append(evCount).append(" +EV BetMGM lines, ").append(arbCount).append(" arbitrage spots, ").append(moves).append(" BetMGM line moves since the last scan.\n");
        b.append("Odds scanner only: place any wager yourself in the BetMGM app.");
        return b.toString();
    }

    static String trim(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    /** Compares BetMGM moneylines with Kalshi open markets whose title mentions the team. */
    static String kalshiCompare(Context c, Fetch f) {
        StringBuilder b = new StringBuilder("KALSHI vs BETMGM (moneyline implied probability vs Kalshi YES price)\n");
        int found = 0;
        Map<String, List<KalshiClient.Market>> cache = new HashMap<>();
        for (Game g : f.games) {
            for (Outcome o : g.outcomes) {
                if (o.betmgm == null || !o.market.equals("h2h")) continue;
                String team = o.name;
                if (team.equalsIgnoreCase("Draw")) continue;
                String[] words = team.split("\\s+");
                String kw = words[words.length - 1];
                if (kw.length() < 3 && words.length > 1) kw = words[words.length - 2];
                try {
                    List<KalshiClient.Market> ms = cache.get(kw);
                    if (ms == null) { ms = KalshiClient.markets(c, kw, 200); cache.put(kw, ms); }
                    double fair = consensusFair(g, o);
                    double mgm = implied(o.betmgm.price);
                    for (KalshiClient.Market m : ms) {
                        String hay = (m.title + " " + m.sub).toLowerCase(Locale.ROOT);
                        if (!hay.contains(kw.toLowerCase(Locale.ROOT))) continue;
                        if (!(hay.contains("win") || hay.contains("beat") || m.ticker.toUpperCase(Locale.ROOT).contains("GAME"))) continue;
                        double kp = m.yesAsk > 0 && m.yesAsk < 1 ? m.yesAsk : m.last;
                        if (kp <= 0) continue;
                        found++;
                        b.append(team).append(" (").append(g.title()).append("): BetMGM ").append(am(o.betmgm.price)).append(" = ").append(pct(mgm))
                                .append(Double.isNaN(fair) ? "" : ", fair " + pct(fair)).append("  |  Kalshi ").append(m.ticker).append(" YES ")
                                .append(KalshiClient.cents(kp)).append("\u00A2 = ").append(pct(kp));
                        double edge = kalshiEdge(Double.isNaN(fair) ? mgm : fair, kp);
                        b.append(String.format(Locale.US, "  edge %+.1f pts", edge * 100)).append(edge > 0.02 ? "  << Kalshi cheaper" : "").append('\n');
                        if (found >= 25) break;
                    }
                } catch (Exception e) { b.append("Kalshi lookup failed: ").append(e.getMessage()).append('\n'); break; }
                if (found >= 25) break;
            }
            if (found >= 25) break;
        }
        if (found == 0) b.append("No matching Kalshi markets found for these games right now.");
        return b.toString();
    }

    // ------------------------------------------------------------------ watch alerts

    static JSONArray alerts(Context c) { try { return new JSONArray(SecureStore.get(c).getString(K_ALERTS, "[]")); } catch (Exception e) { return new JSONArray(); } }
    static void saveAlerts(Context c, JSONArray a) { SecureStore.get(c).edit().putString(K_ALERTS, a.toString()).apply(); }

    static String alertsText(Context c) {
        JSONArray a = alerts(c);
        if (a.length() == 0) return "No watch alerts saved.";
        StringBuilder b = new StringBuilder("WATCH ALERTS\n");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            b.append(i + 1).append(". ").append(o.optString("sport")).append(" - ").append(o.optString("team")).append(": alert when BetMGM ")
                    .append(o.optString("market", "moneyline")).append(" is ").append(am(o.optDouble("threshold"))).append(" or better\n");
        }
        return b.toString();
    }

    /** "Better" for the bettor = higher decimal payout. */
    static boolean meets(double price, double threshold) { return decimal(price) >= decimal(threshold) - 1e-9; }

    static String checkAlerts(Context c, Fetch f, String sportLabel) {
        JSONArray a = alerts(c);
        StringBuilder b = new StringBuilder();
        int hits = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject al = a.optJSONObject(i);
            if (!al.optString("sport").equalsIgnoreCase(sportLabel)) continue;
            String team = al.optString("team").toLowerCase(Locale.ROOT);
            String market = al.optString("market", "h2h");
            for (Game g : f.games) for (Outcome o : g.outcomes) {
                if (o.betmgm == null || !o.market.equals(market)) continue;
                if (!o.name.toLowerCase(Locale.ROOT).contains(team) && !g.title().toLowerCase(Locale.ROOT).contains(team)) continue;
                if (meets(o.betmgm.price, al.optDouble("threshold"))) {
                    hits++;
                    String line = "ALERT: BetMGM " + marketName(o.market) + " " + o.name + " (" + g.title() + ") is " + am(o.betmgm.price) + ", at or better than your " + am(al.optDouble("threshold")) + ".";
                    b.append(line).append('\n');
                    logAlert(c, line);
                }
            }
        }
        if (hits == 0) b.append("No watch alerts triggered for ").append(sportLabel).append(".");
        return b.toString().trim();
    }

    static void logAlert(Context c, String line) {
        String stamp = new java.text.SimpleDateFormat("MMM d HH:mm", Locale.US).format(new java.util.Date());
        String old = SecureStore.get(c).getString(K_ALERT_LOG, "");
        SecureStore.get(c).edit().putString(K_ALERT_LOG, stamp + "  " + line + "\n" + old).apply();
    }

    static String alertLog(Context c) { String s = SecureStore.get(c).getString(K_ALERT_LOG, ""); return s.isEmpty() ? "No triggered alerts yet." : s; }
}
