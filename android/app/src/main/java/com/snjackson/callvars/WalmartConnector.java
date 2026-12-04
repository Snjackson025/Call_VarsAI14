package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Walmart Marketplace APIs (client credentials token): items, prices, inventory, orders, shipping updates. */
final class WalmartConnector extends RestConnector {
    private static final String API = "https://marketplace.walmartapis.com/v3";

    WalmartConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes", "EDIT_DESCRIPTION", "no: descriptions change through Walmart item feeds in Seller Center",
                "EDIT_CATEGORY", "no: categories come from the item setup feed", "EDIT_IMAGES", "no: images change through item feeds",
                "EDIT_PRICE", "yes", "EDIT_INVENTORY", "yes", "CREATE_PRODUCT", "no: new items need Walmart's item setup feed (Seller Center)",
                "ORDERS", "yes", "PAYMENT_STATUS", "limited: Walmart collects payment; orders you can see are paid", "TRACKING", "yes",
                "INVENTORY", "yes", "MESSAGES_READ", "no: Walmart has no customer message API", "MESSAGES_REPLY", "no: reply in Seller Center",
                "REFUND", "no: refunds run in Seller Center");
    }

    private Map<String, String> auth() throws Exception {
        String basic = StoreHttp.basic(need("client_id"), need("client_secret"));
        String t = cachedToken();
        if (t.isEmpty()) {
            JSONObject o = StoreHttp.call("POST", API + "/token", StoreHttp.h("Authorization", basic, "WM_SVC.NAME", "Walmart Marketplace",
                    "WM_QOS.CORRELATION_ID", UUID.randomUUID().toString()), "grant_type=client_credentials", "application/x-www-form-urlencoded").obj();
            t = o.getString("access_token");
            cacheToken(t, o.optLong("expires_in", 900));
        }
        return StoreHttp.h("Authorization", basic, "WM_SEC.ACCESS_TOKEN", t, "WM_SVC.NAME", "Walmart Marketplace",
                "WM_QOS.CORRELATION_ID", UUID.randomUUID().toString());
    }

    @Override public String test() throws Exception {
        auth();
        return "Connected to Walmart Marketplace (token issued)";
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = StoreHttp.get(API + "/items?limit=" + Math.min(50, max), auth()).obj().optJSONArray("ItemResponse");
        List<StoreModels.Product> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            StoreModels.Product p = new StoreModels.Product();
            p.sku = o.optString("sku");
            p.id = p.sku;
            p.title = o.optString("productName");
            p.category = o.optString("productType");
            p.status = o.optString("publishedStatus").toLowerCase(java.util.Locale.ROOT);
            JSONObject pr = o.optJSONObject("price");
            if (pr != null) p.price = pr.optDouble("amount", 0);
            out.add(p);
        }
        return out;
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        if (ch.price != null) StoreHttp.json("PUT", API + "/price", auth(), new JSONObject().put("sku", cur.sku).put("pricing", new JSONArray()
                .put(new JSONObject().put("currentPriceType", "BASE").put("currentPrice", new JSONObject().put("currency", "USD").put("amount", ch.price)))));
        if (ch.stock != null) StoreHttp.json("PUT", API + "/inventory?sku=" + StoreHttp.enc(cur.sku), auth(),
                new JSONObject().put("sku", cur.sku).put("quantity", new JSONObject().put("unit", "EACH").put("amount", ch.stock)));
        return "Walmart updated " + ch.describe() + " for " + cur.sku + ".";
    }

    @Override public Map<String, Integer> inventory(List<StoreModels.Product> products) throws Exception {
        Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (StoreModels.Product p : products.subList(0, Math.min(products.size(), 25))) {
            JSONObject q = StoreHttp.get(API + "/inventory?sku=" + StoreHttp.enc(p.sku), auth()).obj().optJSONObject("quantity");
            if (q != null) { m.put(p.sku, q.optInt("amount")); p.stock = q.optInt("amount"); }
        }
        return m;
    }


    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        String since = StoreHttp.iso(System.currentTimeMillis() - days * 86400000L);
        JSONObject o = StoreHttp.get(API + "/orders?limit=" + Math.min(200, max) + "&createdStartDate=" + StoreHttp.enc(since), auth()).obj();
        JSONObject list = o.optJSONObject("list");
        JSONArray a = list == null || list.optJSONObject("elements") == null ? null : list.optJSONObject("elements").optJSONArray("order");
        List<StoreModels.Order> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i);
            StoreModels.Order r = new StoreModels.Order();
            r.id = x.optString("purchaseOrderId");
            r.number = x.optString("customerOrderId", r.id);
            r.created = x.optLong("orderDate");
            r.payment = StoreModels.PAID;
            r.paymentRaw = "collected by Walmart";
            JSONObject ship = x.optJSONObject("shippingInfo");
            if (ship != null && ship.optJSONObject("postalAddress") != null) r.customer = ship.optJSONObject("postalAddress").optString("name");
            JSONObject lines = x.optJSONObject("orderLines");
            JSONArray la = lines == null ? null : lines.optJSONArray("orderLine");
            boolean allShipped = la != null && la.length() > 0, anyCanceled = false;
            if (la != null) for (int k = 0; k < la.length(); k++) {
                JSONObject l = la.getJSONObject(k);
                StoreModels.LineItem it = new StoreModels.LineItem();
                it.id = l.optString("lineNumber");
                JSONObject item = l.optJSONObject("item");
                if (item != null) { it.sku = item.optString("sku"); it.title = item.optString("productName"); }
                JSONObject q = l.optJSONObject("orderLineQuantity");
                it.qty = q == null ? 1 : (int) StoreHttp.num(q.opt("amount"));
                JSONObject ch = l.optJSONObject("charges");
                JSONArray chs = ch == null ? null : ch.optJSONArray("charge");
                if (chs != null && chs.length() > 0 && chs.getJSONObject(0).optJSONObject("chargeAmount") != null)
                    it.price = chs.getJSONObject(0).optJSONObject("chargeAmount").optDouble("amount", 0);
                r.total += it.price * Math.max(1, it.qty);
                String st = "";
                JSONObject sts = l.optJSONObject("orderLineStatuses");
                JSONArray sa = sts == null ? null : sts.optJSONArray("orderLineStatus");
                if (sa != null && sa.length() > 0) st = sa.getJSONObject(0).optString("status");
                if (!"Shipped".equals(st) && !"Delivered".equals(st)) allShipped = false;
                if ("Cancelled".equals(st)) anyCanceled = true;
                r.items.add(it);
            }
            r.fulfillment = allShipped ? "fulfilled" : "unfulfilled";
            r.canceled = anyCanceled && !allShipped;
            out.add(r);
        }
        return out;
    }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        JSONArray lines = new JSONArray();
        for (StoreModels.LineItem it : o.items) lines.put(new JSONObject().put("lineNumber", it.id).put("orderLineStatuses", new JSONObject()
                .put("orderLineStatus", new JSONArray().put(new JSONObject().put("status", "Shipped")
                        .put("statusQuantity", new JSONObject().put("unitOfMeasurement", "EACH").put("amount", String.valueOf(it.qty)))
                        .put("trackingInfo", new JSONObject().put("shipDateTime", System.currentTimeMillis())
                                .put("carrierName", new JSONObject().put("carrier", carrier)).put("methodCode", "Standard").put("trackingNumber", tracking))))));
        if (lines.length() == 0) throw new Exception("No order lines to ship.");
        StoreHttp.json("POST", API + "/orders/" + o.id + "/shipping", auth(),
                new JSONObject().put("orderShipment", new JSONObject().put("orderLines", new JSONObject().put("orderLine", lines))));
        return "Walmart marked order " + o.number + " shipped with " + carrier + " " + tracking + ".";
    }
}
