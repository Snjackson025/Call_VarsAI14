package com.snjackson.callvars;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;

import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 4.0 daily operating cycle (WorkManager, at the owner's time, 9:00 AM by default): 1 store status, 2 orders, 3 payments,
 * 4 inventory, 5 customer inquiries, 6 sales, 7 problems, 8 improvements, 9 daily report. Runs on the Practice store until a
 * real store is chosen. Things that need the owner go to the approval queue; the report is saved and announced.
 */
final class StoreCycle {
    private StoreCycle() {}

    static final String WORK = "callvars_store_daily";
    static final String[] STEPS = {"Store status", "Orders", "Payments", "Inventory", "Customer inquiries", "Sales", "Problems", "Improvements", "Daily report"};

    interface Listener { void step(int index, String name, String result); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("callvars", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return prefs(c).getBoolean("store_cycle_on", false); }
    static int hour(Context c) { return prefs(c).getInt("store_cycle_hour", 9); }
    static int minute(Context c) { return prefs(c).getInt("store_cycle_minute", 0); }

    static void setTime(Context c, boolean enabled, int h, int m) {
        prefs(c).edit().putBoolean("store_cycle_on", enabled).putInt("store_cycle_hour", h).putInt("store_cycle_minute", m).apply();
        schedule(c);
    }

    static void schedule(Context c) {
        WorkManager wm = WorkManager.getInstance(c.getApplicationContext());
        if (!on(c)) { wm.cancelUniqueWork(WORK); return; }
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, hour(c)); next.set(Calendar.MINUTE, minute(c)); next.set(Calendar.SECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis() + 60000) next.add(Calendar.DAY_OF_YEAR, 1);
        long delay = next.getTimeInMillis() - System.currentTimeMillis();
        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(StoreDailyWorker.class).setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(StoreAgent.activeId(c).equals(StorePlatforms.PRACTICE)
                        ? NetworkType.NOT_REQUIRED : NetworkType.CONNECTED).build())
                .addTag(WORK).build();
        wm.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req);
    }

    static String when(Context c) {
        return String.format(Locale.US, "%d:%02d %s", hour(c) % 12 == 0 ? 12 : hour(c) % 12, minute(c), hour(c) < 12 ? "AM" : "PM");
    }

    static final class Report {
        boolean practice;
        String store = "", headline = "", text = "";
        int approvals;
        JSONObject json = new JSONObject();
    }

    private static String step(Listener l, int i, String result) {
        if (l != null) l.step(i, STEPS[i], result);
        return result;
    }

    /** Runs all 9 steps now (never on the UI thread). */
    static Report run(Context c, Listener l) {
        StoreConnector s = StoreAgent.active(c);
        Report rep = new Report();
        rep.practice = s.practice();
        rep.store = s.name();
        List<String> lines = new ArrayList<>();
        long now = System.currentTimeMillis();
        long lastRun = prefs(c).getLong("store_cycle_last_" + s.id(), now - 86400000L);

        // 1. Store status
        String status;
        try { status = s.test(); } catch (Exception e) { status = "Can't reach " + s.name() + ": " + e.getMessage(); }
        step(l, 0, status);

        StoreAgent.Snapshot n = StoreAgent.snapshot(c, s, 45);

        // 2. Orders
        int fresh = 0;
        for (StoreModels.Order o : n.orders) if (o.created >= lastRun) fresh++;
        List<StoreModels.Order> pending = StoreAgent.pendingOrders(n);
        String orders = fresh + " new order(s) since the last check; " + pending.size() + " waiting to ship.";
        step(l, 1, orders);

        // 3. Payments
        int unpaid = 0, failed = 0;
        for (StoreModels.Order o : n.orders) {
            if (o.canceled || now - o.created > 14 * 86400000L) continue;
            if (StoreModels.PENDING.equals(o.payment)) unpaid++;
            if (StoreModels.FAILED.equals(o.payment)) failed++;
        }
        String payments = (unpaid + failed == 0) ? "All recent orders are paid. Don't ship anything unpaid." : unpaid + " payment(s) pending, " + failed + " failed in the last 2 weeks. Don't ship these until paid.";
        step(l, 2, payments);

        // 4. Inventory
        List<StoreAgent.Restock> restock = StoreAgent.restock(c, n);
        StringBuilder inv = new StringBuilder(StoreAgent.inventoryStatus(n));
        for (StoreAgent.Restock r : restock) inv.append("\n\u2022 ").append(r.text());
        if (!restock.isEmpty()) inv.append("\nBuying stock needs your approval: tap Reorder on the Inventory page.");
        step(l, 3, inv.toString());

        // 5. Customer inquiries
        int routine = 0, replied = 0, drafted = 0, escalated = 0;
        boolean canReply = !s.caps().getOrDefault(StoreModels.Cap.MESSAGES_REPLY, "no").startsWith("no");
        boolean autoReply = prefs(c).getBoolean("store_auto_reply", true);
        for (StoreModels.Message m : n.messages) {
            if (m.answered) continue;
            String kind = StoreAgent.classify(m);
            String draft = StoreAgent.draftReply(c, s, m, kind);
            if (kind.startsWith("routine")) {
                routine++;
                if (canReply && autoReply) {
                    String r = StorePolicy.attempt(c, s, "cycle", "auto-reply (" + kind.substring(9) + ")", m.from, () -> s.reply(m, draft));
                    if (r.startsWith("Done")) replied++;
                } else {
                    StoreAgent.saveDraft(c, s.id(), "reply", m.id, "Reply to " + m.from + ": " + m.subject, draft, null);
                    drafted++;
                }
            } else {
                try {
                    StorePolicy.queue(c, s.id(), StorePolicy.K_ESCALATE, m.from + ": " + m.subject,
                            "Why: " + kind.substring(11) + "\nThey wrote: " + Ui.clip(m.body, 300) + "\nSuggested reply (sent only if you approve" + (canReply ? "" : " and reply yourself") + "):\n" + draft,
                            new JSONObject().put("message_id", m.id).put("from", m.from).put("draft", canReply ? draft : ""));
                    escalated++;
                } catch (Exception ignored) { }
            }
        }
        String cs = (n.messagesNote.isEmpty() ? "" : n.messagesNote + " ") + routine + " routine question(s): " + replied + " answered, " + drafted
                + " drafted for you; " + escalated + " sensitive message(s) sent to your approval queue.";
        step(l, 4, cs);

        // 6. Sales
        StoreAgent.Money day = StoreAgent.money(c, n, now - 86400000L, now + 1);
        StoreAgent.Money week = StoreAgent.money(c, n, StoreAgent.startOfDay(6), now + 1);
        StoreAgent.Money month = StoreAgent.money(c, n, StoreAgent.startOfDay(29), now + 1);
        String sales = day.text("Last 24 hours") + "\n" + week.text("Last 7 days") + "\n" + month.text("Last 30 days");
        step(l, 5, sales);

        // 7. Problems
        List<String> problems = new ArrayList<>(n.errors);
        if (status.startsWith("Can't reach")) problems.add(status);
        problems.addAll(StoreAgent.orderFlags(c, n));
        problems.addAll(StoreAgent.unusual(c, n));
        step(l, 6, problems.isEmpty() ? "No problems found." : String.join("\n", problems));

        // 8. Improvements
        List<StoreAgent.Finding> found = StoreAgent.listingProblems(n);
        boolean auto = s.practice() ? prefs(c).getBoolean("store_auto_improve", true) : prefs(c).getBoolean("store_auto_improve_live", false);
        int improved = 0;
        StringBuilder imp = new StringBuilder();
        for (StoreAgent.Finding f : found) {
            imp.append("\u2022 ").append(f.product.title).append(": ").append(f.problem).append('\n');
            if (auto && improved < 3 && f.problem.contains("description")) {
                StoreModels.ProductChange ch = new StoreModels.ProductChange();
                ch.description = StoreAgent.improveDescription(c, f.product);
                String r = StoreAgent.agentChange(c, s, f.product, ch, "cycle", "Description was too short");
                if (r.contains("Done")) improved++;
            }
        }
        for (String d : StoreAgent.discountIdeas(n)) imp.append("\u2022 Idea: ").append(d).append('\n');
        String improvements = (found.isEmpty() ? "Listings look good. " : found.size() + " listing(s) to improve; " + improved + " description(s) rewritten automatically.\n")
                + imp.toString().trim();
        step(l, 7, improvements);

        // 9. Report
        rep.approvals = StorePolicy.pendingCount(c);
        int drafts7 = 0;
        Cursor q = StoreDb.get(c).getReadableDatabase().rawQuery("SELECT COUNT(*) FROM drafts WHERE kind NOT IN ('reply') AND created>=?", new String[]{String.valueOf(now - 7 * 86400000L)});
        if (q.moveToFirst()) drafts7 = q.getInt(0);
        q.close();
        double gross = month.revenue - month.cogs - month.fees;
        String date = java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(new java.util.Date());
        lines.add((s.practice() ? "\uD83E\uDDEA " + PracticeStore.LABEL + "\n" : "") + "Daily report for " + s.name() + ", " + date);
        lines.add("\nTotal orders: " + day.orders + " in the last 24 hours, " + week.orders + " this week, " + month.orders + " in 30 days");
        lines.add("Sales: " + StoreModels.money(day.revenue) + " today \u00B7 " + StoreModels.money(week.revenue) + " this week \u00B7 " + StoreModels.money(month.revenue) + " in 30 days");
        lines.add("Est. gross profit (30 days, after product costs and platform fees): " + StoreModels.money(gross));
        lines.add("Expenses (30 days): " + StoreModels.money(month.expenses) + " \u2192 est. net profit " + StoreModels.money(month.profit()));
        lines.add("Inventory: " + StoreAgent.inventoryStatus(n) + (restock.isEmpty() ? "" : "; " + restock.size() + " to reorder"));
        lines.add("Customer service: " + cs);
        lines.add("Pending orders: " + pending.size() + " waiting to ship");
        lines.add("Marketing: " + drafts7 + " ad/email/social draft(s) made this week. Ad results need an ad platform connection, which isn't available yet, so performance isn't measured.");
        lines.add("Needs your attention: " + (problems.isEmpty() && rep.approvals == 0 ? "nothing" : (rep.approvals > 0 ? rep.approvals + " approval(s) waiting. " : "") + String.join("; ", problems.subList(0, Math.min(problems.size(), 6)))));
        lines.add("\nDetails\n\n1. Store status: " + status + "\n2. Orders: " + orders + "\n3. Payments: " + payments + "\n4. Inventory: " + inv
                + "\n5. Customer inquiries: " + cs + "\n6. Sales:\n" + sales + "\n7. Problems: " + (problems.isEmpty() ? "none" : "\n" + String.join("\n", problems))
                + "\n8. Improvements:\n" + improvements);
        rep.text = String.join("\n", lines);
        rep.headline = String.format(Locale.US, "%s: %d orders, %s sales in the last 24 hours. %d waiting to ship. %d problem(s).",
                s.practice() ? "Practice store" : s.name(), day.orders, StoreModels.money(day.revenue), pending.size(), problems.size());
        try {
            rep.json.put("orders_24h", day.orders).put("sales_24h", day.revenue).put("sales_30d", month.revenue).put("gross_30d", gross)
                    .put("expenses_30d", month.expenses).put("pending", pending.size()).put("problems", problems.size()).put("approvals", rep.approvals);
        } catch (Exception ignored) { }
        ContentValues v = new ContentValues();
        v.put("store", s.id()); v.put("day", new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date()));
        v.put("created", now); v.put("text", rep.text); v.put("json", rep.json.toString());
        StoreDb.get(c).getWritableDatabase().insert("reports", null, v);
        prefs(c).edit().putLong("store_cycle_last_" + s.id(), now).apply();
        StorePolicy.log(c, s.id(), "cycle", "daily cycle", s.name(), true, rep.headline);
        try { HistoryDb.get(c).session("store", "Daily store report: " + rep.headline, rep.text, "Store"); } catch (Exception ignored) { }
        step(l, 8, rep.headline);
        return rep;
    }

    /** The latest saved report text, or null. */
    static String latest(Context c) {
        Cursor q = StoreDb.get(c).getReadableDatabase().rawQuery("SELECT text FROM reports ORDER BY id DESC LIMIT 1", null);
        String t = q.moveToFirst() ? q.getString(0) : null;
        q.close();
        return t;
    }
}
