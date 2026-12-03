package com.snjackson.callvars;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;
import androidx.media3.exoplayer.source.MediaSource;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 3.8: plays one camera's RTSP stream with no view on screen and hands out still frames on request, for
 * "what's happening on the camera" and AI watch. ExoPlayer decodes into an off-screen OpenGL texture, which is
 * drawn and read back at a small size, so it works the same whether or not the camera is on screen.
 */
@OptIn(markerClass = UnstableApi.class)
final class FrameGrabber {
    private static final String VS = "attribute vec4 aPos; attribute vec4 aTex; uniform mat4 uTex; varying vec2 v;"
            + "void main(){ gl_Position = aPos; v = (uTex * aTex).xy; }";
    private static final String FS = "#extension GL_OES_EGL_image_external : require\n"
            + "precision mediump float; varying vec2 v; uniform samplerExternalOES s;"
            + "void main(){ gl_FragColor = texture2D(s, v); }";
    private static final float[] QUAD = {-1, -1, 0, 0, 1, -1, 1, 0, -1, 1, 0, 1, 1, 1, 1, 1};

    private final Context c;
    private final String uri;
    private final boolean tcp;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread glThread;
    private Handler gl;
    private EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
    private EGLContext ctx = EGL14.EGL_NO_CONTEXT;
    private EGLSurface pbuffer = EGL14.EGL_NO_SURFACE;
    private int oesTex, prog, fbo, fboTex, fboW, fboH;
    private SurfaceTexture st;
    private Surface surface;
    private ExoPlayer player;
    private final float[] texMatrix = new float[16];
    private volatile int videoW, videoH;
    private volatile long frames;
    private volatile String error;
    private volatile boolean released;

    FrameGrabber(Context c, String uri, boolean tcp) {
        this.c = c.getApplicationContext();
        this.uri = uri;
        this.tcp = tcp;
    }

    /** RTSP source with a short timeout; TCP when asked (or when UDP is blocked, ExoPlayer retries over TCP itself). */
    static MediaSource source(String uri, boolean tcp) {
        return new RtspMediaSource.Factory().setForceUseRtpTcp(tcp).setTimeoutMs(8000)
                .createMediaSource(MediaItem.fromUri(Uri.parse(uri)));
    }

    /** A player tuned for live cameras: starts after half a second of video instead of 2.5 s. Main thread only. */
    static ExoPlayer livePlayer(Context c) {
        DefaultLoadControl load = new DefaultLoadControl.Builder().setBufferDurationsMs(1000, 4000, 300, 300).build();
        ExoPlayer p = new ExoPlayer.Builder(c).setLoadControl(load).build();
        p.setVolume(0f);
        return p;
    }

    static String describe(PlaybackException e) {
        String m = e.getMessage() == null ? "" : e.getMessage();
        Throwable cause = e.getCause();
        String cm = cause == null || cause.getMessage() == null ? "" : cause.getMessage();
        String all = (m + " " + cm).toLowerCase(java.util.Locale.ROOT);
        if (all.contains("401") || all.contains("unauthor")) return "Wrong user name or password for this camera";
        if (all.contains("404") || all.contains("not found")) return "The camera doesn't have that stream path";
        if (all.contains("timeout") || all.contains("timed out")) return "No answer from the camera (is the phone on the same network?)";
        if (all.contains("refused") || all.contains("unreachable") || all.contains("host")) return "Can't reach the camera at that address";
        return e.getErrorCodeName() + (cm.isEmpty() ? "" : ": " + cm);
    }

    void start() {
        glThread = new HandlerThread("camera-frames");
        glThread.start();
        gl = new Handler(glThread.getLooper());
        gl.post(() -> {
            try {
                initGl();
                main.post(this::startPlayer);
            } catch (Exception e) {
                error = "Graphics error: " + e.getMessage();
            }
        });
    }

    private void startPlayer() {
        if (released) return;
        try {
            player = livePlayer(c);
            player.addListener(new Player.Listener() {
                @Override public void onVideoSizeChanged(@NonNull VideoSize s) {
                    if (s.width > 0 && s.height > 0) {
                        videoW = s.width;
                        videoH = Math.round(s.height / (s.pixelWidthHeightRatio > 0 ? s.pixelWidthHeightRatio : 1f));
                    }
                }
                @Override public void onPlayerError(@NonNull PlaybackException e) { error = describe(e); }
            });
            player.setVideoSurface(surface);
            player.setMediaSource(source(uri, tcp));
            player.prepare();
            player.setPlayWhenReady(true);
        } catch (Exception e) {
            error = e.getMessage() == null ? e.toString() : e.getMessage();
        }
    }

    String error() { return error; }

    boolean hasFrame() { return frames > 0; }

    /**
     * The newest frame, at most maxSide pixels on its long side. Blocks up to timeoutMs for the first frame;
     * never call it on the main thread. Null when there is no picture (see {@link #error()}).
     */
    Bitmap grab(int maxSide, long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (frames < 2 && error == null && !released && System.currentTimeMillis() < end) {
            try { Thread.sleep(100); } catch (InterruptedException e) { return null; }
        }
        if (frames == 0 || released || gl == null) return null;
        AtomicReference<Bitmap> out = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        gl.post(() -> {
            try { out.set(render(maxSide)); } catch (Exception ignored) {} finally { done.countDown(); }
        });
        try { done.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
        return out.get();
    }

    void release() {
        if (released) return;
        released = true;
        main.post(() -> {
            if (player != null) { player.release(); player = null; }
            if (gl != null) gl.post(() -> {
                releaseGl();
                glThread.quitSafely();
            });
        });
    }

    // ---------- OpenGL (all on the camera-frames thread) ----------

    private void initGl() {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] ver = new int[2];
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) throw new RuntimeException("eglInitialize");
        int[] attrs = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE};
        EGLConfig[] cfg = new EGLConfig[1];
        int[] n = new int[1];
        if (!EGL14.eglChooseConfig(dpy, attrs, 0, cfg, 0, 1, n, 0) || n[0] == 0) throw new RuntimeException("eglChooseConfig");
        ctx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        pbuffer = EGL14.eglCreatePbufferSurface(dpy, cfg[0], new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        if (!EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)) throw new RuntimeException("eglMakeCurrent");

        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        oesTex = t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        prog = program(VS, FS);

        st = new SurfaceTexture(oesTex);
        // Latch every decoded frame so the decoder never waits on us; the newest one is what grab() reads.
        st.setOnFrameAvailableListener(s -> {
            if (released) return;
            try {
                s.updateTexImage();
                frames++;
            } catch (Exception ignored) {
            }
        }, gl);
        surface = new Surface(st);
    }

    private Bitmap render(int maxSide) {
        int w = videoW > 0 ? videoW : 1280, h = videoH > 0 ? videoH : 720;
        float f = Math.min(1f, (float) maxSide / Math.max(w, h));
        w = Math.max(2, Math.round(w * f));
        h = Math.max(2, Math.round(h * f));
        if (fbo == 0 || w != fboW || h != fboH) {
            if (fbo != 0) {
                GLES20.glDeleteFramebuffers(1, new int[]{fbo}, 0);
                GLES20.glDeleteTextures(1, new int[]{fboTex}, 0);
            }
            int[] id = new int[1];
            GLES20.glGenTextures(1, id, 0);
            fboTex = id[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glGenFramebuffers(1, id, 0);
            fbo = id[0];
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, fboTex, 0);
            fboW = w;
            fboH = h;
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
        GLES20.glViewport(0, 0, w, h);
        GLES20.glUseProgram(prog);
        st.getTransformMatrix(texMatrix);
        FloatBuffer quad = ByteBuffer.allocateDirect(QUAD.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(QUAD).position(0);
        int aPos = GLES20.glGetAttribLocation(prog, "aPos"), aTex = GLES20.glGetAttribLocation(prog, "aTex");
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad);
        quad.position(2);
        GLES20.glEnableVertexAttribArray(aTex);
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quad);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uTex"), 1, false, texMatrix, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "s"), 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        ByteBuffer px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        px.rewind();
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.copyPixelsFromBuffer(px);
        // GL rows start at the bottom.
        Matrix flip = new Matrix();
        flip.postScale(1, -1);
        return Bitmap.createBitmap(b, 0, 0, w, h, flip, false);
    }

    private static int program(String vs, String fs) {
        int v = shader(GLES20.GL_VERTEX_SHADER, vs), f = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("link: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    private void releaseGl() {
        try {
            if (surface != null) surface.release();
            if (st != null) st.release();
            if (dpy != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (pbuffer != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, pbuffer);
                if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx);
                EGL14.eglReleaseThread();
                // No eglTerminate: the default display is shared with the app's own drawing.
            }
        } catch (Exception ignored) {
        }
        dpy = EGL14.EGL_NO_DISPLAY;
    }
}
