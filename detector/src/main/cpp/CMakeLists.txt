cmake_minimum_required(VERSION 3.22.1)
project(nativeprobe C)

add_library(nativeprobe SHARED probe.c)
target_compile_options(nativeprobe PRIVATE -Wall -Wextra -Wno-unused-parameter)
target_link_libraries(nativeprobe android)
