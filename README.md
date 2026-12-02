# DIMM AI Graphics

Android game-library launcher and mobile graphics research project. Kotlin + Jetpack Compose provides the installed-app library and launch flow; native C++20/JNI probes Vulkan GPU capabilities and is the foundation for future image-processing experiments.

## Milestone 0.3.0 — Game Library

- Scans installed launchable applications using Android package visibility.
- Identifies apps whose Android manifest category is `CATEGORY_GAME`.
- Shows the real installed application icon and label.
- Launches the selected application through its Android launcher intent.
- Includes Games, All Apps and Favorites filters, text search, refresh and persistent favorites.
- Premium dark interface with custom DIMM launcher icon.
- Native Vulkan capability probe remains available and reports GPU/vendor/API/queue details.
- CI builds a debug APK using pinned JDK 17, Gradle 8.9, Android SDK 35, NDK 27.2.12479018 and CMake 3.22.1.

## Graphics integration status — important

The current launcher opens the original installed game. It does **not** yet alter the game's rendered frames.

A normal third-party Android app cannot silently replace another app's Vulkan/OpenGL renderer, inject arbitrary shaders, change its internal render resolution, or guarantee higher FPS. Android package visibility and launching are ordinary app capabilities; cross-process rendering modification is not.

Real per-game post-processing needs a supported integration path, such as:
- an integration built into the game or its engine;
- an Android/OEM graphics-driver or Game Mode interface with permission to control that title;
- a compatible system graphics layer installed and enabled through supported developer/system mechanisms;
- a privileged/rooted environment with device-specific Vulkan layer support.

A MediaProjection screen capture can capture displayed content only after user consent. It is a separate, higher-latency capture pipeline and does not modify the game's original rendering. It is not represented here as game-frame injection.

## Current limitations

- Vulkan probe is capability detection, not a game renderer.
- No frame interception, Vulkan layer injection, temporal reconstruction, upscaling, sharpening or frame generation is connected to third-party games.
- The Favorites list and game launching are functional; the graphics pipeline is still research work.
- Game discovery depends on Android package visibility and whether the game exposes a launcher activity. Some games may not declare the Android game category and will appear under **Todos** instead of **Jogos**.
- Performance and thermal behavior must be validated on real Adreno and Mali devices.

## Roadmap

1. Validate game discovery and launch behavior across Android 10–16.
2. Add per-device Vulkan benchmark workloads and GPU/thermal telemetry.
3. Implement a standalone Vulkan image-processing pipeline with test inputs and measurable quality/performance results.
4. Investigate supported per-game graphics-layer integrations for specific Android devices.
5. Implement spatial upscaling and edge-adaptive sharpening only in a pipeline that receives frames legitimately.
6. Validate Adreno and Mali separately, beginning with lower-end devices.

## Build

Requirements: JDK 17, Android SDK 35, Android NDK 27.2.12479018 and CMake 3.22.1.

```bash
gradle --no-daemon assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

The launcher requests `QUERY_ALL_PACKAGES` because discovering installed games and launchable apps is its core functionality. Distribution through Google Play would be subject to Google's package-visibility policy review.


## Vulkan Compute — image lab

The Graphics Lab now includes a Vulkan 1.0 compute implementation for the 3×3 Gaussian unsharp-mask filter. The compute shader is compiled from `app/src/main/cpp/shaders/sharpen.comp` with `glslangValidator` during the native build and embedded as SPIR-V. The app attempts GPU compute for images opened inside DIMM and falls back to the C++ CPU reference filter if Vulkan instance/device/queue/buffer/pipeline execution is unavailable.

The processing screen reports the backend used by the most recent operation. GPU capability detection alone is not treated as proof that the compute filter ran. This feature processes DIMM-owned image buffers only; it does not inject into games or modify other apps.

Build prerequisites for the native target: Android NDK 27.2.12479018, CMake 3.22.1, Python 3, `glslang-tools` (`glslangValidator`), and `spirv-tools` (`spirv-val`). The GitHub Actions workflow compiles the shader, validates the generated SPIR-V for Vulkan 1.0, and then assembles the APK. A successful CI build validates compilation and packaging; runtime GPU execution still requires testing on a physical Android device and driver.
