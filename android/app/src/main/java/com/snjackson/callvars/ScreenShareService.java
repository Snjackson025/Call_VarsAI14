package com.snjackson.callvars;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;

import java.nio.ByteBuffer;

/**
 * Screen sharing: a foreground service (type mediaProjection) that holds the user's screen-capture consent and
 * hands a screenshot to the app every few seconds. A notification with Stop shows the whole time.
 */
public final class ScreenShareService extends Service {
    interface Listener {
        void onFrame(Bitmap frame);
        void onStopped();
    }

    static final String ACTION_STOP = "com.snjackson.callvars.STOP_SCREEN_SHARE";
    static final String EXTRA_CODE = "code", EXTRA_DATA = "data", EXTRA_INTERVAL = "interval", EXTRA_LABEL = "label";
    private static final String CHANNEL = "screen_share";
    private static final int NOTIFICATION = 4401;

    static volatile Listener listener;
    static volatile boolean running;

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread thread;
    private long intervalMs = 5000, lastFrame;

    static void stop(Context c) {
        c.startService(new Intent(c, ScreenShareService.class).setAction(ACTION_STOP));
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            return START_NOT_STICKY;
        }
        String label = intent.getStringExtra(EXTRA_LABEL);
        Notification n = notification(label == null ? "Sharing your screen with the AI" : label);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTIFICATION, n);
        intervalMs = Math.max(50, intent.getLongExtra(EXTRA_INTERVAL, 5000));   // 4.4: Live Studio asks for ~15 fps; others 4-5 s
        int code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED);
        Intent data = Build.VERSION.SDK_INT >= 33 ? intent.getParcelableExtra(EXTRA_DATA, Intent.class) : legacyData(intent);
        try {
            begin(code, data);
        } catch (Exception e) {
            shutdown();
        }
        return START_NOT_STICKY;
    }

    @SuppressWarnings("deprecation")
    private static Intent legacyData(Intent i) { return i.getParcelableExtra(EXTRA_DATA); }

    private void begin(int code, Intent data) {
        if (projection != null) return;
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        projection = mpm.getMediaProjection(code, data);
        if (projection == null) { shutdown(); return; }
        thread = new HandlerThread("screen-share");
        thread.start();
        Handler h = new Handler(thread.getLooper());
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { shutdown(); }
        }, h);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels, ht = dm.heightPixels;
        float scale = Math.min(1f, 1280f / Math.max(w, ht));
        int vw = Math.max(2, Math.round(w * scale)) & ~1, vh = Math.max(2, Math.round(ht * scale)) & ~1;
        reader = ImageReader.newInstance(vw, vh, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(r -> {
            Image img = null;
            try {
                img = r.acquireLatestImage();
                if (img == null) return;
                long now = System.currentTimeMillis();
                if (now - lastFrame < intervalMs) return;
                lastFrame = now;
                Bitmap b = toBitmap(img);
                Listener l = listener;
                if (l != null && b != null) l.onFrame(b);
            } catch (Exception ignored) {
            } finally {
                if (img != null) img.close();
            }
        }, h);
        display = projection.createVirtualDisplay("callvars-share", vw, vh, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, h);
        running = true;
    }

    private static Bitmap toBitmap(Image img) {
        Image.Plane p = img.getPlanes()[0];
        ByteBuffer buf = p.getBuffer();
        int pixelStride = p.getPixelStride(), rowStride = p.getRowStride();
        int w = img.getWidth(), h = img.getHeight();
        int padded = rowStride / pixelStride;
        Bitmap full = Bitmap.createBitmap(padded, h, Bitmap.Config.ARGB_8888);
        full.copyPixelsFromBuffer(buf);
        if (padded == w) return full;
        Bitmap crop = Bitmap.createBitmap(full, 0, 0, w, h);
        full.recycle();
        return crop;
    }

    private Notification notification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Screen sharing", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ScreenShareService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("Screen sharing is on")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop sharing", stop).build())
                .build();
    }

    private void shutdown() {
        boolean was = running || projection != null;
        running = false;
        if (display != null) { display.release(); display = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (projection != null) { MediaProjection p = projection; projection = null; try { p.stop(); } catch (Exception ignored) {} }
        if (thread != null) { thread.quitSafely(); thread = null; }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        Listener l = listener;
        if (was && l != null) l.onStopped();
    }

    @Override
    public void onDestroy() {
        if (projection != null || display != null) shutdown();
        super.onDestroy();
    }
}
