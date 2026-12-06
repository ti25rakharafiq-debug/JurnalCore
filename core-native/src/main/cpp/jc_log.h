#pragma once
#include <android/log.h>
#define JC_TAG "JurnalCoreNative"
#define JC_LOGI(...) __android_log_print(ANDROID_LOG_INFO, JC_TAG, __VA_ARGS__)
#define JC_LOGW(...) __android_log_print(ANDROID_LOG_WARN, JC_TAG, __VA_ARGS__)
#define JC_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, JC_TAG, __VA_ARGS__)
