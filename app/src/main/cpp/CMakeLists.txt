# Triango ARM32 engine (JNI).
#
# Builds the existing nativebridge/ engine sources (interpreter + JIT + ELF
# loader + Linux syscall ABI) into libtriango32.so, so the app can execute
# arm32 ELF files *without* the kernel having AArch32 support.
cmake_minimum_required(VERSION 3.22.1)
project(triango32 C)

set(ENGINE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../nativebridge")

add_library(triango32 SHARED
        triango32_jni.c
        ${ENGINE_DIR}/engine/mem32.c
        ${ENGINE_DIR}/engine/shims.c
        ${ENGINE_DIR}/engine/arm32_cpu.c
        ${ENGINE_DIR}/engine/arm32_elf.c
        ${ENGINE_DIR}/engine/trampoline.c
        ${ENGINE_DIR}/engine/vfp.c
        ${ENGINE_DIR}/engine/linux_abi.c
        ${ENGINE_DIR}/engine/linux_proc.c
        ${ENGINE_DIR}/engine/jit.c
        ${ENGINE_DIR}/engine/jit_a64.c)

target_include_directories(triango32 PRIVATE ${ENGINE_DIR}/include ${ENGINE_DIR} ${ENGINE_DIR}/engine)

target_compile_options(triango32 PRIVATE
        -std=gnu11 -O2 -Wall -Wno-unused-parameter)

# The JIT backends are selected by #if in the sources; jit_x64.c is only built
# for x86 hosts (unit tests), never for Android.
target_link_libraries(triango32 log m)
