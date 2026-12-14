cmake_minimum_required(VERSION 3.22.1)

project(soulmind C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LLAMA_DIR ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp)

if(EXISTS ${LLAMA_DIR}/CMakeLists.txt)
    # CPU only, no curl, no examples: the phone is the target and the build has to stay short.
    set(LLAMA_BUILD_TESTS     OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_EXAMPLES  OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_SERVER    OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_TOOLS     OFF CACHE BOOL "" FORCE)
    set(LLAMA_CURL            OFF CACHE BOOL "" FORCE)
    set(LLAMA_OPENSSL         OFF CACHE BOOL "" FORCE)
    set(GGML_NATIVE           OFF CACHE BOOL "" FORCE)
    set(GGML_OPENMP           OFF CACHE BOOL "" FORCE)
    set(GGML_CPU_KLEIDIAI     OFF CACHE BOOL "" FORCE)
    set(GGML_LLAMAFILE        OFF CACHE BOOL "" FORCE)
    set(GGML_BACKEND_DL       OFF CACHE BOOL "" FORCE)
    set(BUILD_SHARED_LIBS     OFF CACHE BOOL "" FORCE)

    add_subdirectory(${LLAMA_DIR} ${CMAKE_BINARY_DIR}/llama-build)

    add_library(soulmind SHARED soulmind.cpp)

    target_include_directories(soulmind PRIVATE
            ${LLAMA_DIR}/include
            ${LLAMA_DIR}/ggml/include)

    target_link_libraries(soulmind
            llama
            android
            log)
else()
    message(STATUS "llama.cpp sources are not present at ${LLAMA_DIR}; skipping soulmind native target.")
endif()

# The terminal's pty. Its own target, so the terminal cannot take the mind's library down with it
# and so a change here does not rebuild llama.cpp.
add_library(termpty SHARED pty.c)
target_link_libraries(termpty log)
