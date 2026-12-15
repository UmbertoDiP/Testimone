# Wrapper JNI verso le librerie whisper.cpp gia' compilate per arm64-v8a.
# Perche' precompilate: la build dell'app non deve trascinarsi 60 MB di sorgenti C++ ne'
# richiedere un NDK diverso da quello gia' installato; i .so vivono in jniLibs.
cmake_minimum_required(VERSION 3.22)
project(whisper_jni C)

add_library(whisper_jni SHARED whisper_jni.c)

target_include_directories(whisper_jni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/include)

set(JNI_LIBS_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI})

foreach(lib whisper ggml ggml-base ggml-cpu)
    add_library(${lib} SHARED IMPORTED)
    set_target_properties(${lib} PROPERTIES
        IMPORTED_LOCATION ${JNI_LIBS_DIR}/lib${lib}.so)
endforeach()

find_library(LOG_LIB log)
target_link_libraries(whisper_jni whisper ggml ggml-base ggml-cpu ${LOG_LIB} android)
