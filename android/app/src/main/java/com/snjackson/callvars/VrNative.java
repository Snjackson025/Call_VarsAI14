package com.snjackson.callvars;

/** The Call_Vars VREngine (C++) for VR mode. */
final class VrNative {
    private static boolean loaded;
    static {
        try {
            System.loadLibrary("callvarsvr");
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
    }

    private VrNative() {}

    /** {leftEyeX, rightEyeX, rotationDegrees} after advancing dt seconds; a fixed 64 mm IPD if the library is missing. */
    static float[] step(float dt) {
        if (loaded) {
            try {
                float[] r = frame(dt);
                if (r != null && r.length == 3) return r;
            } catch (Throwable ignored) {
            }
        }
        return new float[]{-0.032f, 0.032f, 0f};
    }

    private static native float[] frame(float dt);
}
