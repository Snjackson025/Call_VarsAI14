package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Square APIs (Catalog, Inventory, Orders, Refunds) with a production access token. */
final class SquareConnector extends RestConnector {
    private static final String API = "https://connect.squareup.com/v2";

    SquareConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes (catalog items)", "EDIT_DESCRIPTION", "yes", "EDIT_CATEGORY", "no: Square categories are separate catalog objects; set them in Square",
                "EDIT_IMAGES", "no: Square images are uploaded files; add them in Square", "EDIT_PRICE", "yes (first variation)",
                "EDIT_INVENTORY", "yes (physical count at your location)", "CREATE_PRODUCT", "yes", "ORDERS", "yes",
                "PAYMENT_STATUS", "yes (tenders and amount due)", "TRACKING", "yes (shipment fulfillments)", "INVENTORY", "yes",
                "MESSAGES_READ", "no: Square has no customer inbox API", "MESSAGES_REPLY", "no: no inbox API", "REFUND", "yes (after your approval)");
    }

    private Map<String, String> auth() throws Exception { return StoreHttp.h("Authorization", "Bearer " + need("token"), "Square-Version", "2025-10-16"); }

    private String location() throws Exception {
        String l = opt("location_id", "");
        if (!l.isEmpty()) return l;
        JSONArray a = StoreHttp.get(API + "/locations", auth()).obj().getJSONArray("locations");
        return a.getJSONObject(0).getString("id");
    }

    @Override public String test() throws Exception {
        JSONArray a = StoreHttp.get(API + "/locations", auth()).obj().getJSONArray("locations");
        return "Connected to Square: " + a.length() + " location(s), first is " + a.getJSONObject(0).optString("name");
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = StoreHttp.get(API + "/catalog/list?types=ITEM", auth()).obj().optJSONArray("objects");
        List<StoreModels.Product> out = new ArrayList<>();
        if (a == null) return out;
        List<String> varIds = new ArrayList<>();
        for (int i = 0; i < a.length() && out.size() < max; i++) {
            JSONObject o = a.getJSONObject(i);
            JSONObject d = o.optJSONObject("item_data");
            if (d == null) continue;
            StoreModels.Product p = new StoreModels.Product();
            p.id = o.optString("id");
            p.title = d.optString("name");
            p.description = d.optString("description");
            p.updatedAt = StoreHttp.time(o.optString("updated_at"));
            JSONArray vars = d.optJSONArray("variations");
            if (vars != null && vars.length() > 0) {
                JSONObject v = vars.getJSONObject(0);
                JSONObject vd = v.optJSONObject("item_variation_data");
                if (vd != null) {
                    p.sku = vd.optString("sku");
                    JSONObject pm = vd.optJSONObject("price_money");
                    if (pm != null) p.price = pm.optLong("amount") / 100.0;
                }
                p.ext.put("variation_id", v.optString("id"));
                varIds.add(v.optString("id"));
            }
            out.add(p);
        }
        if (!varIds.isEmpty()) {
            Map<String, Integer> counts = counts(varIds);
            for (StoreModels.Product p : out) { Integer n = counts.get(p.ext.optString("variation_id")); if (n != null) p.stock = n; }
        }
        return out;
    }

    private Map<String, Integer> counts(List<String> ids) throws Exception {
        Map<String, Integer> m = new java.util.HashMap<>();
        JSONArray c = StoreHttp.json("POST", API + "/inventory/counts/batch-retrieve", auth(),
                new JSONObject().put("catalog_object_ids", new JSONArray(ids))).obj().optJSONArray("counts");
        if (c != null) for (int i = 0; i < c.length(); i++) {
            JSONObject x = c.getJSONObject(i);
            if ("IN_STOCK".equals(x.optString("state"))) m.put(x.optString("catalog_object_id"), (int) Math.round(StoreHttp.num(x.opt("quantity"))));
        }
        return m;
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        List<String> done = new ArrayList<>();
        if (ch.title != null || ch.description != null || ch.price != null) {
            JSONObject obj = StoreHttp.get(API + "/catalog/object/" + cur.id, auth()).obj().getJSONObject("object");
            JSONObject d = obj.getJSONObject("item_data");
            if (ch.title != null) d.put("name", ch.title);
            if (ch.description != null) { d.put("description", ch.description); d.remove("description_html"); d.remove("description_plaintext"); }
            if (ch.price != null) {
                JSONObject vd = d.getJSONArray("variations").getJSONObject(0).getJSONObject("item_variation_data");
                vd.put("pricing_type", "FIXED_PRICING").put("price_money", new JSONObject().put("amount", Math.round(ch.price * 100)).put("currency", cur.currency));
            }
            StoreHttp.json("POST", API + "/catalog/object", auth(), new JSONObject().put("idempotency_key", UUID.randomUUID().toString()).put("object", obj));
            done.add("catalog");
        }
        if (ch.stock != null) {
            JSONObject change = new JSONObject().put("type", "PHYSICAL_COUNT").put("physical_count", new JSONObject()
                    .put("catalog_object_id", cur.ext.optString("variation_id")).put("state", "IN_STOCK").put("location_id", location())
                    .put("quantity", String.valueOf(ch.stock)).put("occurred_at", StoreHttp.iso(System.currentTimeMillis())));
            StoreHttp.json("POST", API + "/inventory/changes/batch-create", auth(),
                    new JSONObject().put("idempotency_key", UUID.randomUUID().toString()).put("changes", new JSONArray().put(change)));
            done.add("stock");
        }
        return "Square updated " + ch.describe() + " for " + cur.title + ".";
    }

    @Override public String createProduct(StoreModels.Product p) throws Exception {
        JSONObject variation = new JSONObject().put("type", "ITEM_VARIATION").put("id", "#v1").put("item_variation_data", new JSONObject()
                .put("name", "Regular").put("sku", p.sku).put("pricing_type", "FIXED_PRICING")
                .put("price_money", new JSONObject().put("amount", Math.round(p.price * 100)).put("currency", "USD")));
        JSONObject item = new JSONObject().put("type", "ITEM").put("id", "#item").put("item_data", new JSONObject()
                .put("name", p.title).put("description", p.description).put("variations", new JSONArray().put(variation)));
        JSONObject r = StoreHttp.json("POST", API + "/catalog/object", auth(),
                new JSONObject().put("idempotency_key", UUID.randomUUID().toString()).put("object", item)).obj();
        return r.getJSONObject("catalog_object").optString("id");
    }

    private StoreModels.Order order(JSONObject o) {
        StoreModels.Order r = new StoreModels.Order();
        r.id = o.optString("id");
        r.number = r.id.length() > 8 ? r.id.substring(0, 8) : r.id;
        r.created = StoreHttp.time(o.optString("created_at"));
        JSONObject t = o.optJSONObject("total_money");
        if (t != null) { r.total = t.optLong("amount") / 100.0; r.currency = t.optString("currency", "USD"); }
        String st = o.optString("state");
        JSONObject due = o.optJSONObject("net_amount_due_money");
        boolean tendered = o.optJSONArray("tenders") != null && o.optJSONArray("tenders").length() > 0;
        r.paymentRaw = st + (tendered ? ", paid" : ", no payment yet");
        r.payment = tendered && (due == null || due.optLong("amount") == 0) ? StoreModels.PAID : StoreModels.PENDING;
        if (o.optJSONArray("refunds") != null && o.optJSONArray("refunds").length() > 0) r.payment = StoreModels.PARTIAL_REFUND;
        r.canceled = "CANCELED".equals(st);
        r.fulfillment = "COMPLETED".equals(st) ? "fulfilled" : "unfulfilled";
        JSONArray f = o.optJSONArray("fulfillments");
        if (f != null && f.length() > 0) {
            JSONObject f0 = f.optJSONObject(0);
            if ("COMPLETED".equals(f0.optString("state"))) r.fulfillment = "fulfilled";
            JSONObject sd = f0.optJSONObject("shipment_details");
            if (sd != null) { r.tracking = sd.optString("tracking_number"); r.carrier = sd.optString("carrier"); JSONObject rc = sd.optJSONObject("recipient"); if (rc != null) r.customer = rc.optString("display_name"); }
            try { r.ext().put("fulfillment_uid", f0.optString("uid")); } catch (Exception ignored) { }
        }
        try { r.ext().put("version", o.optInt("version")); } catch (Exception ignored) { }
        JSONArray li = o.optJSONArray("line_items");
        if (li != null) for (int i = 0; i < li.length(); i++) {
            JSONObject l = li.optJSONObject(i);
            StoreModels.LineItem it = new StoreModels.LineItem();
            it.id = l.optString("uid");
            it.productId = l.optString("catalog_object_id");
            it.title = l.optString("name");
            it.qty = (int) Math.round(StoreHttp.num(l.opt("quantity")));
            JSONObject bp = l.optJSONObject("base_price_money");
            it.price = bp == null ? 0 : bp.optLong("amount") / 100.0;
            r.items.add(it);
        }
        JSONArray tenders = o.optJSONArray("tenders");
        if (tenders != null && tenders.length() > 0) try { r.ext().put("payment_id", tenders.optJSONObject(0).optString("payment_id", tenders.optJSONObject(0).optString("id"))); } catch (Exception ignored) { }
        return r;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        JSONObject q = new JSONObject().put("location_ids", new JSONArray().put(location())).put("limit", Math.min(500, max))
                .put("query", new JSONObject().put("filter", new JSONObject().put("date_time_filter", new JSONObject().put("created_at",
                        new JSONObject().put("start_at", StoreHttp.iso(System.currentTimeMillis() - days * 86400000L)))))
                        .put("sort", new JSONObject().put("sort_field", "CREATED_AT").put("sort_order", "DESC")));
        JSONArray a = StoreHttp.json("POST", API + "/orders/search", auth(), q).obj().optJSONArray("orders");
        List<StoreModels.Order> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(order(a.getJSONObject(i)));
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception { return order(StoreHttp.get(API + "/orders/" + id, auth()).obj().getJSONObject("order")); }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        StoreModels.Order full = orderDetail(o.id);
        String uid = full.ext().optString("fulfillment_uid");
        if (uid.isEmpty()) throw new Exception("This Square order has no shipment fulfillment to add tracking to.");
        JSONObject body = new JSONObject().put("idempotency_key", UUID.randomUUID().toString()).put("order", new JSONObject()
                .put("location_id", location()).put("version", full.ext().optInt("version"))
                .put("fulfillments", new JSONArray().put(new JSONObject().put("uid", uid).put("state", "COMPLETED")
                        .put("shipment_details", new JSONObject().put("carrier", carrier).put("tracking_number", tracking)))));
        StoreHttp.json("PUT", API + "/orders/" + o.id, auth(), body);
        return "Square added tracking " + tracking + " and completed the shipment for order " + o.number + ".";
    }

    @Override public String refund(StoreModels.Order o, double amount, String reason) throws Exception {
        StoreModels.Order full = orderDetail(o.id);
        String pay = full.ext().optString("payment_id");
        if (pay.isEmpty()) throw new Exception("No Square payment found on order " + o.number + ".");
        JSONObject r = StoreHttp.json("POST", API + "/refunds", auth(), new JSONObject().put("idempotency_key", UUID.randomUUID().toString())
                .put("payment_id", pay).put("reason", reason)
                .put("amount_money", new JSONObject().put("amount", Math.round(amount * 100)).put("currency", o.currency))).obj();
        return "Square refund " + r.getJSONObject("refund").optString("id") + " is " + r.getJSONObject("refund").optString("status") + " for " + StoreModels.money(amount) + ".";
    }
}
