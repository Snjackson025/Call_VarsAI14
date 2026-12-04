package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** BigCommerce REST (v3 catalog, v2 orders and shipments) with a store-level API account token. */
final class BigCommerceConnector extends RestConnector {
    BigCommerceConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes", "EDIT_DESCRIPTION", "yes", "EDIT_CATEGORY", "yes (creates the category if needed)",
                "EDIT_IMAGES", "yes (adds images by URL)", "EDIT_PRICE", "yes", "EDIT_INVENTORY", "yes (product-level stock)",
                "CREATE_PRODUCT", "yes (hidden until you make it visible)", "ORDERS", "yes", "PAYMENT_STATUS", "yes",
                "TRACKING", "yes (shipments)", "INVENTORY", "yes", "MESSAGES_READ", "no: the agent doesn't read BigCommerce order messages yet; see them in the control panel",
                "MESSAGES_REPLY", "no: BigCommerce has no API to reply to customer messages",
                "REFUND", "no: refunds need a quote and payment-provider steps; do it in the control panel");
    }

    private String base() throws Exception { return "https://api.bigcommerce.com/stores/" + need("store_hash") + "/"; }

    private Map<String, String> auth() throws Exception { return StoreHttp.h("X-Auth-Token", need("token")); }

    @Override public String test() throws Exception {
        JSONObject s = StoreHttp.get(base() + "v2/store", auth()).obj();
        return "Connected to BigCommerce store " + s.optString("name") + " (" + s.optString("domain") + ")";
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = StoreHttp.get(base() + "v3/catalog/products?include=images&limit=" + Math.min(250, max), auth()).obj().getJSONArray("data");
        List<StoreModels.Product> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            StoreModels.Product p = new StoreModels.Product();
            p.id = String.valueOf(o.optLong("id"));
            p.sku = o.optString("sku");
            p.title = o.optString("name");
            p.description = StoreHttp.stripHtml(o.optString("description"));
            p.price = o.optDouble("price", 0);
            p.cost = o.optDouble("cost_price", 0);
            p.stock = "none".equals(o.optString("inventory_tracking")) ? -1 : o.optInt("inventory_level");
            p.status = o.optBoolean("is_visible") ? "active" : "hidden";
            p.updatedAt = StoreHttp.time(o.optString("date_modified"));
            JSONArray cats = o.optJSONArray("categories");
            p.category = cats == null || cats.length() == 0 ? "" : "category " + cats.join(",");
            JSONArray im = o.optJSONArray("images");
            if (im != null) for (int k = 0; k < im.length(); k++) p.images.add(im.optJSONObject(k).optString("url_standard"));
            out.add(p);
        }
        return out;
    }

    private long categoryId(String name) throws Exception {
        JSONArray found = StoreHttp.get(base() + "v3/catalog/categories?name=" + StoreHttp.enc(name), auth()).obj().getJSONArray("data");
        if (found.length() > 0) return found.getJSONObject(0).getLong("id");
        return StoreHttp.json("POST", base() + "v3/catalog/categories", auth(), new JSONObject().put("name", name).put("parent_id", 0))
                .obj().getJSONObject("data").getLong("id");
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        JSONObject b = new JSONObject();
        if (ch.title != null) b.put("name", ch.title);
        if (ch.description != null) b.put("description", "<p>" + android.text.TextUtils.htmlEncode(ch.description) + "</p>");
        if (ch.category != null) b.put("categories", new JSONArray().put(categoryId(ch.category)));
        if (ch.price != null) b.put("price", ch.price);
        if (ch.stock != null) b.put("inventory_tracking", "product").put("inventory_level", ch.stock);
        if (b.length() > 0) StoreHttp.json("PUT", base() + "v3/catalog/products/" + cur.id, auth(), b);
        if (ch.images != null) for (String s : ch.images) if (s.startsWith("http"))
            StoreHttp.json("POST", base() + "v3/catalog/products/" + cur.id + "/images", auth(), new JSONObject().put("image_url", s));
        return "BigCommerce updated " + ch.describe() + " for " + cur.title + ".";
    }

    @Override public String createProduct(StoreModels.Product p) throws Exception {
        JSONObject b = new JSONObject().put("name", p.title).put("type", "physical").put("weight", 1).put("price", p.price)
                .put("description", "<p>" + android.text.TextUtils.htmlEncode(p.description) + "</p>").put("is_visible", false).put("sku", p.sku);
        if (p.cost > 0) b.put("cost_price", p.cost);
        if (p.stock >= 0) b.put("inventory_tracking", "product").put("inventory_level", p.stock);
        if (!p.category.isEmpty()) b.put("categories", new JSONArray().put(categoryId(p.category)));
        JSONArray imgs = new JSONArray();
        for (String s : p.images) if (s.startsWith("http")) imgs.put(new JSONObject().put("image_url", s).put("is_thumbnail", imgs.length() == 0));
        if (imgs.length() > 0) b.put("images", imgs);
        return StoreHttp.json("POST", base() + "v3/catalog/products", auth(), b).obj().getJSONObject("data").optLong("id") + " (hidden)";
    }

    private StoreModels.Order order(JSONObject o) {
        StoreModels.Order r = new StoreModels.Order();
        r.id = String.valueOf(o.optLong("id"));
        r.number = r.id;
        r.created = StoreHttp.time(o.optString("date_created"));
        r.total = StoreHttp.num(o.opt("total_inc_tax"));
        r.currency = o.optString("currency_code", "USD");
        r.paymentRaw = o.optString("payment_status") + " / " + o.optString("status");
        String ps = o.optString("payment_status");
        r.payment = ps.isEmpty() ? StoreModels.PENDING : StoreModels.normPayment(ps);
        if ("captured".equals(ps) || "paid".equalsIgnoreCase(ps)) r.payment = StoreModels.PAID;
        String st = o.optString("status");
        r.canceled = "Cancelled".equalsIgnoreCase(st) || "Declined".equalsIgnoreCase(st);
        r.fulfillment = "Shipped".equalsIgnoreCase(st) || "Completed".equalsIgnoreCase(st) ? "fulfilled" : "Partially Shipped".equalsIgnoreCase(st) ? "partial" : "unfulfilled";
        JSONObject b = o.optJSONObject("billing_address");
        if (b != null) { r.customer = (b.optString("first_name") + " " + b.optString("last_name")).trim(); r.customerEmail = b.optString("email"); }
        return r;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        String since = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).minusDays(days));
        StoreHttp.Resp r = StoreHttp.get(base() + "v2/orders?sort=date_created:desc&limit=" + Math.min(250, max) + "&min_date_created=" + StoreHttp.enc(since), auth());
        List<StoreModels.Order> out = new ArrayList<>();
        if (r.code == 204 || r.body.trim().isEmpty()) return out;
        JSONArray a = r.arr();
        for (int i = 0; i < a.length(); i++) out.add(order(a.getJSONObject(i)));
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception {
        StoreModels.Order o = order(StoreHttp.get(base() + "v2/orders/" + id, auth()).obj());
        StoreHttp.Resp pr = StoreHttp.get(base() + "v2/orders/" + id + "/products", auth());
        if (pr.code != 204 && !pr.body.trim().isEmpty()) {
            JSONArray a = pr.arr();
            for (int i = 0; i < a.length(); i++) {
                JSONObject l = a.getJSONObject(i);
                StoreModels.LineItem it = new StoreModels.LineItem();
                it.id = String.valueOf(l.optLong("id"));
                it.productId = String.valueOf(l.optLong("product_id"));
                it.sku = l.optString("sku");
                it.title = l.optString("name");
                it.qty = l.optInt("quantity", 1);
                it.price = StoreHttp.num(l.opt("price_inc_tax"));
                o.items.add(it);
            }
        }
        return o;
    }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        StoreModels.Order full = orderDetail(o.id);
        JSONArray addr = StoreHttp.get(base() + "v2/orders/" + o.id + "/shipping_addresses", auth()).arr();
        if (addr.length() == 0) throw new Exception("Order " + o.id + " has no shipping address.");
        JSONArray items = new JSONArray();
        for (StoreModels.LineItem it : full.items) items.put(new JSONObject().put("order_product_id", Long.parseLong(it.id)).put("quantity", it.qty));
        JSONObject r = StoreHttp.json("POST", base() + "v2/orders/" + o.id + "/shipments", auth(), new JSONObject()
                .put("order_address_id", addr.getJSONObject(0).getLong("id")).put("tracking_number", tracking)
                .put("tracking_carrier", carrier.toLowerCase(java.util.Locale.ROOT)).put("items", items)).obj();
        return "BigCommerce created shipment " + r.optLong("id") + " for order " + o.id + ".";
    }
}
