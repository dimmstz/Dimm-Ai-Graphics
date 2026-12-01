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
    VkApplicationInfo appInfo{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    appInfo.pApplicationName = "DIMM AI Graphics";
    appInfo.applicationVersion = VK_MAKE_VERSION(0, 1, 0);
    appInfo.pEngineName = "DIMM Neural Graphics";
    appInfo.engineVersion = VK_MAKE_VERSION(0, 1, 0);
    appInfo.apiVersion = VK_API_VERSION_1_0;

    VkInstanceCreateInfo createInfo{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    createInfo.pApplicationInfo = &appInfo;

    VkInstance instance = VK_NULL_HANDLE;
    VkResult result = vkCreateInstance(&createInfo, nullptr, &instance);
    if (result != VK_SUCCESS) {
        std::ostringstream error;
        error << "Vulkan indisponível ou falha ao criar VkInstance (VkResult "
              << static_cast<int>(result) << ").";
        return env->NewStringUTF(error.str().c_str());
    }

    uint32_t count = 0;
    result = vkEnumeratePhysicalDevices(instance, &count, nullptr);
    if (result != VK_SUCCESS || count == 0) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("Vulkan ativo, mas nenhuma GPU física foi enumerada.");
    }

    std::vector<VkPhysicalDevice> devices(count);
    result = vkEnumeratePhysicalDevices(instance, &count, devices.data());
    if (result != VK_SUCCESS) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("Falha ao enumerar dispositivos Vulkan.");
    }

    VkPhysicalDeviceProperties properties{};
    vkGetPhysicalDeviceProperties(devices.front(), &properties);
    std::ostringstream info;
    info << properties.deviceName
         << " | Vulkan " << VK_VERSION_MAJOR(properties.apiVersion)
         << "." << VK_VERSION_MINOR(properties.apiVersion)
         << " | vendor 0x" << std::hex << properties.vendorID
         << " | devices " << std::dec << count;

    vkDestroyInstance(instance, nullptr);
    LOGI("%s", info.str().c_str());
    return env->NewStringUTF(info.str().c_str());
}
