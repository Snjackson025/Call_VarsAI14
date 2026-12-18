package com.snjackson.callvars;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.Random;

/**
 * 4.0: on-phone SQLite for the store agent. Practice store tables (p_*), plus the owner's own business records that work with
 * any store: suppliers and their prices, product costs, expenses, the approval queue, the action log, daily reports and drafts.
 */
final class StoreDb extends SQLiteOpenHelper {
    private static StoreDb instance;

    static synchronized StoreDb get(Context c) {
        if (instance == null) instance = new StoreDb(c.getApplicationContext());
        return instance;
    }

    private StoreDb(Context c) { super(c, "store_agent.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE p_products(id INTEGER PRIMARY KEY AUTOINCREMENT, sku TEXT, title TEXT, description TEXT, category TEXT, "
                + "price REAL, cost REAL, stock INTEGER, images TEXT DEFAULT '', status TEXT DEFAULT 'active', planned INTEGER DEFAULT 0, "
                + "updated INTEGER, created INTEGER)");
        db.execSQL("CREATE TABLE p_orders(id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT, customer TEXT, email TEXT, created INTEGER, "
                + "total REAL, payment TEXT, fulfillment TEXT, canceled INTEGER DEFAULT 0, tracking TEXT DEFAULT '', carrier TEXT DEFAULT '', "
                + "refunded REAL DEFAULT 0)");
        db.execSQL("CREATE TABLE p_items(id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER, product_id INTEGER, title TEXT, qty INTEGER, price REAL)");
        db.execSQL("CREATE TABLE p_messages(id INTEGER PRIMARY KEY AUTOINCREMENT, order_id TEXT, sender TEXT, subject TEXT, body TEXT, "
                + "created INTEGER, answered INTEGER DEFAULT 0, reply TEXT DEFAULT '')");
        db.execSQL("CREATE TABLE suppliers(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, contact TEXT, lead_days INTEGER, min_order REAL, notes TEXT, practice INTEGER DEFAULT 0)");
        db.execSQL("CREATE TABLE supplier_prices(id INTEGER PRIMARY KEY AUTOINCREMENT, supplier_id INTEGER, product TEXT, unit_cost REAL, "
                + "ship_per_unit REAL, min_qty INTEGER, updated INTEGER)");
        db.execSQL("CREATE TABLE costs(store TEXT, sku TEXT, cost REAL, PRIMARY KEY(store, sku))");
        db.execSQL("CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT, store TEXT, day INTEGER, category TEXT, amount REAL, note TEXT)");
        db.execSQL("CREATE TABLE approvals(id INTEGER PRIMARY KEY AUTOINCREMENT, store TEXT, kind TEXT, title TEXT, details TEXT, payload TEXT, "
                + "status TEXT DEFAULT 'pending', created INTEGER, decided INTEGER, result TEXT DEFAULT '')");
        db.execSQL("CREATE TABLE action_log(id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER, store TEXT, actor TEXT, action TEXT, target TEXT, ok INTEGER, result TEXT)");
        db.execSQL("CREATE TABLE reports(id INTEGER PRIMARY KEY AUTOINCREMENT, store TEXT, day TEXT, created INTEGER, text TEXT, json TEXT)");
        db.execSQL("CREATE TABLE drafts(id INTEGER PRIMARY KEY AUTOINCREMENT, store TEXT, kind TEXT, product_id TEXT, title TEXT, body TEXT, "
                + "images TEXT DEFAULT '', created INTEGER, status TEXT DEFAULT 'draft')");
        seed(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) { }

    // ---------- Practice store sample data ----------

    private static final String[][] PRODUCTS = {
            // title, category, price, cost, stock, description
            {"Bamboo Phone Stand", "Phone accessories", "18.99", "4.10", "42", "Adjustable bamboo stand for phones and small tablets."},
            {"Magnetic Car Mount", "Phone accessories", "24.99", "6.80", "7", "Strong magnet mount for the dashboard vent."},
            {"USB-C Fast Charger 30W", "Chargers", "21.99", "7.25", "65", "30 watt wall charger."},
            {"Braided USB-C Cable 6ft", "Chargers", "12.99", "2.40", "120", "Cable."},
            {"LED Ring Light 10in", "Creator gear", "34.99", "13.50", "3", "Ring light with tripod and phone holder, three color modes."},
            {"Wireless Lavalier Mic", "Creator gear", "39.99", "16.00", "18", "Clip-on wireless microphone for phones, 20 hour battery."},
            {"Silicone Watch Band", "Wearables", "14.99", "2.10", "0", "Soft band for smart watches."},
            {"Screen Cleaning Kit", "Phone accessories", "9.99", "1.60", "88", "Spray and microfiber cloth."},
            {"Portable Power Bank 10000mAh", "Chargers", "29.99", "11.20", "25", "Slim power bank that charges two devices at once."},
            {"Mini Tripod with Remote", "Creator gear", "19.99", "5.90", "12", ""},
    };

    private static final String[] NAMES = {"Ava Brooks", "Marcus Lee", "Jasmine Cole", "Tyrell Hayes", "Nina Patel", "Owen Ward",
            "Keisha Grant", "Luis Ortega", "Emily Chen", "Darnell Price", "Sofia Rossi", "Andre Miles"};

    private void seed(SQLiteDatabase db) {
        long now = System.currentTimeMillis(), day = 86400000L;
        db.beginTransaction();
        try {
            for (int i = 0; i < PRODUCTS.length; i++) {
                String[] p = PRODUCTS[i];
                ContentValues v = new ContentValues();
                v.put("sku", "PS-" + (101 + i));
                v.put("title", p[0]); v.put("category", p[1]); v.put("price", Double.parseDouble(p[2])); v.put("cost", Double.parseDouble(p[3]));
                v.put("stock", Integer.parseInt(p[4])); v.put("description", p[5]);
                v.put("updated", now - (i % 3 == 0 ? 200 : 20 + i) * day);
                v.put("created", now - 240 * day);
                db.insert("p_products", null, v);
            }
            Random r = new Random(40);
            int n = 1001;
            for (int d = 44; d >= 0; d--) {
                int count = 1 + r.nextInt(d < 7 ? 4 : 3);
                for (int k = 0; k < count; k++) {
                    long created = now - d * day - r.nextInt(12) * 3600000L;
                    ContentValues o = new ContentValues();
                    o.put("number", String.valueOf(n++));
                    o.put("customer", NAMES[r.nextInt(NAMES.length)]);
                    o.put("email", "customer" + r.nextInt(500) + "@example.com");
                    o.put("created", created);
                    String pay = "paid";
                    int roll = r.nextInt(40);
                    if (roll == 0) pay = "failed";
                    else if (roll < 3) pay = "pending";
                    boolean canceled = roll == 5;
                    String ful = d > 3 ? "fulfilled" : "unfulfilled";
                    if (roll == 7 || roll == 8) ful = "unfulfilled";   // late orders the agent should flag
                    o.put("payment", pay);
                    o.put("fulfillment", canceled || !"paid".equals(pay) ? "unfulfilled" : ful);
                    o.put("canceled", canceled ? 1 : 0);
                    if ("fulfilled".equals(ful) && "paid".equals(pay) && !canceled) { o.put("tracking", "9400" + (100000000 + r.nextInt(899999999))); o.put("carrier", "USPS"); }
                    long oid = db.insert("p_orders", null, o);
                    int lines = 1 + (r.nextInt(4) == 0 ? 1 : 0);
                    double total = 0;
                    for (int l = 0; l < lines; l++) {
                        int pi = pick(r);
                        String[] p = PRODUCTS[pi];
                        int q = 1 + (r.nextInt(6) == 0 ? 1 : 0);
                        double price = Double.parseDouble(p[2]);
                        ContentValues it = new ContentValues();
                        it.put("order_id", oid); it.put("product_id", pi + 1); it.put("title", p[0]); it.put("qty", q); it.put("price", price);
                        db.insert("p_items", null, it);
                        total += price * q;
                    }
                    ContentValues t = new ContentValues();
                    t.put("total", Math.round(total * 100) / 100.0);
                    db.update("p_orders", t, "id=?", new String[]{String.valueOf(oid)});
                }
            }
            // A suspicious-looking order: big, new customer, several in a row.
            for (int k = 0; k < 3; k++) {
                ContentValues o = new ContentValues();
                o.put("number", String.valueOf(n++)); o.put("customer", "J. Smith"); o.put("email", "fastbuyer" + k + "@example.net");
                o.put("created", now - 5 * 3600000L + k * 600000L); o.put("total", 399.80); o.put("payment", "paid"); o.put("fulfillment", "unfulfilled");
                long oid = db.insert("p_orders", null, o);
                ContentValues it = new ContentValues();
                it.put("order_id", oid); it.put("product_id", 6); it.put("title", PRODUCTS[5][0]); it.put("qty", 10); it.put("price", 39.98);
                db.insert("p_items", null, it);
            }
            String[][] msgs = {
                    {"1040", "Ava Brooks", "Where is my order?", "Hi, I ordered the phone stand last week. When will it arrive?"},
                    {"", "Marcus Lee", "Question about the charger", "Does the 30W charger work with an iPhone 15?"},
                    {"1031", "Jasmine Cole", "Item arrived broken", "The ring light came cracked and doesn't turn on. I want a refund."},
                    {"", "Nina Patel", "Bulk order", "Do you offer a discount if I buy 50 cables for my shop?"},
                    {"1022", "Owen Ward", "Chargeback", "I didn't authorize this purchase. I'm disputing it with my bank."},
                    {"", "Emily Chen", "Shipping to Canada?", "Do you ship to Canada and how long does it take?"},
                    {"1045", "Luis Ortega", "Change address", "Can I change the shipping address on my order before it ships?"},
                    {"", "Keisha Grant", "Thank you!", "Love the mic, works great for my videos. Thanks!"},
            };
            for (int i = 0; i < msgs.length; i++) {
                ContentValues m = new ContentValues();
                m.put("order_id", msgs[i][0]); m.put("sender", msgs[i][1]); m.put("subject", msgs[i][2]); m.put("body", msgs[i][3]);
                m.put("created", now - (i + 1) * 5 * 3600000L);
                db.insert("p_messages", null, m);
            }
            String[][] sup = {
                    {"Shenzhen Gadget Co. (sample)", "sales@example-supplier.com", "14", "200", "Ships by sea, cheapest per unit"},
                    {"US Wholesale Tech (sample)", "orders@example-wholesale.com", "4", "100", "Fast domestic shipping"},
                    {"Creator Supply Direct (sample)", "hello@example-creator.com", "7", "150", "Ring lights and mics"},
            };
            for (int i = 0; i < sup.length; i++) {
                ContentValues s = new ContentValues();
                s.put("name", sup[i][0]); s.put("contact", sup[i][1]); s.put("lead_days", Integer.parseInt(sup[i][2]));
                s.put("min_order", Double.parseDouble(sup[i][3])); s.put("notes", sup[i][4]); s.put("practice", 1);
                long sid = db.insert("suppliers", null, s);
                for (int pi = 0; pi < PRODUCTS.length; pi++) {
                    if (i == 2 && !PRODUCTS[pi][1].equals("Creator gear")) continue;
                    double base = Double.parseDouble(PRODUCTS[pi][3]);
                    ContentValues sp = new ContentValues();
                    sp.put("supplier_id", sid); sp.put("product", PRODUCTS[pi][0]);
                    sp.put("unit_cost", Math.round(base * (i == 0 ? 0.85 : i == 1 ? 1.15 : 0.95) * 100) / 100.0);
                    sp.put("ship_per_unit", i == 0 ? 1.10 : i == 1 ? 0.45 : 0.70);
                    sp.put("min_qty", i == 0 ? 100 : 20); sp.put("updated", now);
                    db.insert("supplier_prices", null, sp);
                }
            }
            String[][] exp = {{"Platform plan", "39"}, {"Ads", "120"}, {"Packaging", "45"}, {"Shipping labels", "160"}, {"Apps and tools", "20"}};
            for (int m = 0; m < 2; m++)
                for (String[] e : exp) {
                    ContentValues x = new ContentValues();
                    x.put("store", StorePlatforms.PRACTICE); x.put("day", now - (m * 30 + 3) * day); x.put("category", e[0]);
                    x.put("amount", Double.parseDouble(e[1])); x.put("note", "sample");
                    db.insert("expenses", null, x);
                }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static int pick(Random r) {
        int x = r.nextInt(100);
        if (x < 22) return 2;   // charger sells most
        if (x < 40) return 3;
        if (x < 55) return 0;
        if (x < 65) return 8;
        if (x < 75) return 5;
        if (x < 83) return 1;
        if (x < 90) return 4;
        if (x < 95) return 7;
        return 9;               // index 6 (watch band) never sells: an underperformer to find
    }

    /** Wipes the practice store and puts the sample data back (owner's planned products are kept). */
    void resetPractice() {
        SQLiteDatabase db = getWritableDatabase();
        java.util.List<ContentValues> keep = new java.util.ArrayList<>();
        db.beginTransaction();
        try {
            try (Cursor c = db.rawQuery("SELECT sku,title,description,category,price,cost,stock,images FROM p_products WHERE planned=1", null)) {
                while (c.moveToNext()) {
                    ContentValues v = new ContentValues();
                    v.put("sku", c.getString(0)); v.put("title", c.getString(1)); v.put("description", c.getString(2)); v.put("category", c.getString(3));
                    v.put("price", c.getDouble(4)); v.put("cost", c.getDouble(5)); v.put("stock", c.getInt(6)); v.put("images", c.getString(7)); v.put("planned", 1);
                    v.put("updated", System.currentTimeMillis()); v.put("created", System.currentTimeMillis());
                    keep.add(v);
                }
            }
            for (String t : new String[]{"p_products", "p_orders", "p_items", "p_messages"}) db.delete(t, null, null);
            db.delete("supplier_prices", "supplier_id IN (SELECT id FROM suppliers WHERE practice=1)", null);
            db.delete("suppliers", "practice=1", null);
            db.delete("expenses", "store=? AND note='sample'", new String[]{StorePlatforms.PRACTICE});
            db.delete("sqlite_sequence", "name IN ('p_products','p_orders','p_items','p_messages')", null);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        seed(db);
        for (ContentValues v : keep) db.insert("p_products", null, v);
    }
}
