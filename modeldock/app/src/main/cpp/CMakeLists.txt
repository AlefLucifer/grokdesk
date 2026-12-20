cmake_minimum_required(VERSION 3.31.6)
project(modeldock_runtime VERSION 0.2.0 LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# A pinned upstream source archive makes the native runtime reproducible without
# checking hundreds of megabytes of third-party source into this repository.
include(FetchContent)
set(FETCHCONTENT_QUIET OFF)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "Use upstream chat templates and sampling helpers" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "Build llama.cpp and CPU backend into the JNI library" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "Use the statically linked CPU backend" FORCE)
set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)

if(NOT ANDROID_ABI STREQUAL "arm64-v8a")
    message(FATAL_ERROR "ModelDock's first local runtime supports arm64-v8a; got ${ANDROID_ABI}")
endif()

set(GGML_SYSTEM_ARCH ARM)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "Enable ARM CPU kernels" FORCE)
set(GGML_OPENMP ON CACHE BOOL "Use bounded CPU parallelism" FORCE)

FetchContent_Declare(
    llama
    URL https://codeload.github.com/ggml-org/llama.cpp/tar.gz/7b923e60af99239b876f33c192b736623ab573cf
    URL_HASH SHA256=f9de435f3b356d0be32198a3db551c100dcf2f6a4c85afb9c0f69a986a422fc0
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE
)
FetchContent_MakeAvailable(llama)

add_library(modeldock_runtime SHARED local_llama.cpp)
target_compile_definitions(modeldock_runtime PRIVATE
    GGML_SYSTEM_ARCH=${GGML_SYSTEM_ARCH}
    GGML_CPU_KLEIDIAI=$<BOOL:${GGML_CPU_KLEIDIAI}>
    GGML_OPENMP=$<BOOL:${GGML_OPENMP}>
)
target_include_directories(modeldock_runtime PRIVATE
    ${llama_SOURCE_DIR}
    ${llama_SOURCE_DIR}/common
    ${llama_SOURCE_DIR}/include
    ${llama_SOURCE_DIR}/ggml/include
    ${llama_SOURCE_DIR}/ggml/src
)
target_link_libraries(modeldock_runtime PRIVATE llama llama-common android log)
