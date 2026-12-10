cmake_minimum_required(VERSION 3.18.1)
project("racas" C CXX)

set(CMAKE_CXX_STANDARD 17)

add_library(racas SHARED racas.cpp rng.c)
