package com.snjackson.callvars;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 4.0: the built-in Practice store. A full store on the phone (SQLite) with sample data, so every agent module, the daily
 * cycle, approvals and reports work before the owner opens a real store. Practice store, no real money or customers.
 */
final class PracticeStore implements StoreConnector {
    static final String LABEL = "Practice store, no real money or customers";
    private final Context c;

    PracticeStore(Context c) { this.c = c.getApplicationContext(); }

    private SQLiteDatabase db() { return StoreDb.get(c).getWritableDatabase(); }

    @Override public String id() { return StorePlatforms.PRACTICE; }
    @Override public String name() { return "Practice store"; }
    @Override public boolean practice() { return true; }

    @Override public Map<StoreModels.Cap, String> caps() {
        Map<StoreModels.Cap, String> m = new EnumMap<>(StoreModels.Cap.class);
        for (StoreModels.Cap cap : StoreModels.Cap.values()) m.put(cap, "yes (practice)");
        m.put(StoreModels.Cap.REFUND, "yes (practice, no real money moves)");
        return m;
    }

    @Override public String test() {
        Cursor q = db().rawQuery("SELECT (SELECT COUNT(*) FROM p_products),(SELECT COUNT(*) FROM p_orders)", null);
        q.moveToFirst();
        String s = LABEL + ": " + q.getInt(0) + " products, " + q.getInt(1) + " orders.";
        q.close();
        return s;
    }

    static StoreModels.Product read(Cursor q) {
        StoreModels.Product p = new StoreModels.Product();
        p.id = String.valueOf(q.getLong(q.getColumnIndexOrThrow("id")));
        p.sku = q.getString(q.getColumnIndexOrThrow("sku"));
        p.title = q.getString(q.getColumnIndexOrThrow("title"));
        p.description = nz(q.getString(q.getColumnIndexOrThrow("description")));
        p.category = nz(q.getString(q.getColumnIndexOrThrow("category")));
        p.price = q.getDouble(q.getColumnIndexOrThrow("price"));
        p.cost = q.getDouble(q.getColumnIndexOrThrow("cost"));
        p.stock = q.getInt(q.getColumnIndexOrThrow("stock"));
        p.status = q.getInt(q.getColumnIndexOrThrow("planned")) == 1 ? "planned" : q.getString(q.getColumnIndexOrThrow("status"));
        p.updatedAt = q.getLong(q.getColumnIndexOrThrow("updated"));
        for (String s : nz(q.getString(q.getColumnIndexOrThrow("images"))).split("\n")) if (!s.trim().isEmpty()) p.images.add(s.trim());
        return p;
    }

    private static String nz(String s) { return s == null ? "" : s; }

    @Override public List<StoreModels.Product> listProducts(int max) {
        List<StoreModels.Product> out = new ArrayList<>();
        Cursor q = db().rawQuery("SELECT * FROM p_products ORDER BY planned DESC, title LIMIT " + max, null);
        while (q.moveToNext()) out.add(read(q));
        q.close();
        return out;
    }

    StoreModels.Product product(String id) {
        Cursor q = db().rawQuery("SELECT * FROM p_products WHERE id=?", new String[]{id});
        StoreModels.Product p = q.moveToFirst() ? read(q) : null;
        q.close();
        return p;
    }

    /** Add or edit one of the owner's own planned products (id empty = new). Returns its id. */
    String saveProduct(StoreModels.Product p, boolean planned) {
        ContentValues v = new ContentValues();
        v.put("title", p.title); v.put("description", p.description); v.put("category", p.category); v.put("price", p.price);
        v.put("cost", p.cost); v.put("stock", p.stock); v.put("images", String.join("\n", p.images));
        v.put("sku", p.sku.isEmpty() ? "MY-" + (System.currentTimeMillis() % 100000) : p.sku);
        v.put("updated", System.currentTimeMillis());
        if (p.id.isEmpty()) {
            v.put("planned", planned ? 1 : 0);
            v.put("created", System.currentTimeMillis());
            return String.valueOf(db().insert("p_products", null, v));
        }
        db().update("p_products", v, "id=?", new String[]{p.id});
        return p.id;
    }

    void deleteProduct(String id) { db().delete("p_products", "id=?", new String[]{id}); }

    @Override public String updateProduct(StoreModels.Product cur, StoreModels.ProductChange ch) {
        ContentValues v = new ContentValues();
        if (ch.title != null) v.put("title", ch.title);
        if (ch.description != null) v.put("description", ch.description);
        if (ch.category != null) v.put("category", ch.category);
        if (ch.images != null) v.put("images", String.join("\n", ch.images));
        if (ch.price != null) v.put("price", ch.price);
        if (ch.stock != null) v.put("stock", ch.stock);
        v.put("updated", System.currentTimeMillis());
        int n = db().update("p_products", v, "id=?", new String[]{cur.id});
        if (n != 1) throw new IllegalStateException("Practice product " + cur.id + " not found.");
        return "Practice store updated " + ch.describe() + " for " + cur.title + ".";
    }

    @Override public String createProduct(StoreModels.Product p) {
        StoreModels.Product copy = p;
        copy.id = "";
        return saveProduct(copy, false);
    }

    private StoreModels.Order order(Cursor q, boolean items) {
        StoreModels.Order o = new StoreModels.Order();
        o.id = String.valueOf(q.getLong(q.getColumnIndexOrThrow("id")));
        o.number = q.getString(q.getColumnIndexOrThrow("number"));
        o.customer = q.getString(q.getColumnIndexOrThrow("customer"));
        o.customerEmail = q.getString(q.getColumnIndexOrThrow("email"));
        o.created = q.getLong(q.getColumnIndexOrThrow("created"));
        o.total = q.getDouble(q.getColumnIndexOrThrow("total"));
        o.paymentRaw = q.getString(q.getColumnIndexOrThrow("payment"));
        double refunded = q.getDouble(q.getColumnIndexOrThrow("refunded"));
        o.payment = refunded > 0 ? (refunded >= o.total ? StoreModels.REFUNDED : StoreModels.PARTIAL_REFUND) : o.paymentRaw;
        o.fulfillment = q.getString(q.getColumnIndexOrThrow("fulfillment"));
        o.canceled = q.getInt(q.getColumnIndexOrThrow("canceled")) == 1;
        o.tracking = nz(q.getString(q.getColumnIndexOrThrow("tracking")));
        o.carrier = nz(q.getString(q.getColumnIndexOrThrow("carrier")));
        if (items) {
            Cursor i = db().rawQuery("SELECT i.id,i.product_id,i.title,i.qty,i.price,p.sku FROM p_items i LEFT JOIN p_products p ON p.id=i.product_id WHERE order_id=?",
                    new String[]{o.id});
            while (i.moveToNext()) {
                StoreModels.LineItem it = new StoreModels.LineItem();
                it.id = String.valueOf(i.getLong(0)); it.productId = String.valueOf(i.getLong(1)); it.title = i.getString(2);
                it.qty = i.getInt(3); it.price = i.getDouble(4); it.sku = nz(i.getString(5));
                o.items.add(it);
            }
            i.close();
        }
        return o;
    }

    @Override public List<StoreModels.Order> listOrders(int days, int max) {
        List<StoreModels.Order> out = new ArrayList<>();
        Cursor q = db().rawQuery("SELECT * FROM p_orders WHERE created>=? ORDER BY created DESC LIMIT " + max,
                new String[]{String.valueOf(System.currentTimeMillis() - days * 86400000L)});
        while (q.moveToNext()) out.add(order(q, true));
        q.close();
        return out;
    }

    @Override public StoreModels.Order orderDetail(String id) throws Exception {
        Cursor q = db().rawQuery("SELECT * FROM p_orders WHERE id=? OR number=?", new String[]{id, id});
        try {
            if (!q.moveToFirst()) throw new Exception("Practice order " + id + " not found.");
            return order(q, true);
        } finally { q.close(); }
    }

    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) {
        ContentValues v = new ContentValues();
        v.put("tracking", tracking); v.put("carrier", carrier); v.put("fulfillment", "fulfilled");
        db().update("p_orders", v, "id=?", new String[]{o.id});
        return "Practice order " + o.number + " marked shipped with " + carrier + " " + tracking + ".";
    }

    @Override public Map<String, Integer> inventory(List<StoreModels.Product> products) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (StoreModels.Product p : listProducts(500)) m.put(p.sku, p.stock);
        return m;
    }

    @Override public List<StoreModels.Message> listMessages(int max) {
        List<StoreModels.Message> out = new ArrayList<>();
        Cursor q = db().rawQuery("SELECT id,order_id,sender,subject,body,created,answered FROM p_messages ORDER BY answered, created DESC LIMIT " + max, null);
        while (q.moveToNext()) {
            StoreModels.Message m = new StoreModels.Message();
            m.id = String.valueOf(q.getLong(0)); m.orderId = nz(q.getString(1)); m.from = q.getString(2); m.subject = q.getString(3);
            m.body = q.getString(4); m.created = q.getLong(5); m.answered = q.getInt(6) == 1;
            out.add(m);
        }
        q.close();
        return out;
    }

    @Override public String reply(StoreModels.Message m, String text) {
        ContentValues v = new ContentValues();
        v.put("answered", 1); v.put("reply", text);
        db().update("p_messages", v, "id=?", new String[]{m.id});
        return "Practice reply saved for " + m.from + " (no real customer).";
    }

    @Override public String refund(StoreModels.Order o, double amount, String reason) {
        db().execSQL("UPDATE p_orders SET refunded=refunded+? WHERE id=?", new Object[]{amount, o.id});
        return "Practice refund of " + StoreModels.money(amount) + " recorded on order " + o.number + " (no real money moved).";
    }

    /** Adds a pretend new order, so the owner can watch the agent handle it. */
    String simulateOrder() {
        List<StoreModels.Product> ps = listProducts(100);
        if (ps.isEmpty()) return "Add a product first.";
        StoreModels.Product p = ps.get((int) (Math.random() * ps.size()));
        ContentValues o = new ContentValues();
        o.put("number", String.valueOf(2000 + (int) (Math.random() * 7000))); o.put("customer", "Practice Customer");
        o.put("email", "practice@example.com"); o.put("created", System.currentTimeMillis()); o.put("total", p.price);
        o.put("payment", Math.random() < 0.8 ? "paid" : "pending"); o.put("fulfillment", "unfulfilled");
        long oid = db().insert("p_orders", null, o);
        ContentValues it = new ContentValues();
        it.put("order_id", oid); it.put("product_id", Long.parseLong(p.id)); it.put("title", p.title); it.put("qty", 1); it.put("price", p.price);
        db().insert("p_items", null, it);
        if (p.stock > 0) db().execSQL("UPDATE p_products SET stock=stock-1 WHERE id=?", new Object[]{p.id});
        return "New practice order for " + p.title + " (" + StoreModels.money(p.price) + ").";
    }

    String simulateMessage(String from, String subject, String body) {
        ContentValues m = new ContentValues();
        m.put("order_id", ""); m.put("sender", from); m.put("subject", subject); m.put("body", body); m.put("created", System.currentTimeMillis());
        db().insert("p_messages", null, m);
        return "Practice message from " + from + " added.";
    }
}
