cmake_minimum_required(VERSION 3.22.1)
project(neuraldsp LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(neuraldsp SHARED
    neural_dsp.cpp
    neural_dsp_jni.cpp
)

target_include_directories(neuraldsp PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

target_compile_options(neuraldsp PRIVATE
    -O3
    -ffast-math
    -fvisibility=hidden
    -Wall
    -Wextra
)

find_library(log-lib log)

target_link_libraries(neuraldsp
    ${log-lib}
    m
)
