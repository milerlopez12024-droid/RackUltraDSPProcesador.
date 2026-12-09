cmake_minimum_required(VERSION 3.22.1)
project(proaudiodsp LANGUAGES CXX)

add_library(proaudiodsp SHARED
    dsp_engine.cpp
)

find_library(log-lib log)

target_link_libraries(proaudiodsp
    ${log-lib}
)
