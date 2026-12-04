package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Amazon Selling Partner API (LWA refresh token; no AWS signing needed since 2023). Orders, listings, FBA inventory. */
final class AmazonConnector extends RestConnector {
    AmazonConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "yes (Listings Items search)", "EDIT_DESCRIPTION", "yes (product_description attribute)",
                "EDIT_CATEGORY", "no: Amazon assigns browse categories from the product type; change it in Seller Central",
                "EDIT_IMAGES", "limited: main image by public URL only", "EDIT_PRICE", "yes (purchasable offer)",
                "EDIT_INVENTORY", "yes for items you ship yourself; FBA stock is Amazon's", "CREATE_PRODUCT",
                "no: new Amazon listings need product-type attributes and brand rules; list them in Seller Central",
                "ORDERS", "yes", "PAYMENT_STATUS", "yes (Pending means Amazon hasn't authorized payment yet)",
                "TRACKING", "yes (confirm shipment)", "INVENTORY", "yes (FBA summaries + listing quantity)",
                "MESSAGES_READ", "no: Amazon doesn't let apps read buyer messages; use Buyer-Seller Messaging in Seller Central",
                "MESSAGES_REPLY", "no: only fixed Amazon message templates are allowed through the API",
                "REFUND", "no: refunds are issued in Seller Central (the agent asks your approval and tells you where)");
    }

    private String host() {
        String r = opt("region", "na").toLowerCase(Locale.ROOT);
        return "https://sellingpartnerapi-" + (r.equals("eu") || r.equals("fe") ? r : "na") + ".amazon.com";
    }

    private String mkt() { return opt("marketplace", "ATVPDKIKX0DER"); }

    private Map<String, String> auth() throws Exception {
        String t = cachedToken();
        if (t.isEmpty()) {
            JSONObject o = StoreHttp.call("POST", "https://api.amazon.com/auth/o2/token", null,
                    StoreHttp.form("grant_type", "refresh_token", "refresh_token", need("refresh_token"), "client_id", need("client_id"),
                            "client_secret", need("client_secret")), "application/x-www-form-urlencoded").obj();
            t = o.getString("access_token");
            cacheToken(t, o.optLong("expires_in", 3600));
        }
        return StoreHttp.h("x-amz-access-token", t);
    }

    private JSONObject get(String path) throws Exception { return StoreHttp.get(host() + path, auth()).obj(); }

    @Override public String test() throws Exception {
        JSONArray a = get("/sellers/v1/marketplaceParticipations").optJSONArray("payload");
        List<String> names = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject m = a.getJSONObject(i).optJSONObject("marketplace");
            if (m != null) names.add(m.optString("name"));
        }
        return "Connected to Amazon Seller Central: " + (names.isEmpty() ? "no marketplaces" : String.join(", ", names));
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONObject o = get("/listings/2021-08-01/items/" + StoreHttp.enc(need("seller_id")) + "?marketplaceIds=" + mkt()
                + "&includedData=summaries,attributes,offers,fulfillmentAvailability&pageSize=" + Math.min(20, max));
        JSONArray items = o.optJSONArray("items");
        List<StoreModels.Product> out = new ArrayList<>();
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            StoreModels.Product p = new StoreModels.Product();
            p.sku = it.optString("sku");
            p.id = p.sku;
            JSONArray sum = it.optJSONArray("summaries");
            if (sum != null && sum.length() > 0) {
                JSONObject s = sum.getJSONObject(0);
                p.title = s.optString("itemName");
                p.category = s.optString("productType");
                p.updatedAt = StoreHttp.time(s.optString("lastUpdatedDate"));
                JSONArray st = s.optJSONArray("status");
                p.status = st == null ? "" : st.join(",").replace("\"", "");
                JSONObject img = s.optJSONObject("mainImage");
                if (img != null) p.images.add(img.optString("link"));
                try { p.ext.put("product_type", s.optString("productType")); } catch (Exception ignored) { }
            }
            JSONObject attrs = it.optJSONObject("attributes");
            if (attrs != null && attrs.optJSONArray("product_description") != null)
                p.description = attrs.optJSONArray("product_description").optJSONObject(0).optString("value");
            JSONArray offers = it.optJSONArray("offers");
            if (offers != null && offers.length() > 0) {
                JSONObject pr = offers.getJSONObject(0).optJSONObject("price");
                if (pr != null) p.price = StoreHttp.num(pr.opt("amount"));
            }
            JSONArray fa = it.optJSONArray("fulfillmentAvailability");
            if (fa != null && fa.length() > 0) p.stock = fa.getJSONObject(0).optInt("quantity", -1);
            out.add(p);
        }
        return out;
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        String type = cur.ext.optString("product_type", opt("product_type", ""));
        if (type.isEmpty()) throw new Exception("Amazon needs the item's product type; refresh the product list first.");
        JSONArray patches = new JSONArray();
        String m = mkt();
        if (ch.description != null) patches.put(patch("/attributes/product_description",
                new JSONArray().put(new JSONObject().put("value", ch.description).put("marketplace_id", m))));
        if (ch.title != null) patches.put(patch("/attributes/item_name",
                new JSONArray().put(new JSONObject().put("value", ch.title).put("marketplace_id", m))));
        if (ch.price != null) patches.put(patch("/attributes/purchasable_offer", new JSONArray().put(new JSONObject()
                .put("marketplace_id", m).put("currency", cur.currency)
                .put("our_price", new JSONArray().put(new JSONObject().put("schedule", new JSONArray().put(new JSONObject().put("value_with_tax", ch.price))))))));
        if (ch.stock != null) patches.put(patch("/attributes/fulfillment_availability",
                new JSONArray().put(new JSONObject().put("fulfillment_channel_code", "DEFAULT").put("quantity", ch.stock))));
        if (ch.images != null && !ch.images.isEmpty()) patches.put(patch("/attributes/main_product_image_locator",
                new JSONArray().put(new JSONObject().put("media_location", ch.images.get(0)).put("marketplace_id", m))));
        if (patches.length() == 0) throw new Exception("Nothing Amazon can change in that request.");
        JSONObject r = StoreHttp.json("PATCH", host() + "/listings/2021-08-01/items/" + StoreHttp.enc(need("seller_id")) + "/" + StoreHttp.enc(cur.sku)
                + "?marketplaceIds=" + m, auth(), new JSONObject().put("productType", type).put("patches", patches)).obj();
        String status = r.optString("status");
        if (!"ACCEPTED".equalsIgnoreCase(status)) throw new Exception("Amazon did not accept it: " + Ui.clip(r.optJSONArray("issues") + "", 300));
        return "Amazon accepted the change to " + ch.describe() + " for " + cur.sku + " (it can take up to 15 minutes to show).";
    }

    private static JSONObject patch(String path, JSONArray value) throws Exception {
        return new JSONObject().put("op", "replace").put("path", path).put("value", value);
    }

    private StoreModels.Order order(JSONObject o) {
        StoreModels.Order r = new StoreModels.Order();
        r.id = o.optString("AmazonOrderId");
        r.number = r.id;
        r.created = StoreHttp.time(o.optString("PurchaseDate"));
        JSONObject t = o.optJSONObject("OrderTotal");
        if (t != null) { r.total = StoreHttp.num(t.opt("Amount")); r.currency = t.optString("CurrencyCode", "USD"); }
        String st = o.optString("OrderStatus");
        r.paymentRaw = st;
        r.payment = "Pending".equals(st) || "PendingAvailability".equals(st) ? StoreModels.PENDING : "Canceled".equals(st) ? StoreModels.UNKNOWN : StoreModels.PAID;
        r.canceled = "Canceled".equals(st);
        r.fulfillment = "Shipped".equals(st) ? "fulfilled" : "PartiallyShipped".equals(st) ? "partial" : "unfulfilled";
        if ("AFN".equals(o.optString("FulfillmentChannel"))) r.fulfillment = "Shipped".equals(st) ? "fulfilled" : "amazon_fulfills";
        r.customer = "Amazon buyer";
        try { r.raw = o.optString("LatestShipDate"); } catch (Exception ignored) { }
        return r;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        String after = StoreHttp.iso(System.currentTimeMillis() - days * 86400000L);
        JSONObject o = get("/orders/v0/orders?MarketplaceIds=" + mkt() + "&CreatedAfter=" + StoreHttp.enc(after) + "&MaxResultsPerPage=" + Math.min(100, max));
        JSONArray a = o.getJSONObject("payload").optJSONArray("Orders");
        List<StoreModels.Order> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(order(a.getJSONObject(i)));
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception {
        StoreModels.Order r = order(get("/orders/v0/orders/" + StoreHttp.enc(id)).getJSONObject("payload"));
        JSONArray items = get("/orders/v0/orders/" + StoreHttp.enc(id) + "/orderItems").getJSONObject("payload").optJSONArray("OrderItems");
        if (items != null) for (int i = 0; i < items.length(); i++) {
            JSONObject l = items.getJSONObject(i);
            StoreModels.LineItem it = new StoreModels.LineItem();
            it.id = l.optString("OrderItemId");
            it.sku = l.optString("SellerSKU");
            it.title = l.optString("Title");
            it.qty = l.optInt("QuantityOrdered", 1);
            JSONObject ip = l.optJSONObject("ItemPrice");
            it.price = ip == null ? 0 : StoreHttp.num(ip.opt("Amount")) / Math.max(1, it.qty);
            r.items.add(it);
        }
        return r;
    }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        StoreModels.Order full = o.items.isEmpty() ? orderDetail(o.id) : o;
        JSONArray items = new JSONArray();
        for (StoreModels.LineItem it : full.items) items.put(new JSONObject().put("orderItemId", it.id).put("quantity", it.qty));
        JSONObject body = new JSONObject().put("marketplaceId", mkt()).put("packageDetail", new JSONObject()
                .put("packageReferenceId", "1").put("carrierCode", carrier).put("trackingNumber", tracking)
                .put("shipDate", StoreHttp.iso(System.currentTimeMillis())).put("orderItems", items));
        StoreHttp.Resp r = StoreHttp.json("POST", host() + "/orders/v0/orders/" + StoreHttp.enc(o.id) + "/shipmentConfirmation", auth(), body);
        return "Amazon confirmed shipment of order " + o.id + " (HTTP " + r.code + ").";
    }

    @Override public Map<String, Integer> inventory(List<StoreModels.Product> products) throws Exception {
        Map<String, Integer> m = super.inventory(products);
        try {
            JSONObject o = get("/fba/inventory/v1/summaries?granularityType=Marketplace&granularityId=" + mkt() + "&marketplaceIds=" + mkt() + "&details=false");
            JSONArray s = o.getJSONObject("payload").optJSONArray("inventorySummaries");
            if (s != null) for (int i = 0; i < s.length(); i++) {
                JSONObject x = s.getJSONObject(i);
                m.put(x.optString("sellerSku") + " (FBA)", x.optInt("totalQuantity"));
            }
        } catch (Exception ignored) {
            // Not an FBA seller, or no FBA role: the listing quantities above are what there is.
        }
        return m;
    }
}
