package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Shopify Admin REST API (custom app token, or a Dev Dashboard app's client credentials grant). */
final class ShopifyConnector extends RestConnector {
    ShopifyConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes", "EDIT_DESCRIPTION", "yes", "EDIT_CATEGORY", "yes (product type and tags)",
                "EDIT_IMAGES", "yes (adds images by URL)", "EDIT_PRICE", "yes (first variant)", "EDIT_INVENTORY", "yes (first location)",
                "CREATE_PRODUCT", "yes", "ORDERS", "yes", "PAYMENT_STATUS", "yes (financial status)",
                "TRACKING", "yes (fulfillment orders)", "INVENTORY", "yes",
                "MESSAGES_READ", "no: Shopify Inbox / chat has no public Admin API", "MESSAGES_REPLY", "no: Shopify Inbox has no public API; reply in Shopify Inbox",
                "REFUND", "yes (after your approval)");
    }

    private String shop() throws Exception {
        String s = need("shop").replaceFirst("^https?://", "").replaceAll("/.*$", "");
        if (!s.contains(".")) s = s + ".myshopify.com";
        return s;
    }

    private String base() throws Exception { return "https://" + shop() + "/admin/api/" + opt("api_version", "2025-10") + "/"; }

    private String token() throws Exception {
        String t = opt("token", "");
        if (!t.isEmpty()) return t;
        t = cachedToken();
        if (!t.isEmpty()) return t;
        StoreHttp.Resp r = StoreHttp.call("POST", "https://" + shop() + "/admin/oauth/access_token", null,
                StoreHttp.form("grant_type", "client_credentials", "client_id", need("client_id"), "client_secret", need("client_secret")),
                "application/x-www-form-urlencoded");
        JSONObject o = r.obj();
        t = o.getString("access_token");
        cacheToken(t, o.optLong("expires_in", 86399));
        return t;
    }

    private Map<String, String> auth() throws Exception { return StoreHttp.h("X-Shopify-Access-Token", token()); }

    private JSONObject get(String path) throws Exception { return StoreHttp.get(base() + path, auth()).obj(); }

    private JSONObject send(String method, String path, JSONObject body) throws Exception { return StoreHttp.json(method, base() + path, auth(), body).obj(); }

    @Override public String test() throws Exception {
        JSONObject s = get("shop.json").getJSONObject("shop");
        return "Connected to " + s.optString("name") + " (" + s.optString("myshopify_domain") + "), plan " + s.optString("plan_display_name");
    }

    private StoreModels.Product product(JSONObject o) {
        StoreModels.Product p = new StoreModels.Product();
        p.id = String.valueOf(o.optLong("id"));
        p.title = o.optString("title");
        p.description = StoreHttp.stripHtml(o.optString("body_html"));
        p.category = o.optString("product_type");
        if (p.category.isEmpty()) p.category = o.optString("tags");
        p.status = o.optString("status", "active");
        p.updatedAt = StoreHttp.time(o.optString("updated_at"));
        JSONArray v = o.optJSONArray("variants");
        if (v != null && v.length() > 0) {
            JSONObject v0 = v.optJSONObject(0);
            p.sku = v0.optString("sku");
            p.price = StoreHttp.num(v0.opt("price"));
            p.stock = v0.isNull("inventory_quantity") ? -1 : v0.optInt("inventory_quantity", -1);
            try { p.ext.put("variant_id", v0.optLong("id")).put("inventory_item_id", v0.optLong("inventory_item_id")); } catch (Exception ignored) { }
        }
        JSONArray im = o.optJSONArray("images");
        if (im != null) for (int i = 0; i < im.length(); i++) p.images.add(im.optJSONObject(i).optString("src"));
        return p;
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = get("products.json?limit=" + Math.min(250, Math.max(1, max))).getJSONArray("products");
        List<StoreModels.Product> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(product(a.getJSONObject(i)));
        return out;
    }

    private long locationId() throws Exception {
        JSONArray l = get("locations.json").getJSONArray("locations");
        for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optBoolean("active", true)) return l.getJSONObject(i).getLong("id");
        throw new Exception("Shopify has no active location for inventory.");
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        List<String> done = new ArrayList<>();
        JSONObject prod = new JSONObject().put("id", Long.parseLong(cur.id));
        boolean any = false;
        if (ch.title != null) { prod.put("title", ch.title); any = true; }
        if (ch.description != null) { prod.put("body_html", "<p>" + android.text.TextUtils.htmlEncode(ch.description).replace("\n", "<br>") + "</p>"); any = true; }
        if (ch.category != null) { prod.put("product_type", ch.category); any = true; }
        if (any) { send("PUT", "products/" + cur.id + ".json", new JSONObject().put("product", prod)); done.add("details"); }
        if (ch.images != null) {
            for (String src : ch.images) if (src.startsWith("http")) {
                send("POST", "products/" + cur.id + "/images.json", new JSONObject().put("image", new JSONObject().put("src", src)));
            }
            done.add("images");
        }
        if (ch.price != null) {
            long vid = cur.ext.optLong("variant_id");
            if (vid == 0) throw new Exception("No variant to price.");
            send("PUT", "variants/" + vid + ".json", new JSONObject().put("variant", new JSONObject().put("id", vid).put("price", String.format(java.util.Locale.US, "%.2f", ch.price))));
            done.add("price");
        }
        if (ch.stock != null) {
            long item = cur.ext.optLong("inventory_item_id");
            if (item == 0) throw new Exception("No inventory item to set.");
            send("POST", "inventory_levels/set.json", new JSONObject().put("location_id", locationId()).put("inventory_item_id", item).put("available", ch.stock));
            done.add("stock");
        }
        return "Shopify updated " + String.join(", ", done) + " for " + cur.title + ".";
    }

    @Override public String createProduct(StoreModels.Product p) throws Exception {
        JSONObject v = new JSONObject().put("price", String.format(java.util.Locale.US, "%.2f", p.price)).put("sku", p.sku)
                .put("inventory_management", "shopify");
        JSONArray imgs = new JSONArray();
        for (String s : p.images) if (s.startsWith("http")) imgs.put(new JSONObject().put("src", s));
        JSONObject prod = new JSONObject().put("title", p.title).put("body_html", "<p>" + android.text.TextUtils.htmlEncode(p.description) + "</p>")
                .put("product_type", p.category).put("status", "draft").put("variants", new JSONArray().put(v)).put("images", imgs);
        JSONObject made = send("POST", "products.json", new JSONObject().put("product", prod)).getJSONObject("product");
        StoreModels.Product np = product(made);
        if (p.stock >= 0 && np.ext.optLong("inventory_item_id") != 0) {
            StoreModels.ProductChange ch = new StoreModels.ProductChange();
            ch.stock = p.stock;
            updateProduct(np, ch);
        }
        return np.id + " (draft, review it in Shopify before it goes live)";
    }

    private StoreModels.Order order(JSONObject o) {
        StoreModels.Order r = new StoreModels.Order();
        r.id = String.valueOf(o.optLong("id"));
        r.number = o.optString("name", String.valueOf(o.optInt("order_number")));
        r.created = StoreHttp.time(o.optString("created_at"));
        r.total = StoreHttp.num(o.opt("total_price"));
        r.currency = o.optString("currency", "USD");
        r.paymentRaw = o.optString("financial_status");
        r.payment = StoreModels.normPayment(r.paymentRaw);
        if ("authorized".equals(r.paymentRaw) || "pending".equals(r.paymentRaw)) r.payment = StoreModels.PENDING;
        String fs = o.optString("fulfillment_status", "");
        r.fulfillment = "fulfilled".equals(fs) ? "fulfilled" : "partial".equals(fs) ? "partial" : "unfulfilled";
        r.canceled = !o.isNull("cancelled_at") && !o.optString("cancelled_at").isEmpty();
        JSONObject cu = o.optJSONObject("customer");
        if (cu != null) r.customer = (cu.optString("first_name") + " " + cu.optString("last_name")).trim();
        r.customerEmail = o.optString("email");
        JSONArray li = o.optJSONArray("line_items");
        if (li != null) for (int i = 0; i < li.length(); i++) {
            JSONObject l = li.optJSONObject(i);
            StoreModels.LineItem it = new StoreModels.LineItem();
            it.id = String.valueOf(l.optLong("id"));
            it.sku = l.optString("sku");
            it.productId = String.valueOf(l.optLong("product_id"));
            it.title = l.optString("title");
            it.qty = l.optInt("quantity", 1);
            it.price = StoreHttp.num(l.opt("price"));
            r.items.add(it);
        }
        JSONArray f = o.optJSONArray("fulfillments");
        if (f != null && f.length() > 0) { r.tracking = f.optJSONObject(0).optString("tracking_number", ""); r.carrier = f.optJSONObject(0).optString("tracking_company", ""); }
        if ("null".equals(r.tracking)) r.tracking = "";
        return r;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        String since = StoreHttp.iso(System.currentTimeMillis() - days * 86400000L);
        JSONArray a = get("orders.json?status=any&limit=" + Math.min(250, max) + "&created_at_min=" + StoreHttp.enc(since)).getJSONArray("orders");
        List<StoreModels.Order> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(order(a.getJSONObject(i)));
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception { return order(get("orders/" + id + ".json").getJSONObject("order")); }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        JSONArray fos = get("orders/" + o.id + "/fulfillment_orders.json").getJSONArray("fulfillment_orders");
        JSONArray by = new JSONArray();
        for (int i = 0; i < fos.length(); i++) {
            JSONObject fo = fos.getJSONObject(i);
            String st = fo.optString("status");
            if ("open".equals(st) || "in_progress".equals(st)) by.put(new JSONObject().put("fulfillment_order_id", fo.getLong("id")));
        }
        if (by.length() == 0) throw new Exception("Order " + o.number + " has nothing left to fulfill.");
        JSONObject f = new JSONObject().put("line_items_by_fulfillment_order", by).put("notify_customer", true)
                .put("tracking_info", new JSONObject().put("number", tracking).put("company", carrier));
        JSONObject made = send("POST", "fulfillments.json", new JSONObject().put("fulfillment", f)).getJSONObject("fulfillment");
        return "Shopify marked order " + o.number + " shipped (fulfillment " + made.optLong("id") + ", status " + made.optString("status") + ").";
    }

    @Override public String refund(StoreModels.Order o, double amount, String reason) throws Exception {
        JSONObject calc = send("POST", "orders/" + o.id + "/refunds/calculate.json",
                new JSONObject().put("refund", new JSONObject().put("shipping", new JSONObject().put("full_refund", false)))).getJSONObject("refund");
        JSONArray tx = calc.optJSONArray("transactions");
        if (tx == null || tx.length() == 0) throw new Exception("Shopify found no payment to refund on order " + o.number + ".");
        JSONObject t0 = tx.getJSONObject(0);
        JSONObject t = new JSONObject().put("parent_id", t0.getLong("parent_id")).put("amount", String.format(java.util.Locale.US, "%.2f", amount))
                .put("kind", "refund").put("gateway", t0.optString("gateway"));
        JSONObject made = send("POST", "orders/" + o.id + "/refunds.json", new JSONObject().put("refund",
                new JSONObject().put("note", reason).put("notify", true).put("transactions", new JSONArray().put(t)))).getJSONObject("refund");
        return "Shopify refunded " + StoreModels.money(amount) + " on order " + o.number + " (refund " + made.optLong("id") + ").";
    }
}
