#pragma once
#include "VRDevice.h"
#include "VRRenderer.h"

class VREngine
{
public:
    VREngine();

    void Initialize();
    void Update(float deltaTime);
    void Render();

    // Read-only access for the Android VR view (stereo eye offsets and the animation angle).
    float GetRotation() const { return rotation; }
    Vec3 GetEyePosition(EyeType eye) { return device.GetEyePosition(eye); }

private:
    VRDevice device;
    VRRenderer renderer;

    float rotation; // 0 → 360 degrees
};