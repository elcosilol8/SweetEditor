# Builds libsweeteditor_jni against the MIT core submodule (static core,
# so the JNI library is self-contained apart from libc/libstdc++).
cmake_minimum_required(VERSION 3.22)
project(sweeteditor_jni CXX)
set(CMAKE_CXX_STANDARD 17)
set(SWEETEDITOR_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_ANDROID_JNI OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_WASM_C_ABI OFF CACHE BOOL "" FORCE)
set(SWEETEDITOR_BUILD_WASM_EMBIND OFF CACHE BOOL "" FORCE)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor
                 ${CMAKE_CURRENT_BINARY_DIR}/sweeteditor-core)
add_library(sweeteditor_jni SHARED sweeteditor_jni.cpp)
target_include_directories(sweeteditor_jni PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor/include)
if(TARGET sweeteditor_static)
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor_static)
else()
  target_link_libraries(sweeteditor_jni PRIVATE sweeteditor)
endif()
if(NOT ANDROID AND DEFINED ENV{JAVA_HOME})
  target_include_directories(sweeteditor_jni PRIVATE
      $ENV{JAVA_HOME}/include $ENV{JAVA_HOME}/include/linux
      $ENV{JAVA_HOME}/include/darwin $ENV{JAVA_HOME}/include/win32)
endif()
if(ANDROID)
  target_link_libraries(sweeteditor_jni PRIVATE log)
endif()
