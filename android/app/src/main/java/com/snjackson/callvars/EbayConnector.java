package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** eBay Sell APIs (Inventory, Fulfillment, Account) and the Commerce Message API, with a user refresh token. */
final class EbayConnector extends RestConnector {
    private static final String API = "https://api.ebay.com";
    private static final String SCOPES = "https://api.ebay.com/oauth/api_scope/sell.inventory https://api.ebay.com/oauth/api_scope/sell.fulfillment "
            + "https://api.ebay.com/oauth/api_scope/sell.account https://api.ebay.com/oauth/api_scope/commerce.message";

    EbayConnector(Context c, StorePlatforms.Platform p) { super(c, p); }

    @Override public Map<StoreModels.Cap, String> caps() {
        return capMap("TEST", "yes", "PRODUCTS", "limited: only items managed with the Inventory API (not older listings made on the website)",
                "EDIT_DESCRIPTION", "yes", "EDIT_CATEGORY", "limited: changes the offer's eBay category ID (give a number)",
                "EDIT_IMAGES", "yes (public image URLs)", "EDIT_PRICE", "yes", "EDIT_INVENTORY", "yes",
                "CREATE_PRODUCT", "limited: needs your business policy IDs and location key in setup; creates and publishes an offer",
                "ORDERS", "yes", "PAYMENT_STATUS", "yes", "TRACKING", "yes", "INVENTORY", "yes",
                "MESSAGES_READ", "yes (Message API, member conversations)", "MESSAGES_REPLY", "yes",
                "REFUND", "no: issue refunds in Seller Hub (the agent asks your approval and tells you where)");
    }

    private String mkt() { return opt("marketplace", "EBAY_US"); }

    private Map<String, String> auth() throws Exception {
        String t = cachedToken();
        if (t.isEmpty()) {
            JSONObject o = StoreHttp.call("POST", API + "/identity/v1/oauth2/token",
                    StoreHttp.h("Authorization", StoreHttp.basic(need("client_id"), need("client_secret"))),
                    StoreHttp.form("grant_type", "refresh_token", "refresh_token", need("refresh_token"), "scope", SCOPES),
                    "application/x-www-form-urlencoded").obj();
            t = o.getString("access_token");
            cacheToken(t, o.optLong("expires_in", 7200));
        }
        return StoreHttp.h("Authorization", "Bearer " + t, "Content-Language", "en-US", "X-EBAY-C-MARKETPLACE-ID", mkt());
    }

    private JSONObject get(String path) throws Exception { return StoreHttp.get(API + path, auth()).obj(); }

    @Override public String test() throws Exception {
        JSONObject o = get("/sell/account/v1/privilege");
        JSONObject lim = o.optJSONObject("sellingLimit");
        return "Connected to eBay" + (o.optBoolean("sellerRegistrationCompleted") ? " (seller registration complete)" : " (seller registration not finished)")
                + (lim == null ? "" : ", selling limit " + lim.optInt("quantity") + " items");
    }

    @Override public List<StoreModels.Product> listProducts(int max) throws Exception {
        JSONArray a = get("/sell/inventory/v1/inventory_item?limit=" + Math.min(100, max)).optJSONArray("inventoryItems");
        List<StoreModels.Product> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject it = a.getJSONObject(i);
            StoreModels.Product p = new StoreModels.Product();
            p.sku = it.optString("sku");
            p.id = p.sku;
            JSONObject prod = it.optJSONObject("product");
            if (prod != null) {
                p.title = prod.optString("title");
                p.description = StoreHttp.stripHtml(prod.optString("description"));
                JSONArray im = prod.optJSONArray("imageUrls");
                if (im != null) for (int k = 0; k < im.length(); k++) p.images.add(im.optString(k));
            }
            JSONObject av = it.optJSONObject("availability");
            if (av != null && av.optJSONObject("shipToLocationAvailability") != null)
                p.stock = av.optJSONObject("shipToLocationAvailability").optInt("quantity", -1);
            try {
                JSONArray offers = get("/sell/inventory/v1/offer?sku=" + StoreHttp.enc(p.sku)).optJSONArray("offers");
                if (offers != null && offers.length() > 0) {
                    JSONObject of = offers.getJSONObject(0);
                    p.ext.put("offer_id", of.optString("offerId"));
                    p.category = of.optString("categoryId");
                    p.status = of.optString("status").toLowerCase(Locale.ROOT);
                    JSONObject ps = of.optJSONObject("pricingSummary");
                    if (ps != null && ps.optJSONObject("price") != null) p.price = StoreHttp.num(ps.optJSONObject("price").opt("value"));
                }
            } catch (Exception ignored) { }
            out.add(p);
        }
        return out;
    }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) throws Exception {
        check(ch);
        List<String> done = new ArrayList<>();
        if (ch.title != null || ch.description != null || ch.images != null || ch.stock != null) {
            JSONObject item = get("/sell/inventory/v1/inventory_item/" + StoreHttp.enc(cur.sku));
            JSONObject prod = item.optJSONObject("product");
            if (prod == null) { prod = new JSONObject(); item.put("product", prod); }
            if (ch.title != null) prod.put("title", ch.title);
            if (ch.description != null) prod.put("description", ch.description);
            if (ch.images != null) prod.put("imageUrls", new JSONArray(ch.images));
            if (ch.stock != null) item.put("availability", new JSONObject().put("shipToLocationAvailability", new JSONObject().put("quantity", ch.stock)));
            item.remove("sku");
            item.remove("locale");
            StoreHttp.json("PUT", API + "/sell/inventory/v1/inventory_item/" + StoreHttp.enc(cur.sku), auth(), item);
            done.add("item");
        }
        if (ch.price != null || ch.category != null) {
            String offerId = cur.ext.optString("offer_id");
            if (offerId.isEmpty()) throw new Exception("This eBay item has no offer to change.");
            JSONObject of = get("/sell/inventory/v1/offer/" + offerId);
            if (ch.price != null) of.put("pricingSummary", new JSONObject().put("price", new JSONObject().put("value", String.format(Locale.US, "%.2f", ch.price)).put("currency", cur.currency)));
            if (ch.category != null) {
                if (!ch.category.matches("\\d+")) throw new Exception("eBay categories are numeric category IDs.");
                of.put("categoryId", ch.category);
            }
            for (String k : new String[]{"offerId", "sku", "marketplaceId", "format", "status", "listing"}) of.remove(k);
            StoreHttp.json("PUT", API + "/sell/inventory/v1/offer/" + offerId, auth(), of);
            done.add("offer");
        }
        return "eBay updated " + ch.describe() + " for " + cur.sku + " (" + String.join(" and ", done) + ").";
    }

    @Override public String createProduct(StoreModels.Product p) throws Exception {
        String sku = p.sku.isEmpty() ? "CV-" + Math.abs(p.title.hashCode()) : p.sku;
        JSONArray imgs = new JSONArray();
        for (String s : p.images) if (s.startsWith("http")) imgs.put(s);
        if (imgs.length() == 0) throw new Exception("eBay needs at least one public image URL for " + p.title + ".");
        JSONObject item = new JSONObject().put("condition", "NEW")
                .put("availability", new JSONObject().put("shipToLocationAvailability", new JSONObject().put("quantity", Math.max(1, p.stock))))
                .put("product", new JSONObject().put("title", p.title).put("description", p.description).put("imageUrls", imgs));
        StoreHttp.json("PUT", API + "/sell/inventory/v1/inventory_item/" + StoreHttp.enc(sku), auth(), item);
        JSONObject offer = new JSONObject().put("sku", sku).put("marketplaceId", mkt()).put("format", "FIXED_PRICE")
                .put("availableQuantity", Math.max(1, p.stock)).put("categoryId", need("category_id")).put("listingDescription", p.description)
                .put("merchantLocationKey", need("location_key"))
                .put("listingPolicies", new JSONObject().put("fulfillmentPolicyId", need("fulfillment_policy"))
                        .put("paymentPolicyId", need("payment_policy")).put("returnPolicyId", need("return_policy")))
                .put("pricingSummary", new JSONObject().put("price", new JSONObject().put("value", String.format(Locale.US, "%.2f", p.price)).put("currency", "USD")));
        String offerId = StoreHttp.json("POST", API + "/sell/inventory/v1/offer", auth(), offer).obj().getString("offerId");
        String listing = StoreHttp.json("POST", API + "/sell/inventory/v1/offer/" + offerId + "/publish", auth(), new JSONObject()).obj().optString("listingId");
        return sku + " (eBay listing " + listing + ")";
    }

    private StoreModels.Order order(JSONObject o) {
        StoreModels.Order r = new StoreModels.Order();
        r.id = o.optString("orderId");
        r.number = r.id;
        r.created = StoreHttp.time(o.optString("creationDate"));
        JSONObject ps = o.optJSONObject("pricingSummary");
        if (ps != null && ps.optJSONObject("total") != null) { r.total = StoreHttp.num(ps.optJSONObject("total").opt("value")); r.currency = ps.optJSONObject("total").optString("currency", "USD"); }
        r.paymentRaw = o.optString("orderPaymentStatus");
        r.payment = StoreModels.normPayment(r.paymentRaw);
        String fs = o.optString("orderFulfillmentStatus");
        r.fulfillment = "FULFILLED".equals(fs) ? "fulfilled" : "IN_PROGRESS".equals(fs) ? "partial" : "unfulfilled";
        JSONObject cs = o.optJSONObject("cancelStatus");
        r.canceled = cs != null && "CANCELED".equals(cs.optString("cancelState"));
        JSONObject buyer = o.optJSONObject("buyer");
        if (buyer != null) r.customer = buyer.optString("username");
        JSONArray li = o.optJSONArray("lineItems");
        if (li != null) for (int i = 0; i < li.length(); i++) {
            JSONObject l = li.optJSONObject(i);
            StoreModels.LineItem it = new StoreModels.LineItem();
            it.id = l.optString("lineItemId");
            it.sku = l.optString("sku");
            it.title = l.optString("title");
            it.qty = l.optInt("quantity", 1);
            JSONObject c = l.optJSONObject("lineItemCost");
            it.price = c == null ? 0 : StoreHttp.num(c.opt("value")) / Math.max(1, it.qty);
            r.items.add(it);
        }
        return r;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) throws Exception {
        String after = StoreHttp.iso(System.currentTimeMillis() - days * 86400000L);
        JSONArray a = get("/sell/fulfillment/v1/order?limit=" + Math.min(200, max) + "&filter=" + StoreHttp.enc("creationdate:[" + after + "..]")).optJSONArray("orders");
        List<StoreModels.Order> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(order(a.getJSONObject(i)));
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception { return order(get("/sell/fulfillment/v1/order/" + StoreHttp.enc(id))); }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception {
        StoreModels.Order full = o.items.isEmpty() ? orderDetail(o.id) : o;
        JSONArray items = new JSONArray();
        for (StoreModels.LineItem it : full.items) items.put(new JSONObject().put("lineItemId", it.id).put("quantity", it.qty));
        JSONObject body = new JSONObject().put("lineItems", items).put("shippedDate", StoreHttp.iso(System.currentTimeMillis()))
                .put("shippingCarrierCode", carrier.toUpperCase(Locale.ROOT).replace(" ", "_")).put("trackingNumber", tracking);
        StoreHttp.Resp r = StoreHttp.json("POST", API + "/sell/fulfillment/v1/order/" + StoreHttp.enc(o.id) + "/shipping_fulfillment", auth(), body);
        return "eBay recorded shipment for order " + o.id + " (HTTP " + r.code + ").";
    }

    @Override public List<StoreModels.Message> listMessages(int max) throws Exception {
        JSONArray a = get("/commerce/message/v1/conversation?conversation_type=FROM_MEMBERS&limit=" + Math.min(50, max)).optJSONArray("conversations");
        List<StoreModels.Message> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject c = a.getJSONObject(i);
            StoreModels.Message m = new StoreModels.Message();
            m.id = c.optString("conversationId");
            m.subject = c.optString("conversationTitle");
            JSONObject latest = c.optJSONObject("latestMessage");
            if (latest != null) {
                m.from = latest.optString("senderUsername");
                m.body = latest.optString("messageBody");
                m.created = StoreHttp.time(latest.optString("createdDate"));
            }
            m.answered = c.optInt("unreadCount", 0) == 0;
            out.add(m);
        }
        return out;
    }

    @Override public String reply(StoreModels.Message m, String text) throws Exception {
        JSONObject r = StoreHttp.json("POST", API + "/commerce/message/v1/send_message", auth(),
                new JSONObject().put("conversationId", m.id).put("messageText", text)).obj();
        return "eBay sent the reply to " + (m.from.isEmpty() ? "the buyer" : m.from) + (r.has("messageId") ? " (message " + r.optString("messageId") + ")" : "") + ".";
    }
}
