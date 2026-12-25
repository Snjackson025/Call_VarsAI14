package com.snjackson.callvars;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * v4.9.32: real scheduled Daily Reports. AlarmManager daily alarm + boot reschedule + catch-up on app open when
 * today's report hasn't run yet. Pure schedule logic is static so unit tests can check it.
 */
final class DailyReport {
    interface Store { String get(String k, String def); void put(String k, String v); boolean getBool(String k, boolean def); void putBool(String k, boolean v); }

    static final String K_ENABLED = "daily_report_enabled", K_HOUR = "daily_report_hour", K_MIN = "daily_report_minute", K_LAST = "daily_report_last_date";
    static final String ACTION = "com.snjackson.callvars.DAILY_REPORT";
    static final String CHANNEL = "callvars_daily_report";

    static Store prefs(Context c) {
        final android.content.SharedPreferences p = c.getSharedPreferences("callvars_daily_report", Context.MODE_PRIVATE);
        return new Store() {
            public String get(String k, String def) { return p.getString(k, def); }
            public void put(String k, String v) { p.edit().putString(k, v).apply(); }
            public boolean getBool(String k, boolean def) { return p.getBoolean(k, def); }
            public void putBool(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
        };
    }

    static final class MemStore implements Store {
        final java.util.Map<String, String> m = new java.util.HashMap<>();
        final java.util.Map<String, Boolean> b = new java.util.HashMap<>();
        public String get(String k, String def) { String v = m.get(k); return v == null ? def : v; }
        public void put(String k, String v) { m.put(k, v); }
        public boolean getBool(String k, boolean def) { Boolean v = b.get(k); return v == null ? def : v; }
        public void putBool(String k, boolean v) { b.put(k, v); }
    }

    static String dayKey(long ms) { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms)); }

    static int hour(Store s) { try { return Integer.parseInt(s.get(K_HOUR, "8")); } catch (Exception e) { return 8; } }
    static int minute(Store s) { try { return Integer.parseInt(s.get(K_MIN, "0")); } catch (Exception e) { return 0; } }

    /** Saves and enables the schedule. */
    static void schedule(Store s, int hour, int minute) {
        s.putBool(K_ENABLED, true);
        s.put(K_HOUR, String.valueOf(Math.max(0, Math.min(23, hour))));
        s.put(K_MIN, String.valueOf(Math.max(0, Math.min(59, minute))));
    }

    /** True when enabled, today's scheduled time has passed, and today's report hasn't been delivered. */
    static boolean due(Store s, long now) {
        if (!s.getBool(K_ENABLED, false)) return false;
        if (dayKey(now).equals(s.get(K_LAST, ""))) return false;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int mins = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        return mins >= hour(s) * 60 + minute(s);
    }

    static void markDelivered(Store s, long now) { s.put(K_LAST, dayKey(now)); }

    static long nextTrigger(Store s, long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, hour(s));
        c.set(Calendar.MINUTE, minute(s));
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    /** Parses "at 7", "at 7:30 am", "at 6 pm", "at 18:00". Returns {hour, minute} or null (default 8:00). */
    static int[] parseTime(String text) {
        if (text == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)\\b(?:at|by|around)\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?").matcher(text);
        if (!m.find()) {
            if (text.toLowerCase(Locale.ROOT).contains("noon")) return new int[]{12, 0};
            if (text.toLowerCase(Locale.ROOT).matches(".*\\bmorning\\b.*")) return new int[]{8, 0};
            if (text.toLowerCase(Locale.ROOT).matches(".*\\bevening\\b.*")) return new int[]{18, 0};
            return null;
        }
        int h = Integer.parseInt(m.group(1)), mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        String ap = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT).replace(".", "");
        if (ap.equals("pm") && h < 12) h += 12;
        if (ap.equals("am") && h == 12) h = 0;
        if (h > 23 || mi > 59) return null;
        return new int[]{h, mi};
    }

    static boolean isRequest(String heard) {
        if (heard == null) return false;
        String h = heard.toLowerCase(Locale.ROOT);
        return h.matches(".*\\bdaily (report|briefing|brief|summary|update)\\b.*") && !h.matches(".*\\b(stop|cancel|turn off|disable|don't|do not)\\b.*");
    }

    static boolean isStop(String heard) {
        if (heard == null) return false;
        String h = heard.toLowerCase(Locale.ROOT);
        return h.matches(".*\\b(stop|cancel|turn off|disable)\\b.*\\bdaily (report|briefing|brief|summary|update)s?\\b.*");
    }

    static String timeText(Store s) {
        int h = hour(s), m = minute(s);
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? " AM" : " PM");
    }

    // ---------- Android alarm ----------

    static PendingIntent pi(Context c) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION);
        return PendingIntent.getBroadcast(c, 4932, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void arm(Context c) {
        Store s = prefs(c);
        if (!s.getBool(K_ENABLED, false)) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long at = nextTrigger(s, System.currentTimeMillis());
        try {
            if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c));
            else am.set(AlarmManager.RTC_WAKEUP, at, pi(c));
        } catch (Exception e) {
            try { am.set(AlarmManager.RTC_WAKEUP, at, pi(c)); } catch (Exception ignored) { }
        }
    }

    static void cancel(Context c) {
        prefs(c).putBool(K_ENABLED, false);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pi(c));
    }

    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            final Context app = c.getApplicationContext();
            final PendingResult pr = goAsync();
            new Thread(() -> {
                try {
                    Store s = prefs(app);
                    if (s.getBool(K_ENABLED, false) && !dayKey(System.currentTimeMillis()).equals(s.get(K_LAST, ""))) deliver(app, "scheduled");
                    arm(app);
                } finally { pr.finish(); }
            }).start();
        }
    }

    /** Catch-up on app open / boot: deliver today's report if due, and keep the alarm armed. */
    static void catchUp(Context c, java.util.function.Consumer<String> postToChat) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            Store s = prefs(app);
            arm(app);
            if (due(s, System.currentTimeMillis())) {
                String r = deliver(app, "catch-up");
                if (postToChat != null) postToChat.accept(r);
            }
        }).start();
    }

    static volatile java.util.function.Consumer<String> chatSink;
    static void chatSinkPost(String r) { java.util.function.Consumer<String> s = chatSink; if (s != null) try { s.accept(r); } catch (Exception ignored) { } }

    /** Builds, saves, notifies and posts the report. Returns the report text. */
    static String deliver(Context c, String why) {
        String report = build(c);
        long now = System.currentTimeMillis();
        markDelivered(prefs(c), now);
        try {
            File dir = c.getExternalFilesDir("workspace");
            if (dir == null) dir = new File(c.getFilesDir(), "workspace");
            File rd = new File(dir, "daily-reports");
            rd.mkdirs();
            try (FileOutputStream fo = new FileOutputStream(new File(rd, "daily-report-" + dayKey(now) + ".txt"))) { fo.write(report.getBytes("UTF-8")); }
        } catch (Exception ignored) { }
        notify(c, report);
        java.util.function.Consumer<String> sink = chatSink;
        if (sink != null && !"chat".equals(why)) try { sink.accept(report); } catch (Exception ignored) { }
        return report;
    }

    static void notify(Context c, String report) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Daily Report", NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
            PendingIntent pi = open == null ? null : PendingIntent.getActivity(c, 4933, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(c, CHANNEL) : new android.app.Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("CallVars Daily Report")
                    .setContentText(report.split("\n").length > 1 ? report.split("\n")[1] : "Your daily report is ready")
                    .setStyle(new android.app.Notification.BigTextStyle().bigText(report)).setAutoCancel(true);
            if (pi != null) b.setContentIntent(pi);
            nm.notify(4932, b.build());
        } catch (Exception ignored) { }
    }

    static String build(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("\uD83D\uDCCB Daily Report - ").append(new SimpleDateFormat("EEEE, MMMM d, yyyy h:mm a", Locale.US).format(new Date())).append('\n');
        // Keys & health
        try {
            String d = KeyInventory.digest(c);
            if (d != null && !d.trim().isEmpty()) sb.append("\nKEYS & HEALTH\n").append(d.trim().length() > 1500 ? d.trim().substring(0, 1500) + "..." : d.trim()).append('\n');
        } catch (Throwable ignored) { }
        try {
            android.content.SharedPreferences sp = SecureStore.get(c);
            StringBuilder k = new StringBuilder();
            for (String[] e : new String[][]{{"kalshi_key_id", "Kalshi Key ID"}, {"kalshi_private_key_pem", "Kalshi Private Key"}, {"odds_api_key", "TheRundown / Odds API key"}, {"callvars_backend_url", "CallVars Backend URL"}}) {
                String v = sp.getString(e[0], "");
                k.append("- ").append(e[1]).append(": ").append(v == null || v.trim().isEmpty() ? "not saved" : "saved").append('\n');
            }
            sb.append("\nTRADING & SERVER KEYS\n").append(k);
        } catch (Throwable ignored) { }
        // Kernel / server
        try {
            TerminalHubUi t = null;
            File ws = c.getExternalFilesDir("workspace");
            if (ws == null) ws = new File(c.getFilesDir(), "workspace");
            final android.content.SharedPreferences tp = c.getSharedPreferences("callvars_terminal", Context.MODE_PRIVATE);
            TerminalEngine eng = new TerminalEngine(new TerminalEngine.Store() {
                public String get(String k, String d) { return tp.getString(k, d); }
                public void put(String k, String v) { tp.edit().putString(k, v).apply(); }
            }, ws);
            try { eng.backendUrl = SecureStore.get(c).getString("callvars_backend_url", ""); } catch (Exception ignored) { }
            sb.append("\nSERVER & KERNEL\n").append(eng.kernelBar()).append('\n');
            if (!TerminalEngine.LOCAL.equals(eng.active())) sb.append(eng.ping(8)).append('\n');
        } catch (Throwable ignored) { }
        // Workspace
        try {
            File ws = c.getExternalFilesDir("workspace");
            if (ws == null) ws = new File(c.getFilesDir(), "workspace");
            int[] n = new int[1];
            long[] newest = new long[1];
            String[] newestName = new String[]{""};
            count(ws, n, newest, newestName, 0);
            sb.append("\nWORKSPACE\n- ").append(n[0]).append(" files");
            if (!newestName[0].isEmpty()) sb.append(", newest: ").append(newestName[0]);
            sb.append('\n');
        } catch (Throwable ignored) { }
        // Business
        try {
            sb.append("\nBUSINESS\n- Open More > Real Business Orchestrator for swarm runs, CRM leads and approvals.\n");
        } catch (Throwable ignored) { }
        // Memory
        try {
            File mem = new File(c.getFilesDir(), "memory.txt");
            if (!mem.exists()) mem = new File(c.getExternalFilesDir(null), "memory.txt");
            if (mem.exists()) {
                String txt = new String(java.nio.file.Files.readAllBytes(mem.toPath()), "UTF-8").trim();
                String[] lines = txt.split("\n");
                sb.append("\nRECENT MEMORY\n");
                for (int i = Math.max(0, lines.length - 5); i < lines.length; i++) if (!lines[i].trim().isEmpty()) sb.append("- ").append(lines[i].trim()).append('\n');
            }
        } catch (Throwable ignored) { }
        Store s = prefs(c);
        sb.append("\nNEXT\n- Daily report is ").append(s.getBool(K_ENABLED, false) ? "scheduled every day at " + timeText(s) : "not scheduled").append(".\n");
        sb.append("- Say \"open terminal\", \"open browser\" or \"get my Kalshi key\" and I'll do it.");
        return sb.toString();
    }

    static void count(File f, int[] n, long[] newest, String[] name, int depth) {
        if (f == null || depth > 6) return;
        File[] kids = f.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory()) count(k, n, newest, name, depth + 1);
            else { n[0]++; if (k.lastModified() > newest[0]) { newest[0] = k.lastModified(); name[0] = k.getName(); } }
        }
    }
}
