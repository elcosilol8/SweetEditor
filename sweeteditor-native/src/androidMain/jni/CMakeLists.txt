# Android JNI library, built by the dev.rotalexdev.sweeteditor.jni Gradle plugin
# (vendored build-logic) once per ABI and packaged into the AAR jniLibs.
# The JNI shim source stays in src/main/cpp for now and is referenced
# directly; there is deliberately no src/commonMain/jni/CMakeLists.txt,
# so the plugin's common-source injection cannot compile it a second time.
# When the shim moves to src/commonMain/jni, update the source path below
# (and in src/jvmMain/jni/CMakeLists.txt) -- do not add both mechanisms.
cmake_minimum_required(VERSION 3.22)
project(sweeteditor_jni CXX)
set(CMAKE_CXX_STANDARD 17)
set(SWEETEDITOR_BUILD_TESTS OFF CACHE BOOL "" FORCE)
# Static core only: the JNI library links it in, so no separate
# libsweeteditor.so (24+ MB with debug info) is built or packaged
# next to it in the AAR/APK/jar. The plugin copies every built
# shared library, so building the shared core would ship it.
set(SWEETEDITOR_BUILD_SHARED OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_STATIC ON CACHE BOOL "" FORCE)
# Size: optimize for size and let the linker drop unreferenced
# sections of the statically linked core. JNI entry points keep
# default visibility through JNIEXPORT, everything else hides.
if(NOT WIN32)
  add_compile_options(-Os -ffunction-sections -fdata-sections
                      -fvisibility=hidden -fvisibility-inlines-hidden)
  add_link_options(-Wl,--gc-sections)
endif()
set(SWEETEDITOR_BUILD_ANDROID_JNI OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_WASM_C_ABI OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_WASM_EMBIND OFF CACHE BOOL "" FORCE)
# MIT core submodule at the repository root (static, so the JNI library is
# self-contained apart from system libraries).
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor
                 ${CMAKE_CURRENT_BINARY_DIR}/sweeteditor-core)
add_library(sweeteditor_jni SHARED
    ${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp/sweeteditor_jni.cpp)
target_include_directories(sweeteditor_jni PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor/include)
if(TARGET sweeteditor_static)
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor_static)
else()
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor)
endif()
find_library(LOG_LIB log)
target_link_libraries(sweeteditor_jni PRIVATE ${LOG_LIB})

# Strip debug symbols from the shipped library: AGP does not strip
# jniLibs that arrive prebuilt through an AAR, and the core is large
# enough that .symtab/debug_info dominate the APK. Dynamic symbols
# (the JNI entry points) survive --strip-unneeded; CI verifies both.
if(CMAKE_STRIP)
  add_custom_command(TARGET sweeteditor_jni POST_BUILD
    COMMAND ${CMAKE_STRIP} --strip-unneeded $<TARGET_FILE:sweeteditor_jni>
    COMMENT "Stripping sweeteditor_jni")
endif()
