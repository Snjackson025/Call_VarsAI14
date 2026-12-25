package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * v4.9.31: Kalshi Trading Bot engine. Demo (paper trading) by default; Production is live money.
 * Signs authenticated calls with the user's Kalshi API key (RSA-PSS or Ed25519). Keys live in the encrypted SecureStore.
 */
final class KalshiClient {
    private KalshiClient() {}

    static final String DEMO_READ = "https://external-api-read.demo.kalshi.co/trade-api/v2";
    static final String DEMO_TRADE = "https://external-api.demo.kalshi.co/trade-api/v2";
    static final String PROD_READ = "https://external-api-read.kalshi.com/trade-api/v2";
    static final String PROD_TRADE = "https://external-api.kalshi.com/trade-api/v2";

    static final String K_KEY_ID = "kalshi_key_id";
    static final String K_PEM = "kalshi_private_key_pem";
    static final String K_ENV = "kalshi_env";            // "demo" (default) or "prod"
    static final String K_RULES = "kalshi_bot_rules";
    static final String K_LOG = "kalshi_bot_log";
    static final String K_KILL = "kalshi_bot_kill";
    static final String K_MAX_TRADE = "kalshi_max_trade_usd";
    static final String K_MAX_DAY = "kalshi_max_day_usd";
    static final String K_COOLDOWN = "kalshi_cooldown_sec";
    static final String K_INTERVAL = "kalshi_interval_sec";
    static final String K_SPENT = "kalshi_spent_";       // + yyyy-MM-dd
    static final String K_LAST_ORDER = "kalshi_last_order_ms";

    static SharedPreferences prefs(Context c) { return SecureStore.get(c); }

    static boolean isProd(Context c) { return "prod".equals(prefs(c).getString(K_ENV, "demo")); }
    static void setEnv(Context c, boolean prod) { prefs(c).edit().putString(K_ENV, prod ? "prod" : "demo").apply(); }
    static String envName(boolean prod) { return prod ? "PRODUCTION (LIVE MONEY)" : "DEMO (Paper Trading)"; }

    /** Reads (GET) use the read host; writes (POST/PUT/DELETE) use the trading host. */
    static String base(boolean prod, String method) {
        boolean read = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
        if (prod) return read ? PROD_READ : PROD_TRADE;
        return read ? DEMO_READ : DEMO_TRADE;
    }

    static String keyId(Context c) { return prefs(c).getString(K_KEY_ID, "").trim(); }
    static String pem(Context c) { return prefs(c).getString(K_PEM, "").trim(); }
    static boolean hasKeys(Context c) { return !keyId(c).isEmpty() && !pem(c).isEmpty(); }

    static final class Resp { int code; String body = ""; String error; boolean ok() { return code >= 200 && code < 300; } }

    static Resp call(Context c, String method, String path, String jsonBody, boolean auth) {
        Resp r = new Resp();
        try {
            boolean prod = isProd(c);
            String url = base(prod, method) + (path.startsWith("/") ? path : "/" + path);
            HttpURLConnection h = Net.open(url);
            h.setRequestMethod(method.toUpperCase(Locale.ROOT));
            h.setConnectTimeout(15000); h.setReadTimeout(25000);
            h.setRequestProperty("Accept", "application/json");
            h.setRequestProperty("User-Agent", "CallVarsAI214");
            if (auth) {
                if (!hasKeys(c)) { r.error = "Add your Kalshi Key ID and Kalshi Private Key (PEM) in My Keys & Health first."; r.code = 0; return r; }
                String ts = String.valueOf(System.currentTimeMillis());
                KalshiSigner.LoadedKey k = KalshiSigner.load(pem(c));
                String sig = KalshiSigner.sign(k, KalshiSigner.preSign(ts, method, path));
                h.setRequestProperty("KALSHI-ACCESS-KEY", keyId(c));
                h.setRequestProperty("KALSHI-ACCESS-TIMESTAMP", ts);
                h.setRequestProperty("KALSHI-ACCESS-SIGNATURE", sig);
            }
            if (jsonBody != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = h.getOutputStream()) { o.write(jsonBody.getBytes(StandardCharsets.UTF_8)); }
            }
            r.code = h.getResponseCode();
            InputStream in = r.code >= 400 ? h.getErrorStream() : h.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while (in != null && (n = in.read(buf)) > 0) b.write(buf, 0, n);
            r.body = b.toString("UTF-8");
            h.disconnect();
        } catch (Exception e) {
            r.code = 0;
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        return r;
    }

    static String describe(Resp r) {
        if (r.error != null) return "Request failed: " + r.error;
        String msg = r.body;
        try {
            JSONObject j = new JSONObject(r.body);
            JSONObject e = j.optJSONObject("error");
            if (e != null) msg = e.optString("code", "") + " " + e.optString("message", "");
            else if (j.has("message")) msg = j.optString("message");
        } catch (Exception ignored) { }
        if (msg.length() > 400) msg = msg.substring(0, 400) + "...";
        String hint = "";
        if (r.code == 401) hint = " (Kalshi rejected the signature: check the Key ID and private key, and that the key belongs to this environment - Demo keys only work on Demo.)";
        if (r.code == 403) hint = " (Forbidden: the key may lack trade permission, or Kalshi blocked this network.)";
        return "HTTP " + r.code + ": " + msg.trim() + hint;
    }

    // ------------------------------------------------------------------ markets (public)

    static final class Market {
        String ticker, title, sub, status;
        double yesBid, yesAsk, noBid, noAsk, last, volume;
    }

    static double dollars(JSONObject m, String dollarsKey, String centsKey) {
        if (m.has(dollarsKey) && !m.isNull(dollarsKey)) {
            try { return Double.parseDouble(m.optString(dollarsKey, "0")); } catch (Exception ignored) { }
        }
        if (m.has(centsKey) && !m.isNull(centsKey)) return m.optDouble(centsKey, 0) / 100.0;
        return 0;
    }

    static Market parseMarket(JSONObject m) {
        Market k = new Market();
        k.ticker = m.optString("ticker");
        k.title = m.optString("title");
        k.sub = m.optString("yes_sub_title", "");
        k.status = m.optString("status");
        k.yesBid = dollars(m, "yes_bid_dollars", "yes_bid");
        k.yesAsk = dollars(m, "yes_ask_dollars", "yes_ask");
        k.noBid = dollars(m, "no_bid_dollars", "no_bid");
        k.noAsk = dollars(m, "no_ask_dollars", "no_ask");
        k.last = dollars(m, "last_price_dollars", "last_price");
        try { k.volume = m.has("volume_fp") ? Double.parseDouble(m.optString("volume_fp", "0")) : m.optDouble("volume", 0); } catch (Exception ignored) { }
        return k;
    }

    static int cents(double dollars) { return (int) Math.round(dollars * 100); }

    static String marketLine(Market m) {
        String t = m.title;
        if (!m.sub.isEmpty() && !t.contains(m.sub)) t += " - " + m.sub;
        return m.ticker + "\n" + t + "\nYES bid " + cents(m.yesBid) + "\u00A2 / ask " + cents(m.yesAsk) + "\u00A2   NO bid " + cents(m.noBid) + "\u00A2 / ask " + cents(m.noAsk)
                + "\u00A2\nLast " + cents(m.last) + "\u00A2   Volume " + String.format(Locale.US, "%,.0f", m.volume);
    }

    /** Public open markets. Uses mve_filter=exclude so combo markets don't bury real markets. */
    static List<Market> markets(Context c, String search, int limit) throws Exception {
        String q = "/markets?status=open&mve_filter=exclude&limit=" + Math.max(1, Math.min(limit, 200));
        Resp r = call(c, "GET", q, null, false);
        if (!r.ok()) throw new Exception(describe(r));
        JSONArray arr = new JSONObject(r.body).optJSONArray("markets");
        List<Market> out = new ArrayList<>();
        String s = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (arr != null) for (int i = 0; i < arr.length(); i++) {
            Market m = parseMarket(arr.getJSONObject(i));
            if (s.isEmpty() || (m.ticker + " " + m.title + " " + m.sub).toLowerCase(Locale.ROOT).contains(s)) out.add(m);
        }
        // If a search found nothing in the first page, look through events (titles + nested markets).
        if (!s.isEmpty() && out.isEmpty()) {
            Resp e = call(c, "GET", "/events?status=open&with_nested_markets=true&limit=200", null, false);
            if (e.ok()) {
                JSONArray evs = new JSONObject(e.body).optJSONArray("events");
                if (evs != null) for (int i = 0; i < evs.length(); i++) {
                    JSONObject ev = evs.getJSONObject(i);
                    String et = (ev.optString("title") + " " + ev.optString("event_ticker") + " " + ev.optString("category")).toLowerCase(Locale.ROOT);
                    JSONArray ms = ev.optJSONArray("markets");
                    if (ms == null) continue;
                    for (int j = 0; j < ms.length(); j++) {
                        Market m = parseMarket(ms.getJSONObject(j));
                        if (m.title.isEmpty()) m.title = ev.optString("title");
                        if (et.contains(s) || (m.ticker + " " + m.title + " " + m.sub).toLowerCase(Locale.ROOT).contains(s)) out.add(m);
                    }
                }
            }
        }
        return out;
    }

    static Market market(Context c, String ticker) throws Exception {
        Resp r = call(c, "GET", "/markets/" + ticker.trim(), null, false);
        if (!r.ok()) throw new Exception(describe(r));
        return parseMarket(new JSONObject(r.body).getJSONObject("market"));
    }

    static String orderbook(Context c, String ticker) throws Exception {
        Resp r = call(c, "GET", "/markets/" + ticker.trim() + "/orderbook", null, false);
        if (!r.ok()) throw new Exception(describe(r));
        JSONObject j = new JSONObject(r.body);
        JSONObject ob = j.optJSONObject("orderbook_fp");
        boolean fp = ob != null;
        if (ob == null) ob = j.optJSONObject("orderbook");
        StringBuilder b = new StringBuilder("ORDER BOOK " + ticker.trim() + "\n");
        if (ob == null) return b.append(r.body).toString();
        for (String side : new String[]{"yes", "no"}) {
            JSONArray a = ob.optJSONArray(fp ? side + "_dollars" : side);
            b.append(side.toUpperCase(Locale.ROOT)).append(" bids (price x contracts):\n");
            if (a == null || a.length() == 0) { b.append("  none\n"); continue; }
            for (int i = a.length() - 1; i >= 0 && i >= a.length() - 10; i--) {
                JSONArray row = a.getJSONArray(i);
                double p = fp ? Double.parseDouble(row.getString(0)) : row.getDouble(0) / 100.0;
                b.append("  ").append(cents(p)).append("\u00A2 x ").append(row.optString(1)).append('\n');
            }
        }
        b.append("(A YES bid at X is the same as a NO ask at 100-X.)");
        return b.toString();
    }

    // ------------------------------------------------------------------ portfolio (authenticated)

    static String balance(Context c) throws Exception {
        Resp r = call(c, "GET", "/portfolio/balance", null, true);
        if (!r.ok()) throw new Exception(describe(r));
        JSONObject j = new JSONObject(r.body);
        double bal = j.has("balance_dollars") ? Double.parseDouble(j.optString("balance_dollars", "0")) : j.optDouble("balance", 0) / 100.0;
        double pv = j.has("portfolio_value") ? j.optDouble("portfolio_value", 0) / 100.0 : 0;
        return String.format(Locale.US, "%s\nCash balance: $%.2f\nPositions value: $%.2f", envName(isProd(c)), bal, pv);
    }

    static String positions(Context c) throws Exception {
        Resp r = call(c, "GET", "/portfolio/positions?limit=100&count_filter=position", null, true);
        if (!r.ok()) throw new Exception(describe(r));
        JSONArray a = new JSONObject(r.body).optJSONArray("market_positions");
        if (a == null || a.length() == 0) return "No open positions.";
        StringBuilder b = new StringBuilder("POSITIONS (" + a.length() + ")\n");
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.getJSONObject(i);
            String pos = p.has("position_fp") ? p.optString("position_fp") : String.valueOf(p.optDouble("position", 0));
            String exp = p.has("market_exposure_dollars") ? "$" + p.optString("market_exposure_dollars") : String.format(Locale.US, "$%.2f", p.optDouble("market_exposure", 0) / 100.0);
            b.append(p.optString("ticker")).append("  contracts ").append(pos).append("  exposure ").append(exp);
            if (p.has("realized_pnl_dollars")) b.append("  realized P&L $").append(p.optString("realized_pnl_dollars"));
            b.append('\n');
        }
        return b.toString();
    }

    static final class Order { String id, ticker, side, action, status, price, remaining; }

    static List<Order> orders(Context c, String status) throws Exception {
        Resp r = call(c, "GET", "/portfolio/orders?limit=100" + (status == null ? "" : "&status=" + status), null, true);
        if (!r.ok()) throw new Exception(describe(r));
        JSONArray a = new JSONObject(r.body).optJSONArray("orders");
        List<Order> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Order x = new Order();
            x.id = o.optString("order_id");
            x.ticker = o.optString("ticker");
            x.side = o.optString("outcome_side", o.optString("side"));
            x.action = o.optString("action", "");
            if (o.has("book_side")) x.action = "bid".equals(o.optString("book_side")) ? "buy" : "sell";
            x.status = o.optString("status");
            x.price = o.optString("yes_price_dollars", o.has("yes_price") ? String.valueOf(o.optInt("yes_price") / 100.0) : "");
            x.remaining = o.optString("remaining_count_fp", String.valueOf(o.optDouble("remaining_count", 0)));
            out.add(x);
        }
        return out;
    }

    static String ordersText(Context c) throws Exception {
        List<Order> os = orders(c, "resting");
        if (os.isEmpty()) return "No open (resting) orders.";
        StringBuilder b = new StringBuilder("OPEN ORDERS (" + os.size() + ")\n");
        for (Order o : os) b.append(o.ticker).append("  ").append(o.action).append(' ').append(o.side.toUpperCase(Locale.ROOT))
                .append("  YES price $").append(o.price).append("  remaining ").append(o.remaining).append("\n  id ").append(o.id).append('\n');
        return b.toString();
    }

    static String cancel(Context c, String orderId) throws Exception {
        Resp r = call(c, "DELETE", "/portfolio/events/orders/" + orderId.trim(), null, true);
        if (r.code == 404 || r.code == 410) {
            Resp legacy = call(c, "DELETE", "/portfolio/orders/" + orderId.trim(), null, true);
            if (legacy.ok()) return "Cancelled order " + orderId.trim() + ".";
        }
        if (!r.ok()) throw new Exception(describe(r));
        return "Cancelled order " + orderId.trim() + ". " + r.body;
    }

    // ------------------------------------------------------------------ order ticket

    /** Cost of a limit order in dollars. Buying costs price x count; selling YES/NO risks nothing new beyond the held contracts. */
    static double orderCost(String action, int priceCents, double count) { return priceCents / 100.0 * count; }

    static String costText(String action, String side, int priceCents, double count) {
        double cost = orderCost(action, priceCents, count);
        double payout = count * 1.0;
        String verb = action.equals("buy") ? "buy" : "sell";
        return String.format(Locale.US, "%s %s %s contracts at %d\u00A2 = $%.2f. %s", verb.toUpperCase(Locale.ROOT), trimNum(count), side.toUpperCase(Locale.ROOT),
                priceCents, cost, action.equals("buy") ? String.format(Locale.US, "Max payout if %s wins: $%.2f (profit up to $%.2f).", side.toUpperCase(Locale.ROOT), payout, payout - cost)
                        : String.format(Locale.US, "You receive about $%.2f if it fills.", cost));
    }

    static String trimNum(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    /**
     * Places a limit order. Kalshi's legacy POST /portfolio/orders was removed (HTTP 410), so this uses the current
     * V2 endpoint POST /portfolio/events/orders, quoted from the YES side: bid = buy YES, ask = sell YES.
     * Buy NO at p = sell YES at 1-p; sell NO at p = buy YES at 1-p.
     */
    static JSONObject orderBody(String ticker, String action, String side, int priceCents, double count) throws Exception {
        boolean buy = "buy".equalsIgnoreCase(action);
        boolean yes = "yes".equalsIgnoreCase(side);
        boolean bid = buy == yes;                       // buy YES or sell NO -> bid
        int yesCents = yes ? priceCents : 100 - priceCents;
        JSONObject b = new JSONObject();
        b.put("ticker", ticker.trim());
        b.put("client_order_id", "cv-" + UUID.randomUUID());
        b.put("side", bid ? "bid" : "ask");
        b.put("count", String.format(Locale.US, "%.2f", count));
        b.put("price", String.format(Locale.US, "%.4f", yesCents / 100.0));
        b.put("time_in_force", "good_till_canceled");
        b.put("self_trade_prevention_type", "taker_at_cross");
        return b;
    }

    static String placeOrder(Context c, String ticker, String action, String side, int priceCents, double count) throws Exception {
        if (ticker == null || ticker.trim().isEmpty()) throw new Exception("Enter a market ticker.");
        if (priceCents < 1 || priceCents > 99) throw new Exception("Limit price must be between 1 and 99 cents.");
        if (count <= 0) throw new Exception("Contract count must be more than 0.");
        JSONObject body = orderBody(ticker, action, side, priceCents, count);
        Resp r = call(c, "POST", "/portfolio/events/orders", body.toString(), true);
        if (r.code == 404 || r.code == 405) {
            // Older deployments may still accept the legacy endpoint.
            JSONObject legacy = new JSONObject();
            legacy.put("ticker", ticker.trim()); legacy.put("action", action); legacy.put("side", side); legacy.put("count", (int) count);
            legacy.put("type", "limit"); legacy.put(side.equalsIgnoreCase("yes") ? "yes_price" : "no_price", priceCents);
            legacy.put("client_order_id", "cv-" + UUID.randomUUID());
            Resp l = call(c, "POST", "/portfolio/orders", legacy.toString(), true);
            if (l.ok()) r = l;
        }
        if (!r.ok()) throw new Exception(describe(r));
        String id = "";
        try { JSONObject j = new JSONObject(r.body); id = j.optString("order_id", j.optJSONObject("order") != null ? j.getJSONObject("order").optString("order_id") : ""); } catch (Exception ignored) { }
        return envName(isProd(c)) + ": order accepted" + (id.isEmpty() ? "" : " (id " + id + ")") + ". " + costText(action, side, priceCents, count);
    }

    // ------------------------------------------------------------------ bot rules & guardrails

    static final class Rule {
        String id = UUID.randomUUID().toString().substring(0, 8);
        String ticker = "";
        String type = "buy_yes_below";   // buy_yes_below | buy_no_below | take_profit_yes | stop_loss_yes
        int cents = 50;
        double count = 1;
        boolean enabled = true;
        boolean done = false;
        JSONObject toJson() throws Exception {
            return new JSONObject().put("id", id).put("ticker", ticker).put("type", type).put("cents", cents).put("count", count).put("enabled", enabled).put("done", done);
        }
        static Rule from(JSONObject o) {
            Rule r = new Rule();
            r.id = o.optString("id", r.id); r.ticker = o.optString("ticker"); r.type = o.optString("type", "buy_yes_below");
            r.cents = o.optInt("cents", 50); r.count = o.optDouble("count", 1); r.enabled = o.optBoolean("enabled", true); r.done = o.optBoolean("done", false);
            return r;
        }
        String describe() {
            String c = count == Math.rint(count) ? String.valueOf((long) count) : String.valueOf(count);
            switch (type) {
                case "buy_no_below": return "If " + ticker + " NO ask <= " + cents + "\u00A2, buy " + c + " NO contracts";
                case "take_profit_yes": return "Take-profit sell when " + ticker + " YES bid >= " + cents + "\u00A2 (" + c + " contracts)";
                case "stop_loss_yes": return "Stop-loss sell when " + ticker + " YES bid <= " + cents + "\u00A2 (" + c + " contracts)";
                default: return "If " + ticker + " YES ask <= " + cents + "\u00A2, buy " + c + " YES contracts";
            }
        }
    }

    static List<Rule> rules(Context c) {
        List<Rule> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(K_RULES, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Rule.from(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    static void saveRules(Context c, List<Rule> rules) {
        JSONArray a = new JSONArray();
        try { for (Rule r : rules) a.put(r.toJson()); } catch (Exception ignored) { }
        prefs(c).edit().putString(K_RULES, a.toString()).apply();
    }

    static double maxTrade(Context c) { return Double.longBitsToDouble(prefs(c).getLong(K_MAX_TRADE, Double.doubleToLongBits(5.0))); }
    static double maxDay(Context c) { return Double.longBitsToDouble(prefs(c).getLong(K_MAX_DAY, Double.doubleToLongBits(25.0))); }
    static int cooldownSec(Context c) { return prefs(c).getInt(K_COOLDOWN, 30); }
    static int intervalSec(Context c) { return prefs(c).getInt(K_INTERVAL, 60); }
    static boolean killed(Context c) { return prefs(c).getBoolean(K_KILL, false); }
    static void setKilled(Context c, boolean k) { prefs(c).edit().putBoolean(K_KILL, k).apply(); }

    static String today() { return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date()); }
    static double spentToday(Context c) { return Double.longBitsToDouble(prefs(c).getLong(K_SPENT + today(), Double.doubleToLongBits(0))); }
    static void addSpent(Context c, double usd) { prefs(c).edit().putLong(K_SPENT + today(), Double.doubleToLongBits(spentToday(c) + usd)).apply(); }

    /** Returns null if allowed, otherwise the reason the order is blocked. */
    static String guard(boolean killed, double costUsd, double maxTradeUsd, double spentTodayUsd, double maxDayUsd, long lastOrderMs, long nowMs, int cooldownSec) {
        if (killed) return "KILL SWITCH is ON - no orders are sent.";
        if (costUsd > maxTradeUsd + 1e-9) return String.format(Locale.US, "Blocked: $%.2f is over the max spend per trade ($%.2f).", costUsd, maxTradeUsd);
        if (spentTodayUsd + costUsd > maxDayUsd + 1e-9) return String.format(Locale.US, "Blocked: daily spend cap reached ($%.2f spent today + $%.2f > $%.2f).", spentTodayUsd, costUsd, maxDayUsd);
        if (lastOrderMs > 0 && nowMs - lastOrderMs < cooldownSec * 1000L) return "Waiting: cooldown, " + ((cooldownSec * 1000L - (nowMs - lastOrderMs) + 999) / 1000) + "s left.";
        return null;
    }

    /** Does the rule trigger at the current market prices? */
    static boolean triggers(Rule r, Market m) {
        switch (r.type) {
            case "buy_no_below": return m.noAsk > 0 && cents(m.noAsk) <= r.cents;
            case "take_profit_yes": return m.yesBid > 0 && cents(m.yesBid) >= r.cents;
            case "stop_loss_yes": return m.yesBid > 0 && cents(m.yesBid) <= r.cents;
            default: return m.yesAsk > 0 && m.yesAsk < 0.9999 && cents(m.yesAsk) <= r.cents;
        }
    }

    static String[] orderFor(Rule r) {
        switch (r.type) {
            case "buy_no_below": return new String[]{"buy", "no"};
            case "take_profit_yes": case "stop_loss_yes": return new String[]{"sell", "yes"};
            default: return new String[]{"buy", "yes"};
        }
    }

    static synchronized void log(Context c, String line) {
        String stamp = new java.text.SimpleDateFormat("MMM d HH:mm:ss", Locale.US).format(new java.util.Date());
        String old = prefs(c).getString(K_LOG, "");
        String all = stamp + "  " + line + "\n" + old;
        String[] lines = all.split("\n");
        if (lines.length > 200) { StringBuilder b = new StringBuilder(); for (int i = 0; i < 200; i++) b.append(lines[i]).append('\n'); all = b.toString(); }
        prefs(c).edit().putString(K_LOG, all).apply();
    }

    static String logText(Context c) { String s = prefs(c).getString(K_LOG, ""); return s.isEmpty() ? "No bot activity yet." : s; }

    /** One pass over all enabled rules. Returns a summary. */
    static String runBotOnce(Context c) {
        List<Rule> rules = rules(c);
        String env = isProd(c) ? "LIVE" : "DEMO";
        if (killed(c)) { log(c, "[" + env + "] Kill switch is ON. Bot check skipped."); return "Kill switch is ON."; }
        if (!hasKeys(c)) { log(c, "[" + env + "] No Kalshi keys saved. Bot check skipped."); return "No Kalshi keys saved."; }
        int checked = 0, placed = 0;
        for (Rule r : rules) {
            if (!r.enabled || r.done) continue;
            checked++;
            try {
                Market m = market(c, r.ticker);
                boolean hit = triggers(r, m);
                log(c, "[" + env + "] Check " + r.ticker + ": YES bid " + cents(m.yesBid) + "c ask " + cents(m.yesAsk) + "c, NO ask " + cents(m.noAsk) + "c -> " + (hit ? "RULE MET" : "not met") + " (" + r.describe() + ")");
                if (!hit) continue;
                String[] ao = orderFor(r);
                double cost = orderCost(ao[0], r.cents, r.count);
                String why = guard(killed(c), ao[0].equals("buy") ? cost : 0, maxTrade(c), spentToday(c), maxDay(c), prefs(c).getLong(K_LAST_ORDER, 0), System.currentTimeMillis(), cooldownSec(c));
                if (why != null) { log(c, "[" + env + "] " + why); continue; }
                String res = placeOrder(c, r.ticker, ao[0], ao[1], r.cents, r.count);
                placed++;
                prefs(c).edit().putLong(K_LAST_ORDER, System.currentTimeMillis()).apply();
                if (ao[0].equals("buy")) addSpent(c, cost);
                r.done = true;
                log(c, "[" + env + "] ORDER SENT: " + res);
            } catch (Exception e) {
                log(c, "[" + env + "] Error on " + r.ticker + ": " + e.getMessage());
            }
        }
        saveRules(c, rules);
        return "Checked " + checked + " rules, sent " + placed + " orders.";
    }
}
