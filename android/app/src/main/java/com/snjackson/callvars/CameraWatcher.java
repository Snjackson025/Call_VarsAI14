package com.snjackson.callvars;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Matrix;

import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** The back camera through CameraX, handing over one upright frame every few seconds. */
final class CameraWatcher implements LifecycleOwner {
    private final Activity a;
    private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private ProcessCameraProvider provider;
    private ImageAnalysis analysis;
    private volatile long intervalMs, last;
    private volatile Consumer<Bitmap> sink;
    private volatile boolean on;

    CameraWatcher(Activity a) {
        this.a = a;
        lifecycle.setCurrentState(Lifecycle.State.CREATED);
    }

    @NonNull
    @Override
    public Lifecycle getLifecycle() { return lifecycle; }

    boolean running() { return on; }

    void start(long intervalMs, Consumer<Bitmap> sink, Consumer<String> failed) {
        this.intervalMs = intervalMs;
        this.sink = sink;
        if (on) return;
        on = true;
        ListenableFuture<ProcessCameraProvider> f = ProcessCameraProvider.getInstance(a);
        f.addListener(() -> {
            try {
                provider = f.get();
                analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build();
                analysis.setAnalyzer(analyzer, this::frame);
                if (!on) return;
                lifecycle.setCurrentState(Lifecycle.State.RESUMED);
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis);
            } catch (Exception e) {
                on = false;
                if (failed != null) failed.accept(e.getMessage() == null ? e.toString() : e.getMessage());
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(a));
    }

    private void frame(ImageProxy p) {
        try {
            long now = System.currentTimeMillis();
            Consumer<Bitmap> s = sink;
            if (!on || s == null || now - last < intervalMs) return;
            last = now;
            Bitmap b = p.toBitmap();
            int rot = p.getImageInfo().getRotationDegrees();
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            s.accept(b);
        } catch (Exception ignored) {
        } finally {
            p.close();
        }
    }

    void stop() {
        on = false;
        sink = null;
        a.runOnUiThread(() -> {
            try {
                if (provider != null && analysis != null) provider.unbind(analysis);
            } catch (Exception ignored) {
            }
            if (lifecycle.getCurrentState().isAtLeast(Lifecycle.State.CREATED)) lifecycle.setCurrentState(Lifecycle.State.CREATED);
        });
    }
}
