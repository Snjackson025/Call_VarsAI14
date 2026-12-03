// JNI bridge for the Android VR mode: the Call_Vars VREngine (same C++ as the Windows program) drives the
// stereo eye offsets (its VRDevice IPD) and the slow ambient rotation of the side-by-side view.
#include <jni.h>
#include <mutex>
#include "VREngine.h"

namespace {
std::mutex g_vr_lock;
VREngine* g_vr = nullptr;
}

// Advances the engine by dt seconds and returns {leftEyeX, rightEyeX, rotationDegrees} (eye x in metres).
extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_snjackson_callvars_VrNative_frame(JNIEnv* env, jclass, jfloat dt) {
    std::lock_guard<std::mutex> g(g_vr_lock);
    if (!g_vr) { g_vr = new VREngine(); g_vr->Initialize(); }
    g_vr->Update(dt);
    Vec3 l = g_vr->GetEyePosition(EYE_LEFT);
    Vec3 r = g_vr->GetEyePosition(EYE_RIGHT);
    jfloat out[3] = { l.x, r.x, g_vr->GetRotation() };
    jfloatArray arr = env->NewFloatArray(3);
    if (arr) env->SetFloatArrayRegion(arr, 0, 3, out);
    return arr;
}
