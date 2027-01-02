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
# self-contained apart from libc/libstdc++).
# The core's static-lib merge step builds an extract path from the full
# prebuilt path on Windows/MinGW, which is not a valid directory. On Windows
# skip the merged static library and link the core objects plus simdutf
# directly into the JNI library instead; the result is the same
# self-contained binary.
# With SHARED and STATIC both OFF the core refuses to configure ("At
# least one of SWEETEDITOR_BUILD_SHARED, SWEETEDITOR_BUILD_STATIC, or
# SWEETEDITOR_BUILD_TESTS must be enabled"), so on Windows enable TESTS:
# it also makes the core build the C API objects linked below. SHARED ON
# is not an option here: the Gradle plugin copies every built .dll into
# the jar, so a shared core would ship sweeteditor.dll next to the JNI
# library. The test executables are excluded from ALL below, so nothing
# extra is compiled or packaged.
if(WIN32)
  set(SWEETEDITOR_BUILD_STATIC OFF CACHE BOOL "" FORCE)
  set(SWEETEDITOR_BUILD_TESTS ON CACHE BOOL "" FORCE)
  # simdutf is a non-GLOBAL IMPORTED target (sweeteditor_3p_simdutf) plus
  # an ALIAS (SweetEditor3p::Simdutf) created inside the core subdirectory;
  # neither is visible in this parent scope, so linking either name here
  # fails (generate error for the alias, plain -l flag for the real name).
  # Include the core's own simdutf definition in this scope first: the
  # imported target and alias become visible here and below, and the
  # core's include then returns early on its TARGET guard. This also
  # keeps the MSVC/MinGW prebuilt selection in the core, not duplicated.
  include(${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor/3dparty/simdutf/sweeteditor_3p.cmake)
endif()
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor
                 ${CMAKE_CURRENT_BINARY_DIR}/sweeteditor-core)
if(WIN32)
  foreach(_sweeteditor_test_target unit_tests perf_tests)
    if(TARGET ${_sweeteditor_test_target})
      set_target_properties(${_sweeteditor_test_target}
                            PROPERTIES EXCLUDE_FROM_ALL TRUE)
    endif()
  endforeach()
endif()
find_package(JNI REQUIRED)
add_library(sweeteditor_jni SHARED
    ${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp/sweeteditor_jni.cpp)
target_include_directories(sweeteditor_jni PRIVATE
    ${JNI_INCLUDE_DIRS}
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor/include)
if(TARGET sweeteditor_static)
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor_static)
elseif(WIN32)
  # dbghelp: the core C API (c_api.cpp) calls MiniDumpWriteDump on
  # Windows; MinGW does not link dbghelp implicitly, so the JNI DLL
  # link fails with an undefined reference without it.
  target_link_libraries(sweeteditor_jni PRIVATE
      $<TARGET_OBJECTS:sweeteditor_core_objects>
      $<TARGET_OBJECTS:sweeteditor_c_api_objects>
      SweetEditor3p::Simdutf
      dbghelp)
  target_compile_definitions(sweeteditor_jni PRIVATE SWEETEDITOR_STATIC=1)
else()
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor)
endif()

# Strip debug symbols from the shipped library: AGP does not strip
# jniLibs that arrive prebuilt through an AAR, and the core is large
# enough that .symtab/debug_info dominate the APK. Dynamic symbols
# (the JNI entry points) survive --strip-unneeded; CI verifies both.
if(CMAKE_STRIP AND NOT WIN32)
  add_custom_command(TARGET sweeteditor_jni POST_BUILD
    COMMAND ${CMAKE_STRIP} --strip-unneeded $<TARGET_FILE:sweeteditor_jni>
    COMMENT "Stripping sweeteditor_jni")
endif()
