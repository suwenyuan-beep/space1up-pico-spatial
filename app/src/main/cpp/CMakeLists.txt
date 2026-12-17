cmake_minimum_required(VERSION 3.22.1)
project(retro_bridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    retro_bridge
    SHARED
    libretro_bridge.cpp
)

target_include_directories(
    retro_bridge
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

# Align PT_LOAD segments to 16KB for Android 15/16 (API 35/36) compatibility.
target_link_options(
    retro_bridge
    PRIVATE
    -Wl,-z,max-page-size=16384
)

find_library(log-lib log)
find_library(android-lib android)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(
    retro_bridge
    ${log-lib}
    ${android-lib}
    ${jnigraphics-lib}
    dl
)
