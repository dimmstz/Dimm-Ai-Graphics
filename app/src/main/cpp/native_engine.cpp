#include <jni.h>
#include <android/log.h>
#include <vulkan/vulkan.h>
#include <sstream>
#include <string>
#include <vector>

#define LOG_TAG "DIMM-AI-Graphics"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_dimm_aigraphics_MainActivity_nativeGpuInfo(JNIEnv* env, jobject) {
    uint32_t count = 0;
    VkResult result = vkEnumeratePhysicalDevices(VK_NULL_HANDLE, &count, nullptr);
    // A null instance is not valid for Vulkan enumeration. Report unavailable until
    // the engine creates a VkInstance with validated Android surface extensions.
    (void)result;
    const std::string info =
        "Vulkan loader linked; physical-device enumeration requires engine VkInstance initialization.";
    LOGI("%s", info.c_str());
    return env->NewStringUTF(info.c_str());
}
