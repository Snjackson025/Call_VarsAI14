package com.snjackson.callvars;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** 4.4 Live Studio: his camera (front by default) through CameraX, as upright, mirrored bitmaps about 24 times a second. */
final class StudioCamera implements LifecycleOwner {
    private final Activity a;
    private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private ProcessCameraProvider provider;
    private volatile boolean on, front = true;
    /** Off by default: a mirrored stream shows signs and shirts backwards to viewers. */
    volatile boolean mirror;
    private volatile long last;
    private volatile Consumer<Bitmap> sink;

    StudioCamera(Activity a) {
        this.a = a;
        lifecycle.setCurrentState(Lifecycle.State.CREATED);
    }

    @NonNull @Override public Lifecycle getLifecycle() { return lifecycle; }

    boolean running() { return on; }
    boolean front() { return front; }

    void start(boolean useFront, Consumer<Bitmap> sink, Consumer<String> failed) {
        this.sink = sink;
        if (on && useFront == front) return;
        if (on) stop();
        front = useFront;
        on = true;
        ListenableFuture<ProcessCameraProvider> f = ProcessCameraProvider.getInstance(a);
        f.addListener(() -> {
            try {
                provider = f.get();
                ResolutionSelector rs = new ResolutionSelector.Builder().setResolutionStrategy(new ResolutionStrategy(new Size(640, 480),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build();
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setResolutionSelector(rs)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build();
                analysis.setAnalyzer(analyzer, this::frame);
                if (!on) return;
                provider.unbindAll();
                lifecycle.setCurrentState(Lifecycle.State.RESUMED);
                provider.bindToLifecycle(this, front ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA, analysis);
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
            if (!on || s == null || now - last < 40) return;
            last = now;
            Bitmap b = p.toBitmap();
            int rot = p.getImageInfo().getRotationDegrees();
            Matrix m = new Matrix();
            if (rot != 0) m.postRotate(rot);
            if (front && mirror) m.postScale(-1, 1);   // optional mirror, like a selfie preview
            if (!m.isIdentity()) b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            s.accept(b);
        } catch (Exception ignored) {
        } finally {
            p.close();
        }
    }

    void stop() {
        on = false;
        a.runOnUiThread(() -> {
            try { if (provider != null) provider.unbindAll(); } catch (Exception ignored) { }
            if (lifecycle.getCurrentState() != Lifecycle.State.DESTROYED) lifecycle.setCurrentState(Lifecycle.State.CREATED);
        });
    }

    void release() {
        stop();
        analyzer.shutdown();
    }
}
