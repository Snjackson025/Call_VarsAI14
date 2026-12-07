cmake_minimum_required(VERSION 3.18)
project(callvars)
# The same Call_Vars equation engine the Windows program uses, from the repo root.
set(ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../../../..)
add_library(callvars SHARED
    engine_jni.cpp
    ${ROOT}/TriangleLayer.cpp
    ${ROOT}/AIEquationEngine.cpp)
target_include_directories(callvars PRIVATE ${ROOT})
target_link_libraries(callvars log)
# 16 KB page support (Google Play: required for updates from 2027-02-01)
target_link_options(callvars PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,-z,common-page-size=16384")

# VR mode: the Windows program's VREngine (eye offsets and rotation) for the side-by-side stereo view.
add_library(callvarsvr SHARED
    vr_jni.cpp
    ${ROOT}/VREngine.cpp
    ${ROOT}/VRDevice.cpp
    ${ROOT}/VRRenderer.cpp)
target_include_directories(callvarsvr PRIVATE ${ROOT})
target_link_libraries(callvarsvr log)
target_link_options(callvarsvr PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,-z,common-page-size=16384")
