# Builds libsweeteditor_jni against the MIT core submodule.
# Not invoked by CI yet (owner approval gate, docs/NATIVE_LINKING.md).
cmake_minimum_required(VERSION 3.22)
project(sweeteditor_jni CXX)
set(CMAKE_CXX_STANDARD 17)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor
                 ${CMAKE_CURRENT_BINARY_DIR}/sweeteditor-core)
add_library(sweeteditor_jni SHARED sweeteditor_jni.cpp)
target_include_directories(sweeteditor_jni PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../external/SweetEditor/include)
# Upstream target name to confirm against the submodule CMake at link time.
target_link_libraries(sweeteditor_jni PRIVATE sweeteditor)
