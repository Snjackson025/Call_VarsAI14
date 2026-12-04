package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** WooCommerce REST API v3 (consumer key + secret over HTTPS). */
final class WooConnector extends RestConnector {
    WooConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes", "EDIT_DESCRIPTION", "yes", "EDIT_CATEGORY", "yes (creates the category if needed)",
                "EDIT_IMAGES", "yes (by URL)", "EDIT_PRICE", "yes (simple products)", "EDIT_INVENTORY", "yes (turns on stock tracking)",
                "CREATE_PRODUCT", "yes (as draft)", "ORDERS", "yes", "PAYMENT_STATUS", "yes (order status and paid date)",
                "TRACKING", "limited: core WooCommerce has no tracking field, so the agent adds a customer note with the tracking number and marks the order completed",
                "INVENTORY", "yes", "MESSAGES_READ", "no: WooCommerce has no customer inbox API (only order notes)",
                "MESSAGES_REPLY", "no: no inbox API", "REFUND", "yes (through the payment gateway when it supports it, after your approval)");
    }

    private String base() throws Exception {
        String s = need("site").replaceAll("/+$", "");
        if (!s.startsWith("http")) s = "https://" + s;
        if (s.startsWith("http://")) throw new Exception("WooCommerce keys must be sent over https; use your site's https address.");
        return s + "/wp-json/wc/v3/";
    }

    private Map<String, String> auth() throws Exception { return StoreHttp.h("Authorization", StoreHttp.basic(need("key"), need("secret"))); }

    @Override public String test() throws Exception {
        StoreHttp.Resp r = StoreHttp.get(base() + "products?per_page=1", auth());
        String total = r.header("X-WP-Total");
        return "Connected to " + StoreHttp.host(base()) + (total == null ? "" : ", " + total + " products");
    }

    private StoreModels.Product product(JSONObject o) {
        StoreModels.Product p = new StoreModels.Product();
        p.id = String.valueOf(o.optLong("id"));
        p.sku = o.optString("sku");
        p.title = o.optString("name");
        p.description = StoreHttp.stripHtml(o.optString("description"));
        if (p.description.isEmpty()) p.description = StoreHttp.stripHtml(o.optString("short_description"));
        JSONArray cats = o.optJSONArray("categories");
        if (cats != null && cats.length() > 0) p.category = cats.optJSONObject(0).optString("name");
        p.price = StoreHttp.num(o.opt("regular_price"));
        if (p.price == 0) p.price = StoreHttp.num(o.opt("price"));
        p.stock = o.optBoolean("manage_stock") && !o.isNull("stock_quantity") ? o.optInt("stock_quantity") : -1;
        p.status = o.optString("status");
        p.updatedAt = StoreHttp.time(o.optString("date_modified_gmt") + "Z");
        JSONArray im = o.optJSONArray("images");
        if (im != null) for (int i = 0; i < im.length(); i++) p.images.add(im.optJSONObject(i).optString("src"));
        return p;
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = StoreHttp.get(base() + "products?per_page=" + Math.min(100, max), auth()).arr();
        List<StoreModels.Product> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(product(a.getJSONObject(i)));
        return out;
    }

    private long categoryId(String name) throws Exception {
        JSONArray found = StoreHttp.get(base() + "products/categories?per_page=100&search=" + StoreHttp.enc(name), auth()).arr();
        for (int i = 0; i < found.length(); i++) if (found.getJSONObject(i).optString("name").equalsIgnoreCase(name)) return found.getJSONObject(i).getLong("id");
        return StoreHttp.json("POST", base() + "products/categories", auth(), new JSONObject().put("name", name)).obj().getLong("id");
    }

    private JSONObject body(StoreModels.ProductChange ch) throws Exception {
        JSONObject b = new JSONObject();
        if (ch.title != null) b.put("name", ch.title);
        if (ch.description != null) b.put("description", ch.description);
        if (ch.category != null) b.put("categories", new JSONArray().put(new JSONObject().put("id", categoryId(ch.category))));
        if (ch.images != null) {
            JSONArray im = new JSONArray();
            for (String s : ch.images) if (s.startsWith("http")) im.put(new JSONObject().put("src", s));
            b.put("images", im);
        }
        if (ch.price != null) b.put("regular_price", String.format(java.util.Locale.US, "%.2f", ch.price));
        if (ch.stock != null) b.put("manage_stock", true).put("stock_quantity", ch.stock);
        return b;
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        JSONObject r = StoreHttp.json("PUT", base() + "products/" + cur.id, auth(), body(ch)).obj();
        return "WooCommerce updated " + ch.describe() + " for " + r.optString("name", cur.title) + ".";
    }

    @Override public String createProduct(StoreModels.Product p) throws Exception {
        StoreModels.ProductChange ch = new StoreModels.ProductChange();
        ch.title = p.title; ch.description = p.description; ch.price = p.price;
        if (!p.category.isEmpty()) ch.category = p.category;
        if (p.stock >= 0) ch.stock = p.stock;
        ch.images = p.images;
        JSONObject b = body(ch).put("type", "simple").put("status", "draft").put("sku", p.sku);
        return StoreHttp.json("POST", base() + "products", auth(), b).obj().optLong("id") + " (draft)";
    }

    private StoreModels.Order order(JSONObject o) {
        StoreModels.Order r = new StoreModels.Order();
        r.id = String.valueOf(o.optLong("id"));
        r.number = o.optString("number", r.id);
        r.created = StoreHttp.time(o.optString("date_created_gmt") + "Z");
        r.total = StoreHttp.num(o.opt("total"));
        r.currency = o.optString("currency", "USD");
        String st = o.optString("status");
        r.paymentRaw = st + (o.isNull("date_paid") ? "" : ", paid " + o.optString("date_paid"));
        switch (st) {
            case "processing": case "completed": r.payment = StoreModels.PAID; break;
            case "refunded": r.payment = StoreModels.REFUNDED; break;
            case "failed": r.payment = StoreModels.FAILED; break;
            case "pending": case "on-hold": r.payment = o.isNull("date_paid") ? StoreModels.PENDING : StoreModels.PAID; break;
            default: r.payment = o.isNull("date_paid") ? StoreModels.UNKNOWN : StoreModels.PAID;
        }
        r.canceled = "cancelled".equals(st);
        r.fulfillment = "completed".equals(st) ? "fulfilled" : "unfulfilled";
        JSONObject b = o.optJSONObject("billing");
        if (b != null) { r.customer = (b.optString("first_name") + " " + b.optString("last_name")).trim(); r.customerEmail = b.optString("email"); }
        JSONArray li = o.optJSONArray("line_items");
        if (li != null) for (int i = 0; i < li.length(); i++) {
            JSONObject l = li.optJSONObject(i);
            StoreModels.LineItem it = new StoreModels.LineItem();
            it.id = String.valueOf(l.optLong("id"));
            it.productId = String.valueOf(l.optLong("product_id"));
            it.sku = l.optString("sku");
            it.title = l.optString("name");
            it.qty = l.optInt("quantity", 1);
            it.price = StoreHttp.num(l.opt("price"));
            r.items.add(it);
        }
        return r;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        String after = StoreHttp.iso(System.currentTimeMillis() - days * 86400000L).replaceAll("\\.\\d+Z$", "").replace("Z", "");
        JSONArray a = StoreHttp.get(base() + "orders?per_page=" + Math.min(100, max) + "&after=" + StoreHttp.enc(after), auth()).arr();
        List<StoreModels.Order> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(order(a.getJSONObject(i)));
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception { return order(StoreHttp.get(base() + "orders/" + id, auth()).obj()); }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        StoreHttp.json("POST", base() + "orders/" + o.id + "/notes", auth(),
                new JSONObject().put("note", "Your order has shipped with " + carrier + ". Tracking number: " + tracking).put("customer_note", true));
        StoreHttp.json("PUT", base() + "orders/" + o.id, auth(), new JSONObject().put("status", "completed"));
        return "WooCommerce: added the tracking note for the customer and marked order " + o.number + " completed.";
    }

    @Override public String refund(StoreModels.Order o, double amount, String reason) throws Exception {
        JSONObject r = StoreHttp.json("POST", base() + "orders/" + o.id + "/refunds", auth(),
                new JSONObject().put("amount", String.format(java.util.Locale.US, "%.2f", amount)).put("reason", reason).put("api_refund", true)).obj();
        return "WooCommerce refunded " + StoreModels.money(amount) + " on order " + o.number + " (refund " + r.optLong("id") + ").";
    }
}
