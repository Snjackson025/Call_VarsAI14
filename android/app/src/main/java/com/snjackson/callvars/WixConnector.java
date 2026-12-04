package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Wix Stores Catalog v1 and Wix eCommerce orders with an account API key and site ID. */
final class WixConnector extends RestConnector {
    private static final String API = "https://www.wixapis.com";

    WixConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes (Catalog v1 sites)", "EDIT_DESCRIPTION", "yes (Catalog v1)",
                "EDIT_CATEGORY", "no: Wix collections are managed in the Wix dashboard",
                "EDIT_IMAGES", "no: Wix needs media uploaded to its Media Manager first", "EDIT_PRICE", "yes (Catalog v1)",
                "EDIT_INVENTORY", "yes (Catalog v1, product without variants)", "CREATE_PRODUCT", "yes (Catalog v1)",
                "ORDERS", "yes", "PAYMENT_STATUS", "yes", "TRACKING", "yes (order fulfillments)", "INVENTORY", "yes",
                "MESSAGES_READ", "no: Wix Inbox isn't available with an API key", "MESSAGES_REPLY", "no: reply in Wix Inbox",
                "REFUND", "no: refund in the Wix dashboard");
    }

    private Map<String, String> auth() throws Exception { return StoreHttp.h("Authorization", need("api_key"), "wix-site-id", need("site_id")); }

    @Override public String test() throws Exception {
        JSONObject r = StoreHttp.json("POST", API + "/stores/v1/products/query", auth(), new JSONObject().put("query", new JSONObject().put("paging", new JSONObject().put("limit", 1)))).obj();
        return "Connected to Wix Stores (" + r.optInt("totalResults", 0) + " products)";
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = StoreHttp.json("POST", API + "/stores/v1/products/query", auth(),
                new JSONObject().put("query", new JSONObject().put("paging", new JSONObject().put("limit", Math.min(100, max))))).obj().optJSONArray("products");
        List<StoreModels.Product> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            StoreModels.Product p = new StoreModels.Product();
            p.id = o.optString("id");
            p.sku = o.optString("sku");
            p.title = o.optString("name");
            p.description = StoreHttp.stripHtml(o.optString("description"));
            JSONObject pd = o.optJSONObject("priceData");
            if (pd != null) p.price = pd.optDouble("price", 0);
            JSONObject st = o.optJSONObject("stock");
            if (st != null && st.optBoolean("trackInventory")) p.stock = st.optInt("quantity", -1);
            p.category = o.optString("productType");
            p.status = o.optBoolean("visible", true) ? "active" : "hidden";
            p.updatedAt = StoreHttp.time(o.optString("lastUpdated"));
            JSONObject media = o.optJSONObject("media");
            if (media != null && media.optJSONObject("mainMedia") != null && media.optJSONObject("mainMedia").optJSONObject("image") != null)
                p.images.add(media.optJSONObject("mainMedia").optJSONObject("image").optString("url"));
            out.add(p);
        }
        return out;
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        JSONObject prod = new JSONObject();
        if (ch.title != null) prod.put("name", ch.title);
        if (ch.description != null) prod.put("description", "<p>" + android.text.TextUtils.htmlEncode(ch.description) + "</p>");
        if (ch.price != null) prod.put("priceData", new JSONObject().put("price", ch.price));
        if (prod.length() > 0) StoreHttp.json("PATCH", API + "/stores/v1/products/" + cur.id, auth(), new JSONObject().put("product", prod));
        if (ch.stock != null) StoreHttp.json("PATCH", API + "/stores/v2/inventoryItems/product/" + cur.id, auth(), new JSONObject()
                .put("inventoryItem", new JSONObject().put("trackQuantity", true)
                        .put("variants", new JSONArray().put(new JSONObject().put("variantId", "00000000-0000-0000-0000-000000000000").put("quantity", ch.stock)))));
        return "Wix updated " + ch.describe() + " for " + cur.title + ".";
    }

    @Override public String createProduct(StoreModels.Product p) throws Exception {
        JSONObject prod = new JSONObject().put("name", p.title).put("productType", "physical").put("visible", false)
                .put("description", "<p>" + android.text.TextUtils.htmlEncode(p.description) + "</p>")
                .put("priceData", new JSONObject().put("price", p.price)).put("sku", p.sku);
        JSONObject r = StoreHttp.json("POST", API + "/stores/v1/products", auth(), new JSONObject().put("product", prod)).obj();
        return r.getJSONObject("product").optString("id") + " (hidden)";
    }

    private StoreModels.Order order(JSONObject o) {
        StoreModels.Order r = new StoreModels.Order();
        r.id = o.optString("id");
        r.number = o.optString("number", r.id);
        r.created = StoreHttp.time(o.optString("createdDate"));
        JSONObject ps = o.optJSONObject("priceSummary");
        if (ps != null && ps.optJSONObject("total") != null) r.total = StoreHttp.num(ps.optJSONObject("total").opt("amount"));
        r.currency = o.optString("currency", "USD");
        r.paymentRaw = o.optString("paymentStatus");
        r.payment = StoreModels.normPayment(r.paymentRaw);
        if ("NOT_PAID".equals(r.paymentRaw)) r.payment = StoreModels.PENDING;
        r.fulfillment = "FULFILLED".equals(o.optString("fulfillmentStatus")) ? "fulfilled" : "PARTIALLY_FULFILLED".equals(o.optString("fulfillmentStatus")) ? "partial" : "unfulfilled";
        r.canceled = "CANCELED".equals(o.optString("status"));
        JSONObject bi = o.optJSONObject("billingInfo");
        if (bi != null && bi.optJSONObject("contactDetails") != null)
            r.customer = (bi.optJSONObject("contactDetails").optString("firstName") + " " + bi.optJSONObject("contactDetails").optString("lastName")).trim();
        JSONObject buyer = o.optJSONObject("buyerInfo");
        if (buyer != null) r.customerEmail = buyer.optString("email");
        JSONArray li = o.optJSONArray("lineItems");
        if (li != null) for (int i = 0; i < li.length(); i++) {
            JSONObject l = li.optJSONObject(i);
            StoreModels.LineItem it = new StoreModels.LineItem();
            it.id = l.optString("id");
            JSONObject name = l.optJSONObject("productName");
            it.title = name == null ? "" : name.optString("original");
            it.qty = l.optInt("quantity", 1);
            JSONObject pr = l.optJSONObject("price");
            it.price = pr == null ? 0 : StoreHttp.num(pr.opt("amount"));
            JSONObject cat = l.optJSONObject("catalogReference");
            if (cat != null) it.productId = cat.optString("catalogItemId");
            r.items.add(it);
        }
        return r;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        JSONObject search = new JSONObject().put("search", new JSONObject()
                .put("filter", new JSONObject().put("createdDate", new JSONObject().put("$gte", StoreHttp.iso(System.currentTimeMillis() - days * 86400000L))))
                .put("cursorPaging", new JSONObject().put("limit", Math.min(100, max))));
        JSONArray a = StoreHttp.json("POST", API + "/ecom/v1/orders/search", auth(), search).obj().optJSONArray("orders");
        List<StoreModels.Order> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(order(a.getJSONObject(i)));
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception { return order(StoreHttp.get(API + "/ecom/v1/orders/" + id, auth()).obj().getJSONObject("order")); }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        StoreModels.Order full = o.items.isEmpty() ? orderDetail(o.id) : o;
        JSONArray items = new JSONArray();
        for (StoreModels.LineItem it : full.items) items.put(new JSONObject().put("id", it.id).put("quantity", it.qty));
        StoreHttp.json("POST", API + "/ecom/v1/fulfillments/orders/" + o.id + "/create-fulfillment", auth(), new JSONObject().put("fulfillment",
                new JSONObject().put("lineItems", items).put("trackingInfo", new JSONObject().put("trackingNumber", tracking).put("shippingProvider", carrier))));
        return "Wix added tracking " + tracking + " to order " + o.number + ".";
    }
}
