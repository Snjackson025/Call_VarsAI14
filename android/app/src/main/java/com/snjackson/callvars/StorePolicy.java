package com.snjackson.callvars;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 4.0 autonomy rules, approval queue and action log.
 *
 * The agent may on its own: update descriptions, organize categories, answer routine questions, generate marketing, analyze
 * sales and prepare inventory recommendations. It must get the owner's approval first for: spending money, buying inventory,
 * refunds, major price changes (more than the owner's threshold, 10% by default), supplier agreements, accessing or moving funds
 * and legally binding commitments. Nothing is reported done unless the store's API call returned success; every attempt is logged.
 */
final class StorePolicy {
    private StorePolicy() {}

    static final String K_PRICE = "price_change", K_REFUND = "refund", K_BUY = "buy_inventory", K_SPEND = "spend_money",
            K_SUPPLIER = "supplier_agreement", K_FUNDS = "funds", K_LEGAL = "legal_commitment", K_PUBLISH = "publish_products",
            K_ESCALATE = "customer_escalation", K_STOCK = "stock_change", K_GENERATE = "paid_generation";

    static final String CHANNEL = "store_approvals";
    static final String EXTRA_OPEN = "callvars_open_store";

    static String kindLabel(String k) {
        switch (k) {
            case K_PRICE: return "Major price change";
            case K_REFUND: return "Refund";
            case K_BUY: return "Buy inventory";
            case K_SPEND: return "Spend money";
            case K_SUPPLIER: return "Supplier agreement";
            case K_FUNDS: return "Access or move funds";
            case K_LEGAL: return "Legally binding commitment";
            case K_PUBLISH: return "Publish products to a real store";
            case K_ESCALATE: return "Customer issue needs you";
            case K_STOCK: return "Stock level change";
            case K_GENERATE: return "Paid AI generation";
            default: return k;
        }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("callvars", Context.MODE_PRIVATE); }

    /** Price-change threshold in percent (owner setting, default 10). */
    static double threshold(Context c) { return prefs(c).getFloat("store_price_threshold", 10f); }

    static boolean majorPrice(Context c, double oldPrice, double newPrice) {
        if (oldPrice <= 0) return true;
        return Math.abs(newPrice - oldPrice) / oldPrice * 100.0 > threshold(c) + 1e-9;
    }

    private static SQLiteDatabase db(Context c) { return StoreDb.get(c).getWritableDatabase(); }

    // ---------- Action log ----------

    static void log(Context c, String store, String actor, String action, String target, boolean ok, String result) {
        ContentValues v = new ContentValues();
        v.put("at", System.currentTimeMillis()); v.put("store", store); v.put("actor", actor); v.put("action", action);
        v.put("target", target); v.put("ok", ok ? 1 : 0); v.put("result", result == null ? "" : result);
        db(c).insert("action_log", null, v);
    }

    static List<String> recentLog(Context c, int max) {
        List<String> out = new ArrayList<>();
        Cursor q = db(c).rawQuery("SELECT at,store,actor,action,target,ok,result FROM action_log ORDER BY id DESC LIMIT " + max, null);
        java.text.DateFormat f = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        while (q.moveToNext())
            out.add(f.format(new java.util.Date(q.getLong(0))) + "  " + (q.getInt(5) == 1 ? "\u2705" : "\u274C") + " [" + q.getString(1) + ", " + q.getString(2) + "] "
                    + q.getString(3) + " " + q.getString(4) + "\n" + q.getString(6));
        q.close();
        return out;
    }

    /** Runs one store call, logs it, and only says done if it returned normally. */
    interface Call { String run() throws Exception; }

    static String attempt(Context c, StoreConnector s, String actor, String action, String target, Call call) {
        try {
            String r = call.run();
            log(c, s.id(), actor, action, target, true, r);
            return "Done: " + r;
        } catch (StoreModels.Unsupported u) {
            log(c, s.id(), actor, action, target, false, u.getMessage());
            return "Not done: " + u.getMessage();
        } catch (Exception e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            log(c, s.id(), actor, action, target, false, m);
            return "Not done (the store returned an error): " + m;
        }
    }

    // ---------- Approval queue ----------

    static final class Approval {
        long id, created;
        String store, kind, title, details, status, result;
        JSONObject payload;
    }

    static long queue(Context c, String store, String kind, String title, String details, JSONObject payload) {
        // Don't queue the same thing twice while it's still waiting.
        Cursor q = db(c).rawQuery("SELECT id FROM approvals WHERE status='pending' AND store=? AND kind=? AND title=?", new String[]{store, kind, title});
        boolean dup = q.moveToFirst();
        long existing = dup ? q.getLong(0) : 0;
        q.close();
        if (dup) return existing;
        ContentValues v = new ContentValues();
        v.put("store", store); v.put("kind", kind); v.put("title", title); v.put("details", details);
        v.put("payload", payload == null ? "{}" : payload.toString()); v.put("created", System.currentTimeMillis());
        long id = db(c).insert("approvals", null, v);
        log(c, store, "agent", "asked approval", kindLabel(kind) + ": " + title, true, "Waiting for the owner (approval #" + id + ")");
        notifyApproval(c, id, kindLabel(kind), title);
        return id;
    }

    static List<Approval> list(Context c, boolean pendingOnly, int max) {
        List<Approval> out = new ArrayList<>();
        Cursor q = db(c).rawQuery("SELECT id,store,kind,title,details,payload,status,created,result FROM approvals "
                + (pendingOnly ? "WHERE status='pending' " : "") + "ORDER BY status='pending' DESC, id DESC LIMIT " + max, null);
        while (q.moveToNext()) {
            Approval a = new Approval();
            a.id = q.getLong(0); a.store = q.getString(1); a.kind = q.getString(2); a.title = q.getString(3); a.details = q.getString(4);
            try { a.payload = new JSONObject(q.getString(5)); } catch (Exception e) { a.payload = new JSONObject(); }
            a.status = q.getString(6); a.created = q.getLong(7); a.result = q.getString(8);
            out.add(a);
        }
        q.close();
        return out;
    }

    static int pendingCount(Context c) {
        Cursor q = db(c).rawQuery("SELECT COUNT(*) FROM approvals WHERE status='pending'", null);
        q.moveToFirst();
        int n = q.getInt(0);
        q.close();
        return n;
    }

    static Approval find(Context c, long id) {
        for (Approval a : list(c, false, 500)) if (a.id == id) return a;
        return null;
    }

    private static void setStatus(Context c, long id, String status, String result) {
        ContentValues v = new ContentValues();
        v.put("status", status); v.put("result", result); v.put("decided", System.currentTimeMillis());
        db(c).update("approvals", v, "id=?", new String[]{String.valueOf(id)});
    }

    static String deny(Context c, long id) {
        Approval a = find(c, id);
        if (a == null || !"pending".equals(a.status)) return "No waiting approval #" + id + ".";
        setStatus(c, id, "denied", "Denied by the owner");
        log(c, a.store, "owner", "denied", kindLabel(a.kind) + ": " + a.title, true, "Nothing was done.");
        return "Denied: " + a.title + ". Nothing was done.";
    }

    /** The owner approved: carry it out where an API exists, and say plainly when the owner has to finish it. Never call on the UI thread. */
    static String approve(Context c, long id) {
        Approval a = find(c, id);
        if (a == null || !"pending".equals(a.status)) return "No waiting approval #" + id + ".";
        setStatus(c, id, "running", "");
        String result;
        boolean ok;
        int published = -1;
        try {
            StoreConnector s = StorePlatforms.create(c, a.store);
            JSONObject p = a.payload;
            switch (a.kind) {
                case K_PRICE: case K_STOCK: {
                    StoreModels.Product prod = StoreAgent.findProduct(s, p.getString("product_id"));
                    StoreModels.ProductChange ch = new StoreModels.ProductChange();
                    if (p.has("price")) ch.price = p.getDouble("price");
                    if (p.has("stock")) ch.stock = p.getInt("stock");
                    result = attempt(c, s, "owner-approved", a.kind.equals(K_PRICE) ? "price change" : "stock change", prod.title, () -> s.updateProduct(prod, ch));
                    break;
                }
                case K_REFUND: {
                    StoreModels.Order o = s.orderDetail(p.getString("order_id"));
                    double amt = p.getDouble("amount");
                    result = attempt(c, s, "owner-approved", "refund", "order " + o.number, () -> s.refund(o, amt, p.optString("reason", "Refund")));
                    break;
                }
                case K_PUBLISH: {
                    PracticeStore practice = new PracticeStore(c);
                    JSONArray ids = p.getJSONArray("product_ids");
                    int good = 0;
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < ids.length(); i++) {
                        StoreModels.Product prod = practice.product(ids.getString(i));
                        if (prod == null) continue;
                        String r = attempt(c, s, "owner-approved", "publish product", prod.title, () -> s.createProduct(prod));
                        if (r.startsWith("Done")) good++;
                        sb.append("\n\u2022 ").append(prod.title).append(": ").append(r);
                    }
                    result = good + " of " + ids.length() + " products created on " + s.name() + "." + sb;
                    published = good;
                    break;
                }
                case K_ESCALATE: {
                    String draft = p.optString("draft", "");
                    if (draft.isEmpty()) { result = "Approved. Handle this customer yourself; no reply was sent."; break; }
                    StoreModels.Message m = new StoreModels.Message();
                    m.id = p.optString("message_id"); m.from = p.optString("from");
                    result = attempt(c, s, "owner-approved", "reply to customer", m.from, () -> s.reply(m, draft));
                    break;
                }
                default:
                    // Spending, buying inventory, supplier deals, funds and legal commitments: no store API can (or should) do these
                    // from the app. Approval records the owner's decision; the owner completes it with the supplier/bank/platform.
                    result = "Approved and recorded. The app can't pay, sign or move money for you, so finish this yourself: "
                            + p.optString("how", "with the supplier, bank or platform involved") + ".";
                    log(c, a.store, "owner", "approved (owner completes)", kindLabel(a.kind) + ": " + a.title, true, result);
                    setStatus(c, id, "approved_manual", result);
                    return result;
            }
            ok = published >= 0 ? published > 0 : result.startsWith("Done");
        } catch (Exception e) {
            result = "Not done: " + e.getMessage();
            ok = false;
        }
        setStatus(c, id, ok ? "done" : "failed", result);
        return result;
    }

    // ---------- Notifications ----------

    static void channel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Store approvals and daily report", NotificationManager.IMPORTANCE_HIGH));
    }

    static PendingIntent open(Context c, String page, int code) {
        Intent i = new Intent(c, MainActivity.class).putExtra(EXTRA_OPEN, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void notify(Context c, int id, String title, String text, String page) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
            channel(c);
            android.app.Notification n = new android.app.Notification.Builder(c, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
                    .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                    .setContentIntent(open(c, page, id)).setAutoCancel(true).build();
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, n);
        } catch (Exception ignored) { }
    }

    private static void notifyApproval(Context c, long id, String kind, String title) {
        notify(c, 8100 + (int) (id % 500), "Approval needed: " + kind, title + "\nTap to review. Nothing happens until you approve.", "approvals");
    }

    static String describe(Approval a) {
        String when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new java.util.Date(a.created));
        return "#" + a.id + " " + kindLabel(a.kind) + (StorePlatforms.PRACTICE.equals(a.store) ? " (practice)" : " (" + a.store + ")") + "\n" + a.title
                + "\n" + a.details + "\n" + when + " \u00B7 " + a.status.replace('_', ' ') + (a.result == null || a.result.isEmpty() ? "" : "\n" + a.result);
    }

    static String spoken(Approval a) {
        return "Approval number " + a.id + ". " + kindLabel(a.kind) + ". " + a.title + ". " + a.details.replace("\n", ". ")
                + ". Say approve, or deny, or next.";
    }

    static String lower(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
}
