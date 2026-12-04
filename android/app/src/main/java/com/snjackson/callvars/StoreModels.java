package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 4.0 store agent: the shapes every store connector speaks (products, orders, messages, changes), so the agent modules,
 * the daily cycle and the screens work the same against the Practice store and any real platform.
 */
final class StoreModels {
    private StoreModels() {}

    /** What a connector can do. Each connector says "yes", "limited: why" or "no: why" for each. */
    enum Cap {
        TEST("Test connection"),
        PRODUCTS("List products"),
        EDIT_DESCRIPTION("Edit descriptions"),
        EDIT_CATEGORY("Edit categories / tags"),
        EDIT_IMAGES("Edit images"),
        EDIT_PRICE("Change prices"),
        EDIT_INVENTORY("Set stock levels"),
        CREATE_PRODUCT("Create products (move practice products)"),
        ORDERS("List orders"),
        PAYMENT_STATUS("Payment status"),
        TRACKING("Add tracking / mark shipped"),
        INVENTORY("Inventory levels"),
        MESSAGES_READ("Read customer messages"),
        MESSAGES_REPLY("Reply to customers"),
        REFUND("Refunds (always need your approval)");

        final String label;
        Cap(String label) { this.label = label; }
    }

    /** Thrown when a platform's API can't do something; the text says why, so nothing is reported as done. */
    static final class Unsupported extends Exception {
        Unsupported(String why) { super(why); }
    }

    static final class Product {
        String id = "", sku = "", title = "", description = "", category = "", status = "active";
        double price, cost;            // cost is the owner's unit cost (local), 0 when unknown
        int stock = -1;                // -1 = not tracked / unknown
        long updatedAt;                // ms, 0 when unknown
        String currency = "USD";
        final List<String> images = new ArrayList<>();
        /** Platform ids needed for updates (variant id, inventory item id, offer id, version...). */
        JSONObject ext = new JSONObject();

        String line() {
            return String.format(Locale.US, "%s  $%.2f  %s  [%s]", title, price,
                    stock < 0 ? "stock ?" : "stock " + stock, category.isEmpty() ? "no category" : category);
        }

        JSONObject json() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id).put("sku", sku).put("title", title).put("description", Ui.clip(description, 400)).put("category", category)
                        .put("price", price).put("cost", cost).put("stock", stock).put("status", status).put("images", images.size());
            } catch (Exception ignored) { }
            return o;
        }
    }

    static final class LineItem {
        String id = "", sku = "", productId = "", title = "";
        int qty = 1;
        double price;
    }

    /** Normalized payment states; raw keeps the platform's own word. */
    static final String PAID = "paid", PENDING = "pending", FAILED = "failed", REFUNDED = "refunded", PARTIAL_REFUND = "partially_refunded",
            UNKNOWN = "unknown";

    static final class Order {
        String id = "", number = "", customer = "", customerEmail = "", currency = "USD";
        String payment = UNKNOWN, paymentRaw = "", fulfillment = "unfulfilled", tracking = "", carrier = "", raw = "";
        boolean canceled;
        long created;                  // ms
        double total;
        final List<LineItem> items = new ArrayList<>();
        private JSONObject ext;

        /** Platform ids needed later (version, payment id, fulfillment uid...). */
        JSONObject ext() { if (ext == null) ext = new JSONObject(); return ext; }

        boolean shipped() { return "fulfilled".equals(fulfillment) || "shipped".equals(fulfillment); }

        String line() {
            return String.format(Locale.US, "#%s  %s  $%.2f  %s, %s%s", number.isEmpty() ? id : number, customer.isEmpty() ? "customer" : customer,
                    total, payment, canceled ? "canceled" : fulfillment, tracking.isEmpty() ? "" : "  track " + tracking);
        }

        JSONObject json() {
            JSONObject o = new JSONObject();
            try {
                JSONArray li = new JSONArray();
                for (LineItem i : items) li.put(new JSONObject().put("title", i.title).put("qty", i.qty).put("price", i.price));
                o.put("id", id).put("number", number).put("customer", customer).put("total", total).put("payment", payment)
                        .put("payment_raw", paymentRaw).put("fulfillment", fulfillment).put("canceled", canceled)
                        .put("created", new java.util.Date(created).toString()).put("tracking", tracking).put("items", li);
            } catch (Exception ignored) { }
            return o;
        }
    }

    static final class Message {
        String id = "", orderId = "", from = "", subject = "", body = "";
        long created;
        boolean answered;
    }

    /** A change to one product; null fields stay as they are. */
    static final class ProductChange {
        String description, category, title;
        List<String> images;
        Double price;
        Integer stock;

        boolean empty() { return description == null && category == null && title == null && images == null && price == null && stock == null; }

        JSONObject json() {
            JSONObject o = new JSONObject();
            try {
                if (title != null) o.put("title", title);
                if (description != null) o.put("description", description);
                if (category != null) o.put("category", category);
                if (images != null) o.put("images", new JSONArray(images));
                if (price != null) o.put("price", price);
                if (stock != null) o.put("stock", stock);
            } catch (Exception ignored) { }
            return o;
        }

        static ProductChange from(JSONObject o) {
            ProductChange c = new ProductChange();
            if (o.has("title")) c.title = o.optString("title");
            if (o.has("description")) c.description = o.optString("description");
            if (o.has("category")) c.category = o.optString("category");
            if (o.has("price") && !o.isNull("price")) c.price = o.optDouble("price");
            if (o.has("stock") && !o.isNull("stock")) c.stock = o.optInt("stock");
            JSONArray im = o.optJSONArray("images");
            if (im != null) { c.images = new ArrayList<>(); for (int i = 0; i < im.length(); i++) c.images.add(im.optString(i)); }
            return c;
        }

        String describe() {
            List<String> p = new ArrayList<>();
            if (title != null) p.add("title");
            if (description != null) p.add("description");
            if (category != null) p.add("category \u201C" + category + "\u201D");
            if (images != null) p.add(images.size() + " image(s)");
            if (price != null) p.add(String.format(Locale.US, "price $%.2f", price));
            if (stock != null) p.add("stock " + stock);
            return String.join(", ", p);
        }
    }

    static String money(double v) { return String.format(Locale.US, "$%,.2f", v); }

    static String normPayment(String raw) {
        String r = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        if (r.contains("partial") && r.contains("refund")) return PARTIAL_REFUND;
        if (r.contains("refund")) return REFUNDED;
        if (r.contains("fail") || r.contains("declin") || r.contains("void")) return FAILED;
        if (r.equals("paid") || r.contains("captured") || r.contains("complete") || r.equals("processing") || r.equals("true"))
            return PAID;
        if (r.contains("pend") || r.contains("authoriz") || r.contains("unpaid") || r.contains("not_paid") || r.contains("await")
                || r.contains("on-hold") || r.equals("false") || r.equals("open")) return PENDING;
        return r.isEmpty() ? UNKNOWN : UNKNOWN;
    }
}
