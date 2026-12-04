package com.snjackson.callvars;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 4.0 agent modules: store management, product research, order management, customer service, marketing, financial
 * monitoring, inventory and suppliers. Pure logic over {@link StoreConnector}, so it runs the same on the Practice store,
 * a real store, in the daily cycle (no screen) and from voice.
 */
final class StoreAgent {
    private StoreAgent() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("callvars", Context.MODE_PRIVATE); }

    static String activeId(Context c) {
        String id = prefs(c).getString("store_active", StorePlatforms.PRACTICE);
        return StorePlatforms.configured(c, id) ? id : StorePlatforms.PRACTICE;
    }

    static StoreConnector active(Context c) { return StorePlatforms.create(c, activeId(c)); }

    static void setActive(Context c, String id) { prefs(c).edit().putString("store_active", id).apply(); }

    static String banner(StoreConnector s) { return s.practice() ? "\uD83E\uDDEA " + PracticeStore.LABEL : "\uD83D\uDFE2 Live store: " + s.name() + " (real customers and money)"; }

    // ---------- AI (the app's own AI service from Settings) ----------

    static AiClient ai(Context c) {
        SharedPreferences p = prefs(c);
        AiClient a = new AiClient();
        a.key = p.getString("key", "");
        a.chatUrl = p.getString("url", "https://api.openai.com/v1/chat/completions");
        a.model = p.getString("model", "gpt-4o-mini");
        return a;
    }

    static boolean aiReady(Context c) { return ai(c).configured(); }

    static String complete(Context c, String system, String user) throws Exception {
        AiClient a = ai(c);
        if (!a.configured()) throw new Exception("No AI key yet: add one in Settings, AI service.");
        return a.complete(system, user);
    }

    /** Live web research through OpenAI's web search tool when the AI service is OpenAI; otherwise the model alone, labeled so. */
    static String research(Context c, String question) throws Exception {
        AiClient a = ai(c);
        if (!a.configured()) throw new Exception("Product research needs the AI key in Settings, AI service.");
        String sys = "You are a product research analyst for a small online store owner. Be concrete: demand signals, typical retail prices, "
                + "typical wholesale/supplier cost ranges, competition, seasonality, risks (returns, IP, safety rules), and 3 product angles. "
                + "Use short sections. Name your sources with links when you have them. Never invent numbers; say when something is an estimate.";
        if (a.chatUrl.contains("api.openai.com")) {
            for (String tool : new String[]{"web_search", "web_search_preview"}) {
                try {
                    JSONObject body = new JSONObject().put("model", a.model).put("instructions", sys).put("input", question)
                            .put("tools", new JSONArray().put(new JSONObject().put("type", tool)));
                    JSONObject r = StoreHttp.json("POST", "https://api.openai.com/v1/responses", StoreHttp.h("Authorization", "Bearer " + a.key), body).obj();
                    StringBuilder sb = new StringBuilder();
                    JSONArray out = r.optJSONArray("output");
                    if (out != null) for (int i = 0; i < out.length(); i++) {
                        JSONObject o = out.getJSONObject(i);
                        if (!"message".equals(o.optString("type"))) continue;
                        JSONArray content = o.optJSONArray("content");
                        if (content != null) for (int k = 0; k < content.length(); k++)
                            if ("output_text".equals(content.getJSONObject(k).optString("type"))) sb.append(content.getJSONObject(k).optString("text"));
                    }
                    if (sb.length() > 0) return "\uD83C\uDF10 Live web research\n\n" + sb;
                } catch (Exception ignored) { }
            }
        }
        return "\u26A0\uFE0F No live web search with this AI service; this is the model's own knowledge and may be out of date.\n\n"
                + a.complete(sys, question);
    }

    // ---------- Snapshot ----------

    static final class Snapshot {
        StoreConnector store;
        List<StoreModels.Product> products = new ArrayList<>();
        List<StoreModels.Order> orders = new ArrayList<>();
        List<StoreModels.Message> messages = new ArrayList<>();
        Map<String, Integer> sold30 = new HashMap<>();       // product key -> units in 30 days
        final List<String> errors = new ArrayList<>();
        String messagesNote = "";

        int sold(StoreModels.Product p) {
            Integer a = sold30.get(key(p.id)), b = sold30.get(key(p.sku)), t = sold30.get(key(p.title));
            return Math.max(a == null ? 0 : a, Math.max(b == null ? 0 : b, t == null ? 0 : t));
        }
    }

    static String key(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    static Snapshot snapshot(Context c, StoreConnector s, int days) {
        Snapshot n = new Snapshot();
        n.store = s;
        try { n.products = s.listProducts(250); } catch (Exception e) { n.errors.add("Products: " + e.getMessage()); }
        try { n.orders = s.listOrders(Math.max(days, 31), 250); } catch (Exception e) { n.errors.add("Orders: " + e.getMessage()); }
        try { n.messages = s.listMessages(50); }
        catch (StoreModels.Unsupported u) { n.messagesNote = u.getMessage(); }
        catch (Exception e) { n.errors.add("Messages: " + e.getMessage()); }
        long since = System.currentTimeMillis() - 30 * 86400000L;
        for (StoreModels.Order o : n.orders) {
            if (o.created < since || o.canceled) continue;
            for (StoreModels.LineItem it : o.items) {
                for (String k : new String[]{it.productId, it.sku, it.title}) {
                    if (k == null || k.isEmpty()) continue;
                    n.sold30.merge(key(k), it.qty, Integer::sum);
                }
            }
        }
        for (StoreModels.Product p : n.products) if (p.cost <= 0) p.cost = cost(c, s.id(), p);
        return n;
    }

    static StoreModels.Product findProduct(StoreConnector s, String idOrName) throws Exception {
        String k = key(idOrName);
        List<StoreModels.Product> all = s.listProducts(250);
        for (StoreModels.Product p : all) if (key(p.id).equals(k) || key(p.sku).equals(k)) return p;
        for (StoreModels.Product p : all) if (key(p.title).equals(k)) return p;
        for (StoreModels.Product p : all) if (key(p.title).contains(k) && !k.isEmpty()) return p;
        throw new Exception("No product \u201C" + idOrName + "\u201D in " + s.name() + ".");
    }

    // ---------- Costs and expenses (owner-entered, any store) ----------

    static double cost(Context c, String store, StoreModels.Product p) {
        Cursor q = StoreDb.get(c).getReadableDatabase().rawQuery("SELECT cost FROM costs WHERE store=? AND sku=?", new String[]{store, key(p.sku.isEmpty() ? p.id : p.sku)});
        double v = q.moveToFirst() ? q.getDouble(0) : 0;
        q.close();
        return v;
    }

    static void setCost(Context c, String store, StoreModels.Product p, double cost) {
        ContentValues v = new ContentValues();
        v.put("store", store); v.put("sku", key(p.sku.isEmpty() ? p.id : p.sku)); v.put("cost", cost);
        StoreDb.get(c).getWritableDatabase().insertWithOnConflict("costs", null, v, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE);
    }

    static void addExpense(Context c, String store, String category, double amount, String note) {
        ContentValues v = new ContentValues();
        v.put("store", store); v.put("day", System.currentTimeMillis()); v.put("category", category); v.put("amount", amount); v.put("note", note);
        StoreDb.get(c).getWritableDatabase().insert("expenses", null, v);
    }

    static double expenses(Context c, String store, long from, long to) {
        Cursor q = StoreDb.get(c).getReadableDatabase().rawQuery("SELECT COALESCE(SUM(amount),0) FROM expenses WHERE (store=? OR store='all') AND day>=? AND day<?",
                new String[]{store, String.valueOf(from), String.valueOf(to)});
        q.moveToFirst();
        double v = q.getDouble(0);
        q.close();
        return v;
    }

    // ---------- Store management ----------

    static final class Finding {
        final StoreModels.Product product;
        final String problem;
        Finding(StoreModels.Product p, String problem) { this.product = p; this.problem = problem; }
    }

    static List<Finding> listingProblems(Snapshot n) {
        List<Finding> out = new ArrayList<>();
        long old = System.currentTimeMillis() - 90 * 86400000L;
        for (StoreModels.Product p : n.products) {
            if ("planned".equals(p.status)) continue;
            List<String> why = new ArrayList<>();
            if (p.description.trim().length() < 60) why.add("description is too short");
            if (p.images.isEmpty()) why.add("no photos");
            if (p.category.trim().isEmpty()) why.add("no category");
            if (p.updatedAt > 0 && p.updatedAt < old) why.add("not updated in over 90 days");
            int sold = n.sold(p);
            if (sold == 0 && p.stock > 0) why.add("no sales in 30 days with " + p.stock + " in stock");
            if (p.cost > 0 && p.price > 0 && (p.price - p.cost) / p.price < 0.25) why.add(String.format(Locale.US, "thin margin (%.0f%%)", (p.price - p.cost) / p.price * 100));
            if (!why.isEmpty()) out.add(new Finding(p, String.join(", ", why)));
        }
        return out;
    }

    /** A better description: the AI when available, else an honest template from what's known. */
    static String improveDescription(Context c, StoreModels.Product p) {
        try {
            if (aiReady(c)) return complete(c, "Write a clear, honest product description for an online store: 2 short paragraphs and 4 bullet "
                    + "points of key features. Only use facts given; don't invent specs, certifications or claims. Plain text, no markdown headings.",
                    "Product: " + p.title + "\nCategory: " + p.category + "\nCurrent description: " + p.description + "\nPrice: " + StoreModels.money(p.price)).trim();
        } catch (Exception ignored) { }
        return p.title + (p.category.isEmpty() ? "" : " for your " + p.category.toLowerCase(Locale.ROOT) + " needs") + ". "
                + (p.description.isEmpty() ? "" : p.description + " ")
                + "\n\n\u2022 Ships fast from our shop\n\u2022 Easy 30-day returns (edit to match your policy)\n\u2022 Questions? Message us any time";
    }

    /** Agent-side product change, under the autonomy rules. Returns what happened. */
    static String agentChange(Context c, StoreConnector s, StoreModels.Product p, StoreModels.ProductChange ch, String actor, String why) {
        List<String> out = new ArrayList<>();
        if (ch.price != null && StorePolicy.majorPrice(c, p.price, ch.price)) {
            try {
                long id = StorePolicy.queue(c, s.id(), StorePolicy.K_PRICE, p.title + ": " + StoreModels.money(p.price) + " \u2192 " + StoreModels.money(ch.price),
                        String.format(Locale.US, "Change of %+.1f%% (your limit for changing prices without asking is %.0f%%). %s",
                                (ch.price - p.price) / Math.max(0.01, p.price) * 100, StorePolicy.threshold(c), why == null ? "" : why),
                        new JSONObject().put("product_id", p.id.isEmpty() ? p.sku : p.id).put("price", ch.price));
                out.add("Price change needs your approval (#" + id + ")");
            } catch (Exception ignored) { }
            ch.price = null;
        }
        if (ch.stock != null) {
            try {
                long id = StorePolicy.queue(c, s.id(), StorePolicy.K_STOCK, p.title + ": stock " + p.stock + " \u2192 " + ch.stock,
                        why == null ? "Stock level change requested by the agent." : why, new JSONObject().put("product_id", p.id.isEmpty() ? p.sku : p.id).put("stock", ch.stock));
                out.add("Stock change needs your approval (#" + id + ")");
            } catch (Exception ignored) { }
            ch.stock = null;
        }
        if (!ch.empty()) out.add(StorePolicy.attempt(c, s, actor, "update listing", p.title, () -> s.updateProduct(p, ch)));
        return out.isEmpty() ? "Nothing to change." : String.join(" ", out);
    }

    // ---------- Product research math ----------

    static double[] platformFee(String platform) {
        switch (platform == null ? "" : platform) {
            case "shopify": case "square": case "woocommerce": case "wix": case "bigcommerce": return new double[]{2.9, 0.30};
            case "etsy": return new double[]{9.5, 0.45};      // 6.5% transaction + ~3% payment, 20c listing + 25c payment
            case "ebay": return new double[]{13.6, 0.40};
            case "amazon": case "walmart": return new double[]{15, 0};
            default: return new double[]{0, 0};
        }
    }

    static String margin(double price, double cost, double shipping, double feePct, double feeFixed, double adPerSale) {
        double fees = price * feePct / 100 + feeFixed;
        double profit = price - cost - shipping - fees - adPerSale;
        double marginPct = price > 0 ? profit / price * 100 : 0;
        double markup = cost > 0 ? (price - cost) / cost * 100 : 0;
        double beforeAds = price - cost - shipping - fees;
        double breakEvenRoas = beforeAds > 0 ? price / beforeAds : Double.POSITIVE_INFINITY;
        double minPrice30 = (cost + shipping + feeFixed + adPerSale) / Math.max(0.01, 1 - feePct / 100 - 0.30);
        return String.format(Locale.US, "Price %s \u2212 cost %s \u2212 shipping %s \u2212 platform fees %s \u2212 ads %s\n= profit %s per sale\n"
                        + "Margin %.1f%% \u00B7 markup %.0f%% \u00B7 break-even ad return (ROAS) %.2fx\nPrice for a 30%% margin: %s\n(Fee rates are estimates; check your platform's current fees.)",
                StoreModels.money(price), StoreModels.money(cost), StoreModels.money(shipping), StoreModels.money(fees), StoreModels.money(adPerSale),
                StoreModels.money(profit), marginPct, markup, breakEvenRoas, StoreModels.money(minPrice30));
    }

    /** Suppliers' prices for one product, cheapest landed cost first. */
    static String compareSuppliers(Context c, String product) {
        Cursor q = StoreDb.get(c).getReadableDatabase().rawQuery("SELECT s.name, sp.unit_cost, sp.ship_per_unit, sp.min_qty, s.lead_days FROM supplier_prices sp "
                + "JOIN suppliers s ON s.id=sp.supplier_id WHERE sp.product LIKE ? ORDER BY (sp.unit_cost+sp.ship_per_unit)", new String[]{"%" + product + "%"});
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (q.moveToNext()) {
            i++;
            sb.append(String.format(Locale.US, "%d. %s: %s + %s shipping = %s landed per unit, min %d, about %d days\n", i, q.getString(0),
                    StoreModels.money(q.getDouble(1)), StoreModels.money(q.getDouble(2)), StoreModels.money(q.getDouble(1) + q.getDouble(2)), q.getInt(3), q.getInt(4)));
        }
        q.close();
        return i == 0 ? "No supplier prices saved for \u201C" + product + "\u201D yet. Add them under Inventory & suppliers." : sb.toString().trim();
    }

    // ---------- Orders ----------

    static List<String> orderFlags(Context c, Snapshot n) {
        List<String> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        int lateDays = prefs(c).getInt("store_late_days", 3);
        double sum = 0;
        int cnt = 0;
        for (StoreModels.Order o : n.orders) if (!o.canceled) { sum += o.total; cnt++; }
        double avg = cnt == 0 ? 0 : sum / cnt;
        Map<String, Integer> recentByCustomer = new HashMap<>();
        for (StoreModels.Order o : n.orders) if (now - o.created < 3 * 3600000L && !o.customer.isEmpty()) recentByCustomer.merge(o.customer, 1, Integer::sum);
        Map<String, Integer> lifetime = new HashMap<>();
        for (StoreModels.Order o : n.orders) if (!o.customer.isEmpty()) lifetime.merge(o.customer, 1, Integer::sum);
        for (StoreModels.Order o : n.orders) {
            long age = now - o.created;
            if (o.canceled && age < 7 * 86400000L) out.add("Canceled: " + o.line());
            else if (StoreModels.FAILED.equals(o.payment)) out.add("Payment failed: " + o.line());
            else if (StoreModels.PENDING.equals(o.payment) && age > 2 * 86400000L) out.add("Payment still pending after " + age / 86400000L + " days: " + o.line());
            else if (StoreModels.PAID.equals(o.payment) && !o.shipped() && !"amazon_fulfills".equals(o.fulfillment) && age > lateDays * 86400000L)
                out.add("Delayed, not shipped after " + age / 86400000L + " days: " + o.line());
            if (!o.canceled && age < 7 * 86400000L) {
                Integer burst = recentByCustomer.get(o.customer);
                Integer life = lifetime.get(o.customer);
                if (avg > 0 && o.total > 3 * avg && life != null && life <= 3 && o.total > 100)
                    out.add(String.format(Locale.US, "Check before shipping (possible fraud): %s is %.1fx your average order from a new customer", o.line(), o.total / avg));
                else if (burst != null && burst >= 3) out.add("Check before shipping: " + burst + " orders from " + o.customer + " within 3 hours (" + o.line() + ")");
            }
        }
        return out;
    }

    static List<StoreModels.Order> pendingOrders(Snapshot n) {
        List<StoreModels.Order> out = new ArrayList<>();
        for (StoreModels.Order o : n.orders) if (!o.canceled && !o.shipped() && !"amazon_fulfills".equals(o.fulfillment)) out.add(o);
        return out;
    }

    // ---------- Customer service ----------

    private static final String[] SENSITIVE = {"refund", "chargeback", "dispute", "lawyer", "attorney", "legal", "sue ", "lawsuit", "scam", "fraud",
            "unauthorized", "didn't authorize", "did not authorize", "stolen", "broken", "damaged", "defect", "injur", "burn", "fire", "allerg", "unsafe",
            "angry", "terrible", "worst", "report you", "bbb", "cancel my order", "cancel the order", "return", "never arrived", "wrong item", "bulk", "wholesale", "discount"};
    private static final String[][] ROUTINE = {
            {"where is my order|when will it arrive|tracking|shipped yet|order status|hasn't arrived yet", "shipping status"},
            {"ship to|shipping to|international|how long does shipping|delivery time", "shipping question"},
            {"work with|compatible|fit|size|dimension|does it|is it|how do i use|instructions", "product question"},
            {"change address|change the address|update my address", "address change"},
            {"thank|love it|works great|awesome", "thanks"},
    };

    /** "sensitive: reason" or "routine: type". */
    static String classify(StoreModels.Message m) {
        String t = " " + key(m.subject + " " + m.body) + " ";
        for (String s : SENSITIVE) if (t.contains(s)) return "sensitive: mentions \u201C" + s.trim() + "\u201D";
        for (String[] r : ROUTINE) if (t.matches("(?s).*(" + r[0] + ").*")) return "routine: " + r[1];
        return "sensitive: not a routine question";
    }

    static String draftReply(Context c, StoreConnector s, StoreModels.Message m, String type) {
        String store = s.practice() ? "our shop" : s.name();
        String name = m.from == null || m.from.isEmpty() ? "there" : m.from.split(" ")[0];
        try {
            if (aiReady(c)) {
                String extra = "";
                if (!m.orderId.isEmpty()) {
                    try {
                        StoreModels.Order o = s.orderDetail(m.orderId);
                        extra = "\nOrder facts (only use these): payment " + o.payment + ", " + (o.canceled ? "canceled" : o.fulfillment)
                                + (o.tracking.isEmpty() ? ", no tracking yet" : ", tracking " + o.carrier + " " + o.tracking);
                    } catch (Exception ignored) { }
                }
                return complete(c, "You answer customer messages for a small online store. Be warm, brief (under 90 words), and only state facts "
                        + "you were given. Never promise refunds, discounts, delivery dates or anything that costs money. Sign as \u201CThe team\u201D.",
                        "Message type: " + type + "\nFrom: " + m.from + "\nSubject: " + m.subject + "\nMessage: " + m.body + extra).trim();
            }
        } catch (Exception ignored) { }
        String body;
        if (type.contains("shipping status")) {
            body = "Thanks for checking in! ";
            try {
                if (!m.orderId.isEmpty()) {
                    StoreModels.Order o = s.orderDetail(m.orderId);
                    body += o.tracking.isEmpty() ? "Your order is being prepared and we'll send tracking as soon as it ships."
                            : "Your order shipped with " + o.carrier + ", tracking number " + o.tracking + ".";
                } else body += "Could you send your order number? I'll look it up right away.";
            } catch (Exception e) { body += "Could you send your order number? I'll look it up right away."; }
        } else if (type.contains("shipping question")) body = "Thanks for asking! Shipping times and destinations are listed on our shipping page; tell me where you are and I'll confirm.";
        else if (type.contains("address")) body = "Happy to help. Please reply with the full new address and we'll update it if the order hasn't shipped yet.";
        else if (type.contains("thanks")) body = "Thank you so much, that made our day! Enjoy it.";
        else body = "Thanks for your question! Here's what we know: please see the product page details, and I'll follow up with anything else you need.";
        return "Hi " + name + ",\n\n" + body + "\n\nThe team at " + store;
    }

    // ---------- Marketing ----------

    static String marketing(Context c, String kind, StoreModels.Product p) {
        String k = key(kind);
        String what = p == null ? "the store's best products" : p.title + " (" + StoreModels.money(p.price) + "): " + p.description;
        try {
            if (aiReady(c)) {
                String sys;
                if (k.contains("email")) sys = "Write a short marketing email: subject line, preview text, 120-word body, one call to action. Honest claims only.";
                else if (k.contains("social")) sys = "Write 3 social posts (Instagram, TikTok caption, Facebook) with hashtags. Honest claims only.";
                else if (k.contains("script") || k.contains("video") || k.contains("capcut")) sys = "Write a 20-second vertical video ad script for CapCut: "
                        + "5 numbered shots, on-screen text for each, a voiceover line for each, and music mood. Honest claims only.";
                else sys = "Write ad copy: 3 headlines (under 40 characters), 2 primary texts (under 125 characters), and one call to action. Honest claims only.";
                return complete(c, sys, "Product: " + what).trim();
            }
        } catch (Exception ignored) { }
        String t = p == null ? "our shop" : p.title;
        if (k.contains("email")) return "Subject: " + t + " is here\nPreview: Made for everyday use\n\nHi there,\n\n" + t + " is ready to ship. "
                + (p == null ? "" : p.description + " ") + "\n\nShop now \u2192 [link]\n\n(Template: add your AI key in Settings for tailored copy.)";
        if (k.contains("social")) return "1) Meet " + t + ". #shopsmall #newarrival\n2) POV: you finally got " + t + " \u2728\n3) " + t + ", now in stock.";
        if (k.contains("script") || k.contains("video") || k.contains("capcut")) return "Shot 1: Close-up of " + t + ". Text: \u201CYou need this\u201D. VO: \u201CMeet " + t + ".\u201D\n"
                + "Shot 2: In use. Text: \u201CSo easy\u201D.\nShot 3: Key feature. Text: \u201C" + (p == null ? "" : StoreModels.money(p.price)) + "\u201D\n"
                + "Shot 4: Happy customer. Text: \u201CLoved by our customers\u201D.\nShot 5: Logo + \u201CShop now\u201D. Music: upbeat.";
        return "Headlines: \u201C" + t + "\u201D \u00B7 \u201CEveryday upgrade\u201D \u00B7 \u201CShop " + t + "\u201D\nText: Simple, useful, ready to ship.\nCTA: Shop now";
    }

    static List<String> discountIdeas(Snapshot n) {
        List<String> out = new ArrayList<>();
        for (StoreModels.Product p : n.products) {
            if ("planned".equals(p.status) || p.stock <= 0) continue;
            int sold = n.sold(p);
            double floor = p.cost > 0 ? p.cost * 1.25 : p.price * 0.7;
            if (sold == 0 && p.stock >= 5) {
                double sale = Math.max(floor, p.price * 0.85);
                out.add(String.format(Locale.US, "%s: no sales in 30 days, %d in stock. Try 15%% off (%s) for a week%s.", p.title, p.stock,
                        StoreModels.money(sale), sale > p.price * 0.85 + 0.01 ? ", but it would cut close to your cost" : ""));
            } else if (p.stock > 0 && sold > 0 && p.stock / (sold / 30.0) > 120) {
                out.add(String.format(Locale.US, "%s: over 4 months of stock at the current pace. A bundle or 10%% off (%s) would move it.", p.title,
                        StoreModels.money(Math.max(floor, p.price * 0.9))));
            }
        }
        if (out.isEmpty()) out.add("No discounts needed right now; nothing is overstocked or stalled.");
        return out;
    }

    /** Saves a draft (listing, ad, email, social, script) for publishing or sharing later. */
    static long saveDraft(Context c, String store, String kind, String productId, String title, String body, List<String> images) {
        ContentValues v = new ContentValues();
        v.put("store", store); v.put("kind", kind); v.put("product_id", productId); v.put("title", title); v.put("body", body);
        v.put("images", images == null ? "" : String.join("\n", images)); v.put("created", System.currentTimeMillis());
        return StoreDb.get(c).getWritableDatabase().insert("drafts", null, v);
    }

    static String[] latestDraft(Context c, String kindLike) {
        Cursor q = StoreDb.get(c).getReadableDatabase().rawQuery("SELECT id,kind,title,body,images FROM drafts WHERE kind LIKE ? ORDER BY id DESC LIMIT 1",
                new String[]{"%" + kindLike + "%"});
        String[] r = q.moveToFirst() ? new String[]{q.getString(0), q.getString(1), q.getString(2), q.getString(3), q.getString(4)} : null;
        q.close();
        return r;
    }

    // ---------- Finance ----------

    static final class Money {
        int orders;
        double revenue, cogs, fees, expenses, refunds;
        double profit() { return revenue - cogs - fees - expenses - refunds; }
        String text(String label) {
            return String.format(Locale.US, "%s: %d orders, sales %s, product costs %s, est. platform fees %s, expenses %s, refunds %s \u2192 est. profit %s",
                    label, orders, StoreModels.money(revenue), StoreModels.money(cogs), StoreModels.money(fees), StoreModels.money(expenses),
                    StoreModels.money(refunds), StoreModels.money(profit()));
        }
    }

    static Money money(Context c, Snapshot n, long from, long to) {
        Money m = new Money();
        Map<String, Double> costBy = new HashMap<>();
        for (StoreModels.Product p : n.products) if (p.cost > 0) { costBy.put(key(p.id), p.cost); costBy.put(key(p.sku), p.cost); costBy.put(key(p.title), p.cost); }
        double[] fee = platformFee(n.store.practice() ? "shopify" : n.store.id());
        for (StoreModels.Order o : n.orders) {
            if (o.created < from || o.created >= to || o.canceled || StoreModels.FAILED.equals(o.payment)) continue;
            m.orders++;
            m.revenue += o.total;
            m.fees += o.total * fee[0] / 100 + fee[1];
            if (StoreModels.REFUNDED.equals(o.payment)) m.refunds += o.total;
            for (StoreModels.LineItem it : o.items) {
                Double cst = costBy.get(key(it.productId));
                if (cst == null) cst = costBy.get(key(it.sku));
                if (cst == null) cst = costBy.get(key(it.title));
                if (cst != null) m.cogs += cst * it.qty;
            }
        }
        m.expenses = expenses(c, n.store.id(), from, to);
        return m;
    }

    static long startOfDay(int daysAgo) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        k.add(java.util.Calendar.DAY_OF_YEAR, -daysAgo);
        return k.getTimeInMillis();
    }

    static List<String> unusual(Context c, Snapshot n) {
        List<String> out = new ArrayList<>();
        Money today = money(c, n, startOfDay(0), System.currentTimeMillis() + 1);
        Money yesterday = money(c, n, startOfDay(1), startOfDay(0));
        Money last14 = money(c, n, startOfDay(15), startOfDay(1));
        double avg = last14.revenue / 14.0;
        if (avg > 0 && yesterday.revenue > 3 * avg) out.add(String.format(Locale.US, "Yesterday's sales (%s) were %.1fx your 2-week daily average.", StoreModels.money(yesterday.revenue), yesterday.revenue / avg));
        if (avg > 20 && yesterday.revenue == 0) out.add("No sales yesterday, though you average " + StoreModels.money(avg) + " a day. Check the store and listings are live.");
        int canceled = 0, failed = 0;
        for (StoreModels.Order o : n.orders) if (System.currentTimeMillis() - o.created < 7 * 86400000L) { if (o.canceled) canceled++; if (StoreModels.FAILED.equals(o.payment)) failed++; }
        if (canceled >= 3) out.add(canceled + " canceled orders this week.");
        if (failed >= 2) out.add(failed + " failed payments this week.");
        if (today.refunds > 0) out.add("Refunds today: " + StoreModels.money(today.refunds));
        return out;
    }

    // ---------- Inventory ----------

    static final class Restock {
        final StoreModels.Product p;
        final int qty;
        final double perDay;
        final String supplier;
        final double unit;
        Restock(StoreModels.Product p, int qty, double perDay, String supplier, double unit) { this.p = p; this.qty = qty; this.perDay = perDay; this.supplier = supplier; this.unit = unit; }
        String text() {
            return String.format(Locale.US, "%s: %d left, selling %.1f/day \u2192 reorder %d%s", p.title, p.stock, perDay, qty,
                    supplier.isEmpty() ? "" : " from " + supplier + " (about " + StoreModels.money(unit * qty) + ")");
        }
    }

    static List<Restock> restock(Context c, Snapshot n) {
        List<Restock> out = new ArrayList<>();
        int low = prefs(c).getInt("store_low_stock", 5), cover = prefs(c).getInt("store_cover_days", 30);
        for (StoreModels.Product p : n.products) {
            if (p.stock < 0 || "planned".equals(p.status)) continue;
            double perDay = n.sold(p) / 30.0;
            String[] best = bestSupplier(c, p.title);
            int lead = best == null ? 14 : Integer.parseInt(best[2]);
            double daysLeft = perDay > 0 ? p.stock / perDay : Double.POSITIVE_INFINITY;
            if (p.stock <= low && perDay > 0 || daysLeft < lead + 7) {
                int qty = (int) Math.ceil(perDay * (lead + cover)) - p.stock;
                if (best != null) qty = Math.max(qty, Integer.parseInt(best[3]));
                if (qty > 0) out.add(new Restock(p, qty, perDay, best == null ? "" : best[0], best == null ? 0 : Double.parseDouble(best[1])));
            }
        }
        return out;
    }

    /** name, landed unit cost, lead days, min qty for the cheapest saved supplier, or null. */
    static String[] bestSupplier(Context c, String product) {
        Cursor q = StoreDb.get(c).getReadableDatabase().rawQuery("SELECT s.name, sp.unit_cost+sp.ship_per_unit, s.lead_days, sp.min_qty FROM supplier_prices sp "
                + "JOIN suppliers s ON s.id=sp.supplier_id WHERE sp.product=? ORDER BY sp.unit_cost+sp.ship_per_unit LIMIT 1", new String[]{product});
        String[] r = q.moveToFirst() ? new String[]{q.getString(0), String.valueOf(q.getDouble(1)), String.valueOf(q.getInt(2)), String.valueOf(q.getInt(3))} : null;
        q.close();
        return r;
    }

    static String inventoryStatus(Snapshot n) {
        int out = 0, low = 0, ok = 0, untracked = 0;
        for (StoreModels.Product p : n.products) {
            if ("planned".equals(p.status)) continue;
            if (p.stock < 0) untracked++; else if (p.stock == 0) out++; else if (p.stock <= 5) low++; else ok++;
        }
        return ok + " in stock, " + low + " low, " + out + " sold out" + (untracked > 0 ? ", " + untracked + " not tracked" : "");
    }

    /** Asks approval to buy a restock (buying inventory always needs the owner). */
    static long requestRestock(Context c, StoreConnector s, Restock r) throws Exception {
        return StorePolicy.queue(c, s.id(), StorePolicy.K_BUY, "Reorder " + r.qty + " \u00D7 " + r.p.title,
                r.text() + "\nApproving records your decision; place and pay the order with the supplier yourself.",
                new JSONObject().put("product", r.p.title).put("qty", r.qty).put("how", "place and pay the order with " + (r.supplier.isEmpty() ? "your supplier" : r.supplier)));
    }

    static LinkedHashMap<String, String> capsText(StoreConnector s) {
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        for (Map.Entry<StoreModels.Cap, String> e : s.caps().entrySet()) m.put(e.getKey().label, e.getValue());
        return m;
    }
}
