#include <jni.h>
#include <android/log.h>
#include <string>

#define LOG_TAG "DIMM-AI-Graphics"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_dimm_aigraphics_MainActivity_nativeEngineInfo(JNIEnv* env, jobject) {
    const std::string info = "DIMM Native Engine foundation | C++20 | Vulkan backend planned";
    LOGI("%s", info.c_str());
    return env->NewStringUTF(info.c_str());
}
