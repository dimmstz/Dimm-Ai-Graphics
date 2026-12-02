#include <jni.h>
#include <android/log.h>
#include <vulkan/vulkan.h>
#include <sstream>
#include <string>
#include <vector>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <mutex>
#include "sharpen_spv.h"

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



static std::mutex gBackendMutex;
static std::string gLastBackend = "Ainda não executado";
static void setBackend(const std::string& value) {
    std::lock_guard<std::mutex> lock(gBackendMutex);
    gLastBackend = value;
}
static bool vkCheck(VkResult result) { return result == VK_SUCCESS; }

static bool runVulkanSharpen(const std::vector<jint>& source, int width, int height,
                             float strength, std::vector<jint>& output) {
    const VkDeviceSize bytes = static_cast<VkDeviceSize>(source.size()) * sizeof(uint32_t);
    if (bytes == 0 || bytes > 256ull * 1024ull * 1024ull) return false;

    VkInstance instance = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    VkBuffer inputBuffer = VK_NULL_HANDLE, outputBuffer = VK_NULL_HANDLE;
    VkDeviceMemory inputMemory = VK_NULL_HANDLE, outputMemory = VK_NULL_HANDLE;
    VkShaderModule shader = VK_NULL_HANDLE;
    VkDescriptorSetLayout setLayout = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout = VK_NULL_HANDLE;
    VkPipeline pipeline = VK_NULL_HANDLE;
    VkDescriptorPool descriptorPool = VK_NULL_HANDLE;
    VkCommandPool commandPool = VK_NULL_HANDLE;
    VkCommandBuffer command = VK_NULL_HANDLE;
    VkQueue queue = VK_NULL_HANDLE;
    bool success = false;
    void* mappedInput = nullptr;
    void* mappedOutput = nullptr;

    do {
        VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
        app.pApplicationName = "DIMM Graphics Compute";
        app.apiVersion = VK_API_VERSION_1_0;
        VkInstanceCreateInfo ici{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
        ici.pApplicationInfo = &app;
        if (!vkCheck(vkCreateInstance(&ici, nullptr, &instance))) break;

        uint32_t deviceCount = 0;
        if (!vkCheck(vkEnumeratePhysicalDevices(instance, &deviceCount, nullptr)) || deviceCount == 0) break;
        std::vector<VkPhysicalDevice> physicals(deviceCount);
        if (!vkCheck(vkEnumeratePhysicalDevices(instance, &deviceCount, physicals.data()))) break;

        VkPhysicalDevice physical = VK_NULL_HANDLE;
        uint32_t queueFamily = UINT32_MAX;
        for (VkPhysicalDevice candidate : physicals) {
            uint32_t count = 0;
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, &count, nullptr);
            std::vector<VkQueueFamilyProperties> families(count);
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, &count, families.data());
            for (uint32_t i = 0; i < count; ++i) {
                if (families[i].queueCount > 0 && (families[i].queueFlags & VK_QUEUE_COMPUTE_BIT)) {
                    physical = candidate; queueFamily = i; break;
                }
            }
            if (physical != VK_NULL_HANDLE) break;
        }
        if (physical == VK_NULL_HANDLE) break;

        VkPhysicalDeviceProperties properties{};
        vkGetPhysicalDeviceProperties(physical, &properties);
        if (bytes > properties.limits.maxStorageBufferRange ||
            properties.limits.maxComputeWorkGroupSize[0] < 16u ||
            properties.limits.maxComputeWorkGroupSize[1] < 16u ||
            properties.limits.maxComputeWorkGroupInvocations < 256u ||
            static_cast<uint32_t>(width) > properties.limits.maxComputeWorkGroupCount[0] * 16u ||
            static_cast<uint32_t>(height) > properties.limits.maxComputeWorkGroupCount[1] * 16u) break;

        const float priority = 1.0f;
        VkDeviceQueueCreateInfo qci{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
        qci.queueFamilyIndex = queueFamily; qci.queueCount = 1; qci.pQueuePriorities = &priority;
        VkDeviceCreateInfo dci{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
        dci.queueCreateInfoCount = 1; dci.pQueueCreateInfos = &qci;
        if (!vkCheck(vkCreateDevice(physical, &dci, nullptr, &device))) break;
        vkGetDeviceQueue(device, queueFamily, 0, &queue);

        VkBufferCreateInfo bci{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        bci.size = bytes;
        bci.usage = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
        bci.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
        if (!vkCheck(vkCreateBuffer(device, &bci, nullptr, &inputBuffer)) ||
            !vkCheck(vkCreateBuffer(device, &bci, nullptr, &outputBuffer))) break;

        VkMemoryRequirements inputRequirements{}, outputRequirements{};
        vkGetBufferMemoryRequirements(device, inputBuffer, &inputRequirements);
        vkGetBufferMemoryRequirements(device, outputBuffer, &outputRequirements);
        VkPhysicalDeviceMemoryProperties memoryProperties{};
        vkGetPhysicalDeviceMemoryProperties(physical, &memoryProperties);
        uint32_t memoryType = UINT32_MAX;
        const uint32_t compatibleTypes = inputRequirements.memoryTypeBits & outputRequirements.memoryTypeBits;
        for (uint32_t i = 0; i < memoryProperties.memoryTypeCount; ++i) {
            const VkMemoryPropertyFlags flags = memoryProperties.memoryTypes[i].propertyFlags;
            const bool compatible = (compatibleTypes & (1u << i)) != 0;
            const bool hostCoherent = (flags & (VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT |
                                                VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)) ==
                                               (VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT |
                                                VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
            if (compatible && hostCoherent) { memoryType = i; break; }
        }
        if (memoryType == UINT32_MAX) break;

        VkMemoryAllocateInfo inputAllocation{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        inputAllocation.allocationSize = inputRequirements.size;
        inputAllocation.memoryTypeIndex = memoryType;
        if (!vkCheck(vkAllocateMemory(device, &inputAllocation, nullptr, &inputMemory)) ||
            !vkCheck(vkBindBufferMemory(device, inputBuffer, inputMemory, 0)) ||
            !vkCheck(vkMapMemory(device, inputMemory, 0, bytes, 0, &mappedInput))) break;

        VkMemoryAllocateInfo outputAllocation{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        outputAllocation.allocationSize = outputRequirements.size;
        outputAllocation.memoryTypeIndex = memoryType;
        if (!vkCheck(vkAllocateMemory(device, &outputAllocation, nullptr, &outputMemory)) ||
            !vkCheck(vkBindBufferMemory(device, outputBuffer, outputMemory, 0)) ||
            !vkCheck(vkMapMemory(device, outputMemory, 0, bytes, 0, &mappedOutput))) break;

        std::memcpy(mappedInput, source.data(), static_cast<size_t>(bytes));

        VkShaderModuleCreateInfo smci{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
        smci.codeSize = kDimmSharpenShaderSize; smci.pCode = kDimmSharpenShader;
        if (!vkCheck(vkCreateShaderModule(device, &smci, nullptr, &shader))) break;

        VkDescriptorSetLayoutBinding bindings[2]{};
        for (uint32_t i = 0; i < 2; ++i) {
            bindings[i].binding = i; bindings[i].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
            bindings[i].descriptorCount = 1; bindings[i].stageFlags = VK_SHADER_STAGE_COMPUTE_BIT;
        }
        VkDescriptorSetLayoutCreateInfo slci{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        slci.bindingCount = 2; slci.pBindings = bindings;
        if (!vkCheck(vkCreateDescriptorSetLayout(device, &slci, nullptr, &setLayout))) break;

        VkPushConstantRange push{};
        push.stageFlags = VK_SHADER_STAGE_COMPUTE_BIT; push.offset = 0; push.size = 12;
        VkPipelineLayoutCreateInfo plci{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        plci.setLayoutCount = 1; plci.pSetLayouts = &setLayout;
        plci.pushConstantRangeCount = 1; plci.pPushConstantRanges = &push;
        if (!vkCheck(vkCreatePipelineLayout(device, &plci, nullptr, &pipelineLayout))) break;

        VkPipelineShaderStageCreateInfo stage{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO};
        stage.stage = VK_SHADER_STAGE_COMPUTE_BIT; stage.module = shader; stage.pName = "main";
        VkComputePipelineCreateInfo cpci{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
        cpci.stage = stage; cpci.layout = pipelineLayout;
        if (!vkCheck(vkCreateComputePipelines(device, VK_NULL_HANDLE, 1, &cpci, nullptr, &pipeline))) break;

        VkDescriptorPoolSize poolSize{VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, 2};
        VkDescriptorPoolCreateInfo dpci{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        dpci.maxSets = 1; dpci.poolSizeCount = 1; dpci.pPoolSizes = &poolSize;
        if (!vkCheck(vkCreateDescriptorPool(device, &dpci, nullptr, &descriptorPool))) break;
        VkDescriptorSetAllocateInfo dsai{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        dsai.descriptorPool = descriptorPool; dsai.descriptorSetCount = 1; dsai.pSetLayouts = &setLayout;
        VkDescriptorSet descriptorSet = VK_NULL_HANDLE;
        if (!vkCheck(vkAllocateDescriptorSets(device, &dsai, &descriptorSet))) break;
        VkDescriptorBufferInfo bufferInfos[2] = {{inputBuffer, 0, bytes}, {outputBuffer, 0, bytes}};
        VkWriteDescriptorSet writes[2]{};
        for (uint32_t i = 0; i < 2; ++i) {
            writes[i].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
            writes[i].dstSet = descriptorSet; writes[i].dstBinding = i;
            writes[i].descriptorCount = 1; writes[i].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
            writes[i].pBufferInfo = &bufferInfos[i];
        }
        vkUpdateDescriptorSets(device, 2, writes, 0, nullptr);

        VkCommandPoolCreateInfo cpci2{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        cpci2.queueFamilyIndex = queueFamily;
        if (!vkCheck(vkCreateCommandPool(device, &cpci2, nullptr, &commandPool))) break;
        VkCommandBufferAllocateInfo cbai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        cbai.commandPool = commandPool; cbai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY; cbai.commandBufferCount = 1;
        if (!vkCheck(vkAllocateCommandBuffers(device, &cbai, &command))) break;
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        if (!vkCheck(vkBeginCommandBuffer(command, &begin))) break;
        VkMemoryBarrier hostToCompute{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
        hostToCompute.srcAccessMask = VK_ACCESS_HOST_WRITE_BIT;
        hostToCompute.dstAccessMask = VK_ACCESS_SHADER_READ_BIT;
        vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_HOST_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                             0, 1, &hostToCompute, 0, nullptr, 0, nullptr);
        vkCmdBindPipeline(command, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
        vkCmdBindDescriptorSets(command, VK_PIPELINE_BIND_POINT_COMPUTE, pipelineLayout, 0, 1, &descriptorSet, 0, nullptr);
        struct Params { uint32_t width; uint32_t height; float strength; } params{
            static_cast<uint32_t>(width), static_cast<uint32_t>(height), std::clamp(strength, 0.0f, 1.0f)};
        vkCmdPushConstants(command, pipelineLayout, VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(params), &params);
        vkCmdDispatch(command, (static_cast<uint32_t>(width) + 15u) / 16u,
                      (static_cast<uint32_t>(height) + 15u) / 16u, 1);
        VkMemoryBarrier computeToHost{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
        computeToHost.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
        computeToHost.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
        vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                             0, 1, &computeToHost, 0, nullptr, 0, nullptr);
        if (!vkCheck(vkEndCommandBuffer(command))) break;
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1; submit.pCommandBuffers = &command;
        if (!vkCheck(vkQueueSubmit(queue, 1, &submit, VK_NULL_HANDLE)) || !vkCheck(vkQueueWaitIdle(queue))) break;
        output.resize(source.size());
        std::memcpy(output.data(), mappedOutput, static_cast<size_t>(bytes));
        success = true;
    } while (false);

    if (device != VK_NULL_HANDLE) {
        if (mappedInput) vkUnmapMemory(device, inputMemory);
        if (mappedOutput) vkUnmapMemory(device, outputMemory);
        if (commandPool) vkDestroyCommandPool(device, commandPool, nullptr);
        if (descriptorPool) vkDestroyDescriptorPool(device, descriptorPool, nullptr);
        if (pipeline) vkDestroyPipeline(device, pipeline, nullptr);
        if (pipelineLayout) vkDestroyPipelineLayout(device, pipelineLayout, nullptr);
        if (setLayout) vkDestroyDescriptorSetLayout(device, setLayout, nullptr);
        if (shader) vkDestroyShaderModule(device, shader, nullptr);
        if (inputBuffer) vkDestroyBuffer(device, inputBuffer, nullptr);
        if (outputBuffer) vkDestroyBuffer(device, outputBuffer, nullptr);
        if (inputMemory) vkFreeMemory(device, inputMemory, nullptr);
        if (outputMemory) vkFreeMemory(device, outputMemory, nullptr);
        vkDestroyDevice(device, nullptr);
    }
    if (instance) vkDestroyInstance(instance, nullptr);
    return success;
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

    std::vector<jint> output;
    const bool usedVulkan = runVulkanSharpen(source, width, height, strength, output);
    if (usedVulkan) {
        setBackend("Vulkan Compute (GPU)");
    } else {
        output = source;
        setBackend("C++ CPU (fallback Vulkan indisponível/falhou)");
    }
    const float amount = std::clamp(static_cast<float>(strength), 0.0f, 1.0f);
    if (!usedVulkan && amount > 0.001f) {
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


extern "C" JNIEXPORT jstring JNICALL
Java_com_dimm_aigraphics_NativeImageProcessor_nativeLastBackend(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(gBackendMutex);
    return env->NewStringUTF(gLastBackend.c_str());
}
