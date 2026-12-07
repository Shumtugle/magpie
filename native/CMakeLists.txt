# The translator built for the phone's processor: a thin bridge from the
# application's code to the translation engine, linked into one library.
# KIT is the folder of the engine's wrapper, its third-party sources checked
# out and patched (see the vault's restore guide).
cmake_minimum_required(VERSION 3.22.1)
project(machine LANGUAGES C CXX)

if(NOT KIT)
  message(FATAL_ERROR "say where the engine's wrapper is: -DKIT=<folder>")
endif()
set(TRANSLATEKIT_WITH_ENGINE ON CACHE BOOL "" FORCE)
# Everything ends up inside one shared library, so all of it is built position-independent.
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
add_subdirectory(${KIT}/core ${CMAKE_CURRENT_BINARY_DIR}/kit)

add_library(machine SHARED machine.cpp)
if(NOT ANDROID)
  find_package(JNI REQUIRED)
  target_include_directories(machine PRIVATE ${JNI_INCLUDE_DIRS})
endif()
target_link_libraries(machine PRIVATE translatekit_core)
target_compile_options(machine PRIVATE -fvisibility=hidden)
if(ANDROID)
  target_link_libraries(machine PRIVATE log)
  target_link_options(machine PRIVATE
    "-Wl,--exclude-libs,ALL" "-Wl,--gc-sections" "-Wl,--build-id=none"
    "-Wl,-z,common-page-size=16384" "-Wl,-z,max-page-size=16384")
endif()
