package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Etsy Open API v3 (x-api-key "keystring:shared_secret" since Feb 2026, OAuth 2 refresh token). */
final class EtsyConnector extends RestConnector {
    private static final String API = "https://api.etsy.com/v3/application";

    EtsyConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes (active listings)", "EDIT_DESCRIPTION", "yes", "EDIT_CATEGORY", "limited: sets tags (Etsy categories are taxonomy IDs)",
                "EDIT_IMAGES", "no: Etsy needs image files uploaded one by one; add photos in the Etsy app",
                "EDIT_PRICE", "yes (listing inventory)", "EDIT_INVENTORY", "yes (listing inventory)",
                "CREATE_PRODUCT", "limited: creates a draft listing; needs a taxonomy ID and shipping profile ID in setup; add photos in Etsy, then publish",
                "ORDERS", "yes (receipts)", "PAYMENT_STATUS", "yes", "TRACKING", "yes", "INVENTORY", "yes",
                "MESSAGES_READ", "no: Etsy's API has no conversations/inbox endpoint", "MESSAGES_REPLY", "no: reply in the Etsy app",
                "REFUND", "no: Etsy's API can't issue refunds; do it in Shop Manager");
    }

    private Map<String, String> auth() throws Exception {
        String key = need("keystring") + ":" + need("shared_secret");
        String t = cachedToken();
        if (t.isEmpty()) {
            JSONObject o = StoreHttp.call("POST", "https://api.etsy.com/v3/public/oauth/token", StoreHttp.h("x-api-key", key),
                    StoreHttp.form("grant_type", "refresh_token", "client_id", need("keystring"), "refresh_token", need("refresh_token")),
                    "application/x-www-form-urlencoded").obj();
            t = o.getString("access_token");
            cacheToken(t, o.optLong("expires_in", 3600));
            // Etsy rotates refresh tokens: keep the new one.
            if (o.has("refresh_token")) sec().edit().putString("store_etsy_refresh_token", o.getString("refresh_token")).apply();
        }
        return StoreHttp.h("x-api-key", key, "Authorization", "Bearer " + t);
    }

    private String shop() throws Exception { return need("shop_id"); }

    private JSONObject get(String path) throws Exception { return StoreHttp.get(API + path, auth()).obj(); }

    @Override public String test() throws Exception {
        JSONObject s = get("/shops/" + shop());
        return "Connected to Etsy shop " + s.optString("shop_name") + " (" + s.optInt("listing_active_count") + " active listings)";
    }

    private static double money(JSONObject m) {
        if (m == null) return 0;
        return m.optDouble("amount", 0) / Math.max(1, m.optInt("divisor", 100));
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = get("/shops/" + shop() + "/listings?state=active&limit=" + Math.min(100, max) + "&includes=Images").optJSONArray("results");
        List<StoreModels.Product> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.getJSONObject(i);
            StoreModels.Product p = new StoreModels.Product();
            p.id = String.valueOf(l.optLong("listing_id"));
            p.title = l.optString("title");
            p.description = l.optString("description");
            JSONArray tags = l.optJSONArray("tags");
            p.category = tags == null ? "" : tags.join(", ").replace("\"", "");
            p.price = money(l.optJSONObject("price"));
            p.stock = l.optInt("quantity", -1);
            p.status = l.optString("state");
            p.updatedAt = l.optLong("updated_timestamp") * 1000L;
            JSONArray sku = l.optJSONArray("skus");
            if (sku != null && sku.length() > 0) p.sku = sku.optString(0);
            JSONArray im = l.optJSONArray("images");
            if (im != null) for (int k = 0; k < im.length(); k++) p.images.add(im.optJSONObject(k).optString("url_570xN"));
            out.add(p);
        }
        return out;
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        List<String> done = new ArrayList<>();
        if (ch.title != null || ch.description != null || ch.category != null) {
            List<String> kv = new ArrayList<>();
            if (ch.title != null) { kv.add("title"); kv.add(ch.title); }
            if (ch.description != null) { kv.add("description"); kv.add(ch.description); }
            if (ch.category != null) {
                StringBuilder tags = new StringBuilder();
                for (String t : ch.category.split("[,;/]")) if (!t.trim().isEmpty()) tags.append(tags.length() > 0 ? "," : "").append(t.trim().length() > 20 ? t.trim().substring(0, 20) : t.trim());
                kv.add("tags"); kv.add(tags.toString());
            }
            StoreHttp.call("PATCH", API + "/shops/" + shop() + "/listings/" + cur.id, auth(), StoreHttp.form(kv.toArray(new String[0])),
                    "application/x-www-form-urlencoded");
            done.add("listing");
        }
        if (ch.price != null || ch.stock != null) {
            JSONObject inv = get("/listings/" + cur.id + "/inventory");
            JSONArray products = inv.getJSONArray("products");
            JSONArray outProducts = new JSONArray();
            for (int i = 0; i < products.length(); i++) {
                JSONObject pr = products.getJSONObject(i);
                JSONArray offs = pr.getJSONArray("offerings");
                JSONArray outOffs = new JSONArray();
                for (int k = 0; k < offs.length(); k++) {
                    JSONObject of = offs.getJSONObject(k);
                    outOffs.put(new JSONObject().put("price", ch.price != null ? ch.price : money(of.optJSONObject("price")))
                            .put("quantity", ch.stock != null ? ch.stock : of.optInt("quantity")).put("is_enabled", of.optBoolean("is_enabled", true)));
                }
                JSONArray pv = pr.optJSONArray("property_values");
                JSONArray outPv = new JSONArray();
                if (pv != null) for (int k = 0; k < pv.length(); k++) {
                    JSONObject v = pv.getJSONObject(k);
                    outPv.put(new JSONObject().put("property_id", v.opt("property_id")).put("value_ids", v.opt("value_ids"))
                            .put("property_name", v.opt("property_name")).put("values", v.opt("values")).putOpt("scale_id", v.opt("scale_id")));
                }
                outProducts.put(new JSONObject().put("sku", pr.optString("sku")).put("offerings", outOffs).put("property_values", outPv));
            }
            JSONObject body = new JSONObject().put("products", outProducts)
                    .put("price_on_property", inv.optJSONArray("price_on_property") == null ? new JSONArray() : inv.optJSONArray("price_on_property"))
                    .put("quantity_on_property", inv.optJSONArray("quantity_on_property") == null ? new JSONArray() : inv.optJSONArray("quantity_on_property"))
                    .put("sku_on_property", inv.optJSONArray("sku_on_property") == null ? new JSONArray() : inv.optJSONArray("sku_on_property"));
            StoreHttp.json("PUT", API + "/listings/" + cur.id + "/inventory", auth(), body);
            done.add("inventory");
        }
        return "Etsy updated " + ch.describe() + " for listing " + cur.id + " (" + String.join(" and ", done) + ").";
    }

    @Override public String createProduct(StoreModels.Product p) throws Exception {
        String r = StoreHttp.call("POST", API + "/shops/" + shop() + "/listings", auth(), StoreHttp.form(
                "quantity", String.valueOf(Math.max(1, p.stock)), "title", p.title, "description", p.description,
                "price", String.format(Locale.US, "%.2f", p.price), "who_made", "i_did", "when_made", "made_to_order",
                "taxonomy_id", need("taxonomy_id"), "shipping_profile_id", need("shipping_profile_id"), "type", "physical"),
                "application/x-www-form-urlencoded").body;
        return new JSONObject(r).optLong("listing_id") + " (Etsy draft: add photos in Etsy, then publish)";
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        long since = (System.currentTimeMillis() - days * 86400000L) / 1000L;
        JSONArray a = get("/shops/" + shop() + "/receipts?limit=" + Math.min(100, max) + "&min_created=" + since).optJSONArray("results");
        List<StoreModels.Order> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            StoreModels.Order r = new StoreModels.Order();
            r.id = String.valueOf(o.optLong("receipt_id"));
            r.number = r.id;
            r.created = o.optLong("created_timestamp") * 1000L;
            r.total = money(o.optJSONObject("grandtotal"));
            r.paymentRaw = o.optString("status") + (o.optBoolean("is_paid") ? ", paid" : ", not paid");
            r.payment = o.optBoolean("is_paid") ? StoreModels.PAID : StoreModels.PENDING;
            if (o.optString("status").toLowerCase(Locale.ROOT).contains("refund")) r.payment = StoreModels.REFUNDED;
            r.canceled = "canceled".equalsIgnoreCase(o.optString("status"));
            r.fulfillment = o.optBoolean("is_shipped") ? "fulfilled" : "unfulfilled";
            r.customer = o.optString("name");
            r.customerEmail = o.optString("buyer_email");
            JSONArray tx = o.optJSONArray("transactions");
            if (tx != null) for (int k = 0; k < tx.length(); k++) {
                JSONObject t = tx.getJSONObject(k);
                StoreModels.LineItem it = new StoreModels.LineItem();
                it.id = String.valueOf(t.optLong("transaction_id"));
                it.productId = String.valueOf(t.optLong("listing_id"));
                it.sku = t.optString("sku");
                it.title = t.optString("title");
                it.qty = t.optInt("quantity", 1);
                it.price = money(t.optJSONObject("price"));
                r.items.add(it);
            }
            JSONArray sh = o.optJSONArray("shipments");
            if (sh != null && sh.length() > 0) { r.tracking = sh.getJSONObject(0).optString("tracking_code"); r.carrier = sh.getJSONObject(0).optString("carrier_name"); }
            out.add(r);
        }
        return out;
    }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        StoreHttp.json("POST", API + "/shops/" + shop() + "/receipts/" + o.id + "/tracking", auth(),
                new JSONObject().put("tracking_code", tracking).put("carrier_name", carrier.toLowerCase(Locale.ROOT)).put("send_bcc", false));
        return "Etsy marked receipt " + o.id + " shipped with " + carrier + " " + tracking + ".";
    }
}
