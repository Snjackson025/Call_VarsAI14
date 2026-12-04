package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Shared plumbing for the real-platform connectors: encrypted credentials, cached access tokens, honest defaults. */
abstract class RestConnector implements StoreConnector {
    protected final Context c;
    protected final StorePlatforms.Platform p;

    RestConnector(Context c, StorePlatforms.Platform p) {
        this.c = c.getApplicationContext();
        this.p = p;
    }

    @Override public String id() { return p.id; }
    @Override public String name() { return p.name; }
    @Override public boolean practice() { return false; }

    protected SharedPreferences sec() { return SecureStore.get(c); }

    /** A saved credential (trimmed), or throws a clear setup message. */
    protected String need(String field) throws Exception {
        String v = StorePlatforms.cred(c, p.id, field);
        if (v.isEmpty()) throw new Exception(p.name + " isn't set up: add " + StorePlatforms.label(p, field) + " on the Store connections page.");
        return v;
    }

    protected String opt(String field, String def) {
        String v = StorePlatforms.cred(c, p.id, field);
        return v.isEmpty() ? def : v;
    }

    protected String cachedToken() {
        long exp = sec().getLong("store_" + p.id + "__exp", 0);
        return System.currentTimeMillis() < exp - 60000 ? sec().getString("store_" + p.id + "__access", "") : "";
    }

    protected void cacheToken(String token, long seconds) {
        sec().edit().putString("store_" + p.id + "__access", token)
                .putLong("store_" + p.id + "__exp", System.currentTimeMillis() + seconds * 1000L).apply();
    }

    protected Map<StoreModels.Cap, String> capMap(String... kv) {
        Map<StoreModels.Cap, String> m = new EnumMap<>(StoreModels.Cap.class);
        for (StoreModels.Cap cap : StoreModels.Cap.values()) m.put(cap, "no: not available through " + p.name + "'s API");
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(StoreModels.Cap.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    protected StoreModels.Unsupported no(StoreModels.Cap cap) {
        String why = caps().get(cap);
        return new StoreModels.Unsupported(p.name + ": " + cap.label + " isn't possible here (" + (why == null ? "no API" : why.replaceFirst("^no: ", "")) + ").");
    }

    @Override public String createProduct(StoreModels.Product prod) throws Exception { throw no(StoreModels.Cap.CREATE_PRODUCT); }
    @Override public String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception { throw no(StoreModels.Cap.TRACKING); }
    @Override public List<StoreModels.Message> listMessages(int max) throws Exception { throw no(StoreModels.Cap.MESSAGES_READ); }
    @Override public String reply(StoreModels.Message m, String text) throws Exception { throw no(StoreModels.Cap.MESSAGES_REPLY); }
    @Override public String refund(StoreModels.Order o, double amount, String reason) throws Exception { throw no(StoreModels.Cap.REFUND); }

    @Override public StoreModels.Order orderDetail(String orderId) throws Exception {
        for (StoreModels.Order o : listOrders(60, 250)) if (o.id.equals(orderId) || o.number.equals(orderId)) return o;
        throw new Exception("Order " + orderId + " not found in the last 60 days.");
    }

    @Override public Map<String, Integer> inventory(List<StoreModels.Product> products) throws Exception {
        Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (StoreModels.Product pr : products) if (pr.stock >= 0) m.put(pr.sku.isEmpty() ? pr.id : pr.sku, pr.stock);
        return m;
    }

    /** Checks the change only touches what this platform can edit. */
    protected void check(StoreModels.ProductChange ch) throws Exception {
        if (ch.description != null && !yes(StoreModels.Cap.EDIT_DESCRIPTION)) throw no(StoreModels.Cap.EDIT_DESCRIPTION);
        if (ch.category != null && !yes(StoreModels.Cap.EDIT_CATEGORY)) throw no(StoreModels.Cap.EDIT_CATEGORY);
        if (ch.images != null && !yes(StoreModels.Cap.EDIT_IMAGES)) throw no(StoreModels.Cap.EDIT_IMAGES);
        if (ch.price != null && !yes(StoreModels.Cap.EDIT_PRICE)) throw no(StoreModels.Cap.EDIT_PRICE);
        if (ch.stock != null && !yes(StoreModels.Cap.EDIT_INVENTORY)) throw no(StoreModels.Cap.EDIT_INVENTORY);
    }

    protected boolean yes(StoreModels.Cap cap) {
        String v = caps().get(cap);
        return v != null && !v.startsWith("no");
    }
}
