// Adapted from ggml-org/llama.cpp examples/llama.android (MIT); see modeldock/third_party/LLAMA_CPP_LICENSE.
#pragma once

#include <android/log.h>

#ifndef LOG_TAG
#define LOG_TAG "ModelDock"
#endif

#ifndef LOG_MIN_LEVEL
#if defined(NDEBUG)
#define LOG_MIN_LEVEL ANDROID_LOG_INFO
#else
#define LOG_MIN_LEVEL ANDROID_LOG_VERBOSE
#endif
#endif

static inline int ai_should_log(int priority) {
    return priority >= LOG_MIN_LEVEL;
}

#if LOG_MIN_LEVEL <= ANDROID_LOG_VERBOSE
#define LOGv(...) do { if (ai_should_log(ANDROID_LOG_VERBOSE)) __android_log_print(ANDROID_LOG_VERBOSE, LOG_TAG, __VA_ARGS__); } while (0)
#else
#define LOGv(...) ((void)0)
#endif

#if LOG_MIN_LEVEL <= ANDROID_LOG_DEBUG
#define LOGd(...) do { if (ai_should_log(ANDROID_LOG_DEBUG)) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__); } while (0)
#else
#define LOGd(...) ((void)0)
#endif

#if LOG_MIN_LEVEL <= ANDROID_LOG_INFO
#define LOGi(...) do { if (ai_should_log(ANDROID_LOG_INFO)) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__); } while (0)
#else
#define LOGi(...) ((void)0)
#endif

#if LOG_MIN_LEVEL <= ANDROID_LOG_WARN
#define LOGw(...) do { if (ai_should_log(ANDROID_LOG_WARN)) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__); } while (0)
#else
#define LOGw(...) ((void)0)
#endif

#if LOG_MIN_LEVEL <= ANDROID_LOG_ERROR
#define LOGe(...) do { if (ai_should_log(ANDROID_LOG_ERROR)) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__); } while (0)
#else
#define LOGe(...) ((void)0)
#endif

static inline void aichat_android_log_callback(enum ggml_log_level level, const char *text, void *user) {
    (void) text;
    (void) user;
    // Upstream messages can contain user/model text; keep Android logs content-free.
    if (level == GGML_LOG_LEVEL_ERROR) {
        __android_log_write(ANDROID_LOG_ERROR, LOG_TAG, "llama.cpp reported a native runtime error");
    }
}
