package com.snjackson.callvars;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Base64;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Bidirectional Camera (Front + Back Dual View):
 * - Supports BACK, FRONT, and BIDIRECTIONAL (concurrent Front + Back) modes.
 * - Uses Camera2 getConcurrentCameraIds() on Android 11+ (API 30+) to stream BOTH front and back
 *   cameras simultaneously (full view + corner PiP, tap PiP to swap).
 * - Automatically falls back on single-stream hardware to instant flip + sequential alternating
 *   dual-frame capture so CallVars AI vision can inspect both directions on every Android device.
 */
final class BidirectionalCamera {
    enum Mode { OFF, BACK, FRONT, BIDIRECTIONAL }

    private final Activity a;
    private final Features.Host host;

    private Dialog dlg;
    private TextureView mainTex;
    private TextureView pipTex;
    private TextView modeBadge;
    private TextView statusLine;

    private HandlerThread camThread;
    private Handler camHandler;

    private CameraDevice primaryDev;
    private CameraCaptureSession primarySession;
    private CameraDevice secondaryDev;
    private CameraCaptureSession secondarySession;

    private String backId;
    private String frontId;
    private boolean concurrentSupported;
    private boolean swapped; // false: back=main, front=pip; true: front=main, back=pip
    private volatile Mode mode = Mode.OFF;

    BidirectionalCamera(Activity a, Features.Host host) {
        this.a = a;
        this.host = host;
    }

    Mode mode() { return mode; }
    boolean running() { return mode != Mode.OFF; }
    boolean concurrentSupported() { return concurrentSupported; }

    /** Pure logic helper (unit-testable): parses natural mode names into canonical Mode. */
    static Mode parseMode(String raw) {
        if (raw == null) return Mode.BIDIRECTIONAL;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.equals("off") || s.equals("stop") || s.equals("close")) return Mode.OFF;
        if (s.equals("front") || s.equals("selfie")) return Mode.FRONT;
        if (s.equals("back") || s.equals("rear")) return Mode.BACK;
        return Mode.BIDIRECTIONAL;
    }

    /** Pure logic helper (unit-testable): next mode when user requests a flip. */
    static Mode nextFlipMode(Mode current) {
        if (current == Mode.FRONT) return Mode.BACK;
        if (current == Mode.BACK) return Mode.FRONT;
        return Mode.BIDIRECTIONAL; // in dual mode, flip swaps main & PiP
    }

    void open(Mode requested) {
        a.runOnUiThread(() -> {
            if (requested == Mode.OFF) {
                stop();
                return;
            }
            if (ContextCompat.checkSelfPermission(a, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(a, new String[]{Manifest.permission.CAMERA}, 4701);
                Toast.makeText(a, "Grant Camera permission to use Bidirectional Camera.", Toast.LENGTH_LONG).show();
                return;
            }
            discoverCameras();
            host.setSelfCamera(false);
            mode = requested;
            if (dlg == null || !dlg.isShowing()) {
                buildDialog();
            }
            updateUiLabels();
            startStreams();
        });
    }

    void flip() {
        a.runOnUiThread(() -> {
            if (mode == Mode.OFF) {
                open(Mode.BIDIRECTIONAL);
                return;
            }
            if (mode == Mode.BIDIRECTIONAL) {
                swapped = !swapped;
            } else {
                mode = nextFlipMode(mode);
            }
            updateUiLabels();
            startStreams();
        });
    }

    void stop() {
        mode = Mode.OFF;
        closeDevices();
        a.runOnUiThread(() -> {
            if (dlg != null && dlg.isShowing()) {
                try { dlg.dismiss(); } catch (Exception ignored) { }
            }
            dlg = null;
            mainTex = null;
            pipTex = null;
            host.banner("bidir_cam", null, null);
            host.setSelfCamera(true);
        });
    }

    void release() {
        stop();
        stopThread();
    }

    /** Captures active view(s) — both Front + Back when in Bidirectional mode — and asks CallVars AI vision. */
    void captureAndAsk(String question) {
        final String prompt = (question == null || question.trim().isEmpty())
                ? "Describe what you see from both the front and back cameras right now."
                : question.trim();
        a.runOnUiThread(() -> {
            if (mode == Mode.OFF || mainTex == null) {
                Toast.makeText(a, "Open Bidirectional Camera first.", Toast.LENGTH_SHORT).show();
                return;
            }
            List<String> urls = new ArrayList<>();
            Bitmap mainBmp = safeBitmap(mainTex);
            if (mainBmp != null) urls.add(encodeJpegDataUrl(mainBmp));
            if (mode == Mode.BIDIRECTIONAL && concurrentSupported && pipTex != null && pipTex.getVisibility() == View.VISIBLE) {
                Bitmap pipBmp = safeBitmap(pipTex);
                if (pipBmp != null) urls.add(encodeJpegDataUrl(pipBmp));
                sendVisionFrames(urls, prompt);
            } else if (mode == Mode.BIDIRECTIONAL && !concurrentSupported && backId != null && frontId != null) {
                // Single-stream fallback: grab current view, flip once, grab opposite view, flip back!
                if (statusLine != null) statusLine.setText("Capturing opposite camera for dual-view AI vision\u2026");
                swapped = !swapped;
                startStreams();
                mainTex.postDelayed(() -> {
                    Bitmap second = safeBitmap(mainTex);
                    if (second != null) urls.add(encodeJpegDataUrl(second));
                    swapped = !swapped;
                    startStreams();
                    sendVisionFrames(urls, prompt);
                }, 900);
            } else {
                sendVisionFrames(urls, prompt);
            }
        });
    }

    private void sendVisionFrames(List<String> urls, String prompt) {
        if (urls.isEmpty()) {
            Toast.makeText(a, "Camera frame not ready yet — try again in a second.", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(a, "Sent " + urls.size() + " live camera frame(s) to CallVars Vision.", Toast.LENGTH_SHORT).show();
        host.askAbout(urls, prompt);
    }

    private void buildDialog() {
        dlg = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);

        mainTex = new TextureView(a);
        root.addView(mainTex, new FrameLayout.LayoutParams(-1, -1));

        // Corner PiP preview for concurrent secondary camera (tap to swap main <-> PiP)
        pipTex = new TextureView(a);
        FrameLayout.LayoutParams pipLp = new FrameLayout.LayoutParams(Ui.dp(a, 124), Ui.dp(a, 172));
        pipLp.gravity = Gravity.TOP | Gravity.END;
        pipLp.setMargins(0, Ui.dp(a, 62), Ui.dp(a, 14), 0);
        pipTex.setOnClickListener(v -> flip());
        root.addView(pipTex, pipLp);

        // Top HUD bar
        LinearLayout topBar = new LinearLayout(a);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 10));
        topBar.setBackgroundColor(0x99000000);
        modeBadge = new TextView(a);
        modeBadge.setTextColor(Color.WHITE);
        modeBadge.setTextSize(15);
        modeBadge.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(modeBadge);
        statusLine = new TextView(a);
        statusLine.setTextColor(0xFFD1D5DB);
        statusLine.setTextSize(12);
        topBar.addView(statusLine);
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(-1, -2);
        topLp.gravity = Gravity.TOP;
        root.addView(topBar, topLp);

        // Bottom control dock
        LinearLayout dock = new LinearLayout(a);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 18));
        dock.setBackgroundColor(0xAA000000);
        dock.addView(Ui.buttonRow(a,
                Ui.pill(a, "Dual Front+Back", 0xFF2D7FF9, v -> open(Mode.BIDIRECTIONAL)),
                Ui.pill(a, "Back", 0xFF374151, v -> open(Mode.BACK)),
                Ui.pill(a, "Front", 0xFF374151, v -> open(Mode.FRONT))));
        dock.addView(Ui.buttonRow(a,
                Ui.pill(a, "\uD83D\uDD04 Flip / Swap", 0xFF5856D6, v -> flip()),
                Ui.pill(a, "\uD83D\uDCF8 Ask CallVars", 0xFF34C759, v -> captureAndAsk(null)),
                Ui.pill(a, "Close", 0xFFFF3B30, v -> stop())));
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(-1, -2);
        dockLp.gravity = Gravity.BOTTOM;
        root.addView(dock, dockLp);

        dlg.setContentView(root);
        dlg.setOnDismissListener(d -> {
            if (mode != Mode.OFF) {
                mode = Mode.OFF;
                closeDevices();
                host.banner("bidir_cam", null, null);
                host.setSelfCamera(true);
            }
        });
        dlg.show();

        host.banner("bidir_cam", "Bidirectional Camera active", this::stop);
    }

    private void updateUiLabels() {
        if (modeBadge == null || statusLine == null) return;
        String label;
        switch (mode) {
            case BACK: label = "\uD83D\uDCF7 Back Camera"; break;
            case FRONT: label = "\uD83E\uDD33 Front Camera"; break;
            case BIDIRECTIONAL:
                label = concurrentSupported
                        ? "\uD83C\uDFA5 Bidirectional Camera (LIVE Dual Front + Back)"
                        : "\uD83C\uDFA5 Bidirectional Camera (Alternating Dual Capture)";
                break;
            default: label = "Camera Off"; break;
        }
        modeBadge.setText(label);
        statusLine.setText(concurrentSupported
                ? "Hardware supports simultaneous front + back streams. Tap corner PiP to swap."
                : "Single-stream hardware detected: instant Flip + dual-frame Ask CallVars enabled.");
        if (pipTex != null) {
            pipTex.setVisibility(mode == Mode.BIDIRECTIONAL && concurrentSupported ? View.VISIBLE : View.GONE);
        }
    }

    private void discoverCameras() {
        backId = null;
        frontId = null;
        concurrentSupported = false;
        try {
            CameraManager cm = (CameraManager) a.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            for (String id : cm.getCameraIdList()) {
                Integer facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (facing == null) continue;
                if (facing == CameraCharacteristics.LENS_FACING_BACK && backId == null) backId = id;
                if (facing == CameraCharacteristics.LENS_FACING_FRONT && frontId == null) frontId = id;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Set<Set<String>> pairs = cm.getConcurrentCameraIds();
                for (Set<String> set : pairs) {
                    String b = null, f = null;
                    for (String id : set) {
                        Integer facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                        if (facing == null) continue;
                        if (facing == CameraCharacteristics.LENS_FACING_BACK && b == null) b = id;
                        if (facing == CameraCharacteristics.LENS_FACING_FRONT && f == null) f = id;
                    }
                    if (b != null && f != null) {
                        backId = b;
                        frontId = f;
                        concurrentSupported = true;
                        break;
                    }
                }
            }
        } catch (Exception ignored) { }
    }

    private void startStreams() {
        ensureThread();
        closeDevices();
        if (mainTex == null) return;

        final String mainCamId;
        final String pipCamId;
        if (mode == Mode.BACK) {
            mainCamId = backId != null ? backId : frontId;
            pipCamId = null;
        } else if (mode == Mode.FRONT) {
            mainCamId = frontId != null ? frontId : backId;
            pipCamId = null;
        } else {
            mainCamId = swapped ? (frontId != null ? frontId : backId) : (backId != null ? backId : frontId);
            pipCamId = concurrentSupported ? (swapped ? backId : frontId) : null;
        }

        if (mainCamId == null) {
            Toast.makeText(a, "No camera available on this device.", Toast.LENGTH_SHORT).show();
            return;
        }
        openIntoTexture(mainCamId, mainTex, true);
        if (pipCamId != null && pipTex != null && pipTex.getVisibility() == View.VISIBLE) {
            openIntoTexture(pipCamId, pipTex, false);
        }
    }

    @SuppressLint("MissingPermission")
    private void openIntoTexture(String camId, TextureView tv, boolean isPrimary) {
        if (tv.isAvailable()) {
            openCameraOnHandler(camId, tv.getSurfaceTexture(), isPrimary);
        } else {
            tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int w, int h) {
                    if (mode != Mode.OFF) openCameraOnHandler(camId, st, isPrimary);
                }
                @Override public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int w, int h) { }
                @Override public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) { return true; }
                @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) { }
            });
        }
    }

    @SuppressLint("MissingPermission")
    private void openCameraOnHandler(String camId, SurfaceTexture st, boolean isPrimary) {
        if (camHandler == null) return;
        camHandler.post(() -> {
            try {
                CameraManager cm = (CameraManager) a.getSystemService(Context.CAMERA_SERVICE);
                if (cm == null) return;
                st.setDefaultBufferSize(640, 480);
                Surface surface = new Surface(st);
                cm.openCamera(camId, new CameraDevice.StateCallback() {
                    @Override public void onOpened(@NonNull CameraDevice camera) {
                        if (mode == Mode.OFF) { camera.close(); return; }
                        if (isPrimary) primaryDev = camera; else secondaryDev = camera;
                        try {
                            CaptureRequest.Builder req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                            req.addTarget(surface);
                            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                            camera.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                                @Override public void onConfigured(@NonNull CameraCaptureSession session) {
                                    if (mode == Mode.OFF) { session.close(); return; }
                                    if (isPrimary) primarySession = session; else secondarySession = session;
                                    try { session.setRepeatingRequest(req.build(), null, camHandler); } catch (Exception ignored) { }
                                }
                                @Override public void onConfigureFailed(@NonNull CameraCaptureSession session) { }
                            }, camHandler);
                        } catch (Exception ignored) { }
                    }
                    @Override public void onDisconnected(@NonNull CameraDevice camera) { camera.close(); }
                    @Override public void onError(@NonNull CameraDevice camera, int error) { camera.close(); }
                }, camHandler);
            } catch (Exception ignored) { }
        });
    }

    private void closeDevices() {
        try { if (primarySession != null) primarySession.close(); } catch (Exception ignored) { }
        try { if (secondarySession != null) secondarySession.close(); } catch (Exception ignored) { }
        try { if (primaryDev != null) primaryDev.close(); } catch (Exception ignored) { }
        try { if (secondaryDev != null) secondaryDev.close(); } catch (Exception ignored) { }
        primarySession = null;
        secondarySession = null;
        primaryDev = null;
        secondaryDev = null;
    }

    private void ensureThread() {
        if (camThread == null) {
            camThread = new HandlerThread("BidirectionalCamera");
            camThread.start();
            camHandler = new Handler(camThread.getLooper());
        }
    }

    private void stopThread() {
        if (camThread != null) {
            camThread.quitSafely();
            camThread = null;
            camHandler = null;
        }
    }

    private static Bitmap safeBitmap(TextureView tv) {
        try { return tv != null && tv.isAvailable() ? tv.getBitmap(640, 480) : null; }
        catch (Exception ignored) { return null; }
    }

    private static String encodeJpegDataUrl(Bitmap bmp) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, bos);
        return "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
    }
}
