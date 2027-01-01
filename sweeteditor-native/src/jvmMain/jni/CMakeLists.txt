# Desktop JVM JNI library, built by the dev.rotalexdev.sweeteditor.jni Gradle
# plugin for the host platform and packaged into the jar under
# jni/<classifier>/ (for example jni/linux-x86_64/libsweeteditor_jni.so).
# The JNI shim source stays in src/main/cpp for now and is referenced
# directly; there is deliberately no src/commonMain/jni/CMakeLists.txt,
# so the plugin's common-source injection cannot compile it a second time.
# When the shim moves to src/commonMain/jni, update the source path below
# (and in src/androidMain/jni/CMakeLists.txt) -- do not add both mechanisms.
cmake_minimum_required(VERSION 3.22)
project(sweeteditor_jni CXX)
set(CMAKE_CXX_STANDARD 17)
set(SWEETEDITOR_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_ANDROID_JNI OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_WASM_C_ABI OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_WASM_EMBIND OFF CACHE BOOL "" FORCE)
# MIT core submodule at the repository root (static, so the JNI library is
# self-contained apart from libc/libstdc++).
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor
                 ${CMAKE_CURRENT_BINARY_DIR}/sweeteditor-core)
find_package(JNI REQUIRED)
add_library(sweeteditor_jni SHARED
    ${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp/sweeteditor_jni.cpp)
target_include_directories(sweeteditor_jni PRIVATE
    ${JNI_INCLUDE_DIRS}
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor/include)
if(TARGET sweeteditor_static)
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor_static)
else()
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor)
endif()
