package com.snjackson.callvars;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.MediaStore;

/**
 * 3.9 "Watch for new glasses media" (opt-in): while the app or Always listening is running, notices new photos and
 * videos in the phone's gallery (a ContentObserver on MediaStore, with the Photos and videos permission the app already
 * has), optionally only in the album the glasses app saves into, and either looks at each one and says what it shows
 * (one AI vision call each, at most {@link #MAX_PER_HOUR} an hour) or just posts a notification to tap. Also the one-shot
 * "look at the next one" after "take a picture with my glasses".
 */
final class GlassesWatch {
    static final int MAX_PER_HOUR = 30;
    static final String MODE_SPEAK = "speak", MODE_NOTIFY = "notify";
    private static final String CHANNEL = "glasses_media";
    private static final int NOTE = 4901;

    private static HandlerThread thread;
    private static Handler handler;
    private static ContentObserver observer;
    private static long lastImageId = -1, lastVideoId = -1;
    private static volatile long armedUntil;
    private static long hourStart;
    private static int thisHour;
    private static Context app;
    private static boolean holdersPresent;

    private GlassesWatch() {}

    static boolean on(Context c) { return Glasses.prefs(c).getBoolean("glasses_watch", false); }
    static String mode(Context c) { return Glasses.prefs(c).getString("glasses_watch_mode", MODE_SPEAK); }

    static synchronized void refresh(Context c, boolean holders) {
        app = c.getApplicationContext();
        holdersPresent = holders;
        boolean want = holders && Glasses.mediaAllowed(app) && ((Glasses.on(app) && on(app)) || armedUntil > System.currentTimeMillis());
        if (want) start(); else stop();
    }

    static boolean running() { return observer != null; }

    /** After "take a picture with my glasses": the next new photo or video gets described, even with the watcher off. */
    static synchronized void armOnce(Context c, long ms) {
        armedUntil = System.currentTimeMillis() + ms;
        refresh(c, true);
        Handler h = handler;
        if (h != null) h.postDelayed(() -> refresh(app, holdersPresent), ms + 1000);
    }

    private static void start() {
        if (observer != null) return;
        thread = new HandlerThread("glasses-watch");
        thread.start();
        handler = new Handler(thread.getLooper());
        lastImageId = maxId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        lastVideoId = maxId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
        observer = new ContentObserver(handler) {
            @Override public void onChange(boolean self, Uri uri) {
                handler.removeCallbacks(scan);
                handler.postDelayed(scan, 2500);   // let the file finish writing
            }
        };
        try {
            app.getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer);
            app.getContentResolver().registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer);
        } catch (Exception e) {
            stop();
        }
    }

    private static void stop() {
        if (observer != null) try { app.getContentResolver().unregisterContentObserver(observer); } catch (Exception ignored) { }
        observer = null;
        if (thread != null) thread.quitSafely();
        thread = null;
        handler = null;
    }

    private static long maxId(Uri coll) {
        try (Cursor c = app.getContentResolver().query(coll, new String[]{MediaStore.MediaColumns._ID}, null, null,
                MediaStore.MediaColumns._ID + " DESC")) {
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception ignored) { }
        return 0;
    }

    private static final Runnable scan = () -> {
        Context c = app;
        if (c == null) return;
        int handled = 0;
        handled += scanOne(c, false, handled);
        scanOne(c, true, handled);
    };

    private static int scanOne(Context c, boolean video, int already) {
        Uri coll = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        long last = video ? lastVideoId : lastImageId;
        String album = Glasses.album(c);
        StringBuilder sel = new StringBuilder(MediaStore.MediaColumns._ID + " > ?");
        java.util.List<String> args = new java.util.ArrayList<>();
        args.add(String.valueOf(last));
        if (!album.isEmpty()) { sel.append(" AND ").append(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME).append(" = ?"); args.add(album); }
        if (Build.VERSION.SDK_INT >= 29) sel.append(" AND ").append(MediaStore.MediaColumns.IS_PENDING).append(" = 0");
        int n = 0;
        long max = last;
        try (Cursor cur = c.getContentResolver().query(coll, new String[]{MediaStore.MediaColumns._ID}, sel.toString(),
                args.toArray(new String[0]), MediaStore.MediaColumns._ID + " ASC")) {
            while (cur != null && cur.moveToNext()) {
                long id = cur.getLong(0);
                max = Math.max(max, id);
                if (already + n >= 3) continue;   // a burst (a whole sync): handle the first three, note the rest
                n++;
                handleNew(c, ContentUris.withAppendedId(coll, id), video);
            }
        } catch (Exception ignored) { }
        if (video) lastVideoId = max; else lastImageId = max;
        return n;
    }

    private static void handleNew(Context c, Uri uri, boolean video) {
        Glasses.noteMedia(c, uri.toString(), video);
        boolean armed = armedUntil > System.currentTimeMillis();
        if (armed) armedUntil = 0;
        if (!armed && !(Glasses.on(c) && on(c))) return;
        if (!armed && MODE_NOTIFY.equals(mode(c))) { notifyNew(c, uri, video, null); return; }
        long now = System.currentTimeMillis();
        if (now - hourStart > 3600_000L) { hourStart = now; thisHour = 0; }
        if (!armed && thisHour >= MAX_PER_HOUR) { notifyNew(c, uri, video, null); return; }
        thisHour++;
        try {
            String text = Glasses.describe(c, new Glasses.Media(uri, video, now, true), "Briefly, what does this show?");
            Glasses.say(c, (video ? "New video from your glasses: " : "From your glasses: ") + text);
            notifyNew(c, uri, video, text);
        } catch (Exception e) {
            notifyNew(c, uri, video, null);
        }
    }

    private static void notifyNew(Context c, Uri uri, boolean video, String description) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                return;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "New photos from your glasses", NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(c, (int) (System.currentTimeMillis() & 0xFFFF),
                    new Intent(c, MainActivity.class).putExtra(Glasses.EXTRA_LOOK, uri.toString())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            SharedPreferences p = Glasses.prefs(c);
            String who = p.getString("name", "Emma");
            String text = description != null ? description : "Tap and " + who + " will look at it.";
            Notification n = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_camera)
                    .setContentTitle(video ? "New video from your glasses" : "New photo from your glasses")
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build();
            nm.notify(NOTE, n);
        } catch (Exception ignored) { }
    }
}
