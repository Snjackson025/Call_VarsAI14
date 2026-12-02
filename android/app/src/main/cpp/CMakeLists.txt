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
