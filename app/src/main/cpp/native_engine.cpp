#include <jni.h>
#include <android/log.h>
#include <vulkan/vulkan.h>
#include <sstream>
#include <string>
#include <vector>
#include <algorithm>
#include <cstdint>

#define LOG_TAG "DIMM-AI-Graphics"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

static std::string vendorName(uint32_t id) {
    switch (id) {
        case 0x5143: return "Qualcomm";
        case 0x13B5: return "ARM";
        case 0x1010: return "Imagination Technologies";
        case 0x1002: return "AMD";
        case 0x8086: return "Intel";
        case 0x10DE: return "NVIDIA";
        default: return "Unknown";
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dimm_aigraphics_MainActivity_nativeGpuInfo(JNIEnv* env, jobject) {
    VkApplicationInfo appInfo{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    appInfo.pApplicationName = "DIMM AI Graphics";
    appInfo.applicationVersion = VK_MAKE_VERSION(0, 2, 0);
    appInfo.pEngineName = "DIMM Neural Graphics";
    appInfo.engineVersion = VK_MAKE_VERSION(0, 2, 0);
    appInfo.apiVersion = VK_API_VERSION_1_0;

    VkInstanceCreateInfo createInfo{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    createInfo.pApplicationInfo = &appInfo;
    VkInstance instance = VK_NULL_HANDLE;
    const VkResult createResult = vkCreateInstance(&createInfo, nullptr, &instance);
    if (createResult != VK_SUCCESS) {
        std::ostringstream error;
        error << "status=unavailable\nerror=vkCreateInstance:" << static_cast<int>(createResult);
        return env->NewStringUTF(error.str().c_str());
    }

    uint32_t deviceCount = 0;
    VkResult result = vkEnumeratePhysicalDevices(instance, &deviceCount, nullptr);
    if (result != VK_SUCCESS || deviceCount == 0) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("status=unavailable\nerror=no_physical_device");
    }

    std::vector<VkPhysicalDevice> devices(deviceCount);
    result = vkEnumeratePhysicalDevices(instance, &deviceCount, devices.data());
    if (result != VK_SUCCESS || devices.empty()) {
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF("status=unavailable\nerror=enumeration_failed");
    }

    VkPhysicalDevice selected = devices.front();
    for (const auto device : devices) {
        uint32_t count = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(device, &count, nullptr);
        std::vector<VkQueueFamilyProperties> families(count);
        if (count > 0) vkGetPhysicalDeviceQueueFamilyProperties(device, &count, families.data());
        bool graphics = false, compute = false;
        for (const auto& family : families) {
            if (family.queueCount == 0) continue;
            graphics = graphics || (family.queueFlags & VK_QUEUE_GRAPHICS_BIT);
            compute = compute || (family.queueFlags & VK_QUEUE_COMPUTE_BIT);
        }
        if (graphics && compute) { selected = device; break; }
    }

    VkPhysicalDeviceProperties properties{};
    VkPhysicalDeviceFeatures features{};
    vkGetPhysicalDeviceProperties(selected, &properties);
    vkGetPhysicalDeviceFeatures(selected, &features);

    uint32_t familyCount = 0;
    vkGetPhysicalDeviceQueueFamilyProperties(selected, &familyCount, nullptr);
    std::vector<VkQueueFamilyProperties> families(familyCount);
    if (familyCount > 0) vkGetPhysicalDeviceQueueFamilyProperties(selected, &familyCount, families.data());
    bool graphicsQueue = false, computeQueue = false;
    for (const auto& family : families) {
        if (family.queueCount == 0) continue;
        graphicsQueue = graphicsQueue || (family.queueFlags & VK_QUEUE_GRAPHICS_BIT);
        computeQueue = computeQueue || (family.queueFlags & VK_QUEUE_COMPUTE_BIT);
    }

    std::ostringstream info;
    info << "status=available"
         << "\nname=" << properties.deviceName
         << "\nvendor=" << vendorName(properties.vendorID)
         << "\nvendor_id=" << properties.vendorID
         << "\ndevice_id=" << properties.deviceID
         << "\napi=" << VK_VERSION_MAJOR(properties.apiVersion) << "." << VK_VERSION_MINOR(properties.apiVersion)
         << "\ndriver_version=" << properties.driverVersion
         << "\nmax_image_2d=" << properties.limits.maxImageDimension2D
         << "\ncompute_invocations=" << properties.limits.maxComputeWorkGroupInvocations
         << "\ncompute_shared_memory=" << properties.limits.maxComputeSharedMemorySize
         << "\ngraphics_queue=" << (graphicsQueue ? "yes" : "no")
         << "\ncompute_queue=" << (computeQueue ? "yes" : "no")
         << "\ngeometry_shader=" << (features.geometryShader ? "yes" : "no")
         << "\ntessellation_shader=" << (features.tessellationShader ? "yes" : "no")
         << "\nshader_int16=" << (features.shaderInt16 ? "yes" : "no")
         << "\ndevice_count=" << deviceCount;

    vkDestroyInstance(instance, nullptr);
    LOGI("GPU probe completed: %s", properties.deviceName);
    return env->NewStringUTF(info.str().c_str());
}


// Spatial detail reconstruction for DIMM-owned frames only.
// This is a real CPU reference implementation, not DLSS and not a game injector.
extern "C" JNIEXPORT jintArray JNICALL
Java_com_dimm_aigraphics_NativeImageProcessor_nativeSharpenArgb(
        JNIEnv* env, jobject, jintArray input, jint width, jint height, jfloat strength) {
    if (input == nullptr || width < 3 || height < 3 ||
        static_cast<int64_t>(width) * height > 16000000LL) {
        return nullptr;
    }
    const jsize length = env->GetArrayLength(input);
    const int64_t expected = static_cast<int64_t>(width) * height;
    if (length != expected) return nullptr;

    std::vector<jint> source(static_cast<size_t>(length));
    env->GetIntArrayRegion(input, 0, length, source.data());
    if (env->ExceptionCheck()) return nullptr;

    std::vector<jint> output = source;
    const float amount = std::clamp(static_cast<float>(strength), 0.0f, 1.0f);
    if (amount > 0.001f) {
        auto channel = [](jint pixel, int shift) -> float {
            return static_cast<float>((static_cast<uint32_t>(pixel) >> shift) & 0xFFu);
        };
        auto pack = [](float a, float r, float g, float b) -> jint {
            const auto c = [](float v) -> uint32_t {
                return static_cast<uint32_t>(std::clamp(v, 0.0f, 255.0f) + 0.5f);
            };
            return static_cast<jint>((c(a) << 24) | (c(r) << 16) | (c(g) << 8) | c(b));
        };

        for (int y = 1; y < height - 1; ++y) {
            for (int x = 1; x < width - 1; ++x) {
                const int i = y * width + x;
                const jint center = source[static_cast<size_t>(i)];
                float blur[3] = {0.f, 0.f, 0.f};
                // 3x3 Gaussian kernel: 1 2 1 / 2 4 2 / 1 2 1.
                constexpr int weights[3][3] = {{1,2,1},{2,4,2},{1,2,1}};
                for (int ky = -1; ky <= 1; ++ky) {
                    for (int kx = -1; kx <= 1; ++kx) {
                        const jint p = source[static_cast<size_t>((y + ky) * width + x + kx)];
                        const float w = static_cast<float>(weights[ky + 1][kx + 1]) / 16.f;
                        blur[0] += channel(p, 16) * w;
                        blur[1] += channel(p, 8) * w;
                        blur[2] += channel(p, 0) * w;
                    }
                }
                output[static_cast<size_t>(i)] = pack(
                    channel(center, 24),
                    channel(center, 16) + amount * (channel(center, 16) - blur[0]),
                    channel(center, 8) + amount * (channel(center, 8) - blur[1]),
                    channel(center, 0) + amount * (channel(center, 0) - blur[2]));
            }
        }
    }

    jintArray result = env->NewIntArray(length);
    if (result == nullptr) return nullptr;
    env->SetIntArrayRegion(result, 0, length, output.data());
    return result;
}
