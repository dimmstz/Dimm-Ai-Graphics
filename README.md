# DIMM AI Graphics

Kotlin-first Android graphics research project. Native C++20 is reserved for performance-critical processing and future Vulkan compute/rendering backends.

## Current milestone — 0.2.0 foundation

- Android application built with Kotlin and Jetpack Compose.
- Responsive dark dashboard for compact Android screens.
- Native C++20/JNI Vulkan probe.
- GPU vendor/family identification for Qualcomm Adreno, ARM Mali, PowerVR and other vendors where Vulkan reports a known vendor/device name.
- Reports Vulkan API/driver versions, device count, graphics/compute queue availability, texture dimension limit and selected compute limits/features.
- Hardware profile selector for Leve, Equilibrado and Pesado (configuration labels only at this stage).
- CI pins JDK 17, Gradle 8.9, Android SDK 35, NDK 27.2.12479018 and CMake 3.22.1.
- Debug APK is published as a GitHub Actions artifact when the workflow succeeds.

## Current limitations

- Super Resolution and Adaptive Sharpening controls are explicitly experimental UI placeholders. No upscaling or sharpening shader is connected yet.
- No game interception, frame injection, temporal reconstruction or frame generation is implemented.
- Vulkan capability detection does not itself prove that a device can sustain a particular game workload; benchmark and thermal validation are still required.
- A regular Android application cannot transparently replace the renderer or inject post-processing into arbitrary third-party games. System-wide enhancement requires privileged OS/vendor integration, supported game APIs, or a compatible graphics layer. Screen capture alone is not an equivalent low-latency rendering path.

## Roadmap

1. Benchmark harness with GPU timing, thermal/power telemetry and repeatable workloads.
2. Standalone image-processing pipeline with deterministic input/output test images.
3. Vulkan compute backend and device-specific feature checks.
4. Spatial upscaling and edge-adaptive sharpening, measured against quality/performance baselines.
5. Temporal reconstruction only when valid motion vectors and frame history are available.
6. Adreno and Mali device validation, beginning with lower-end hardware.
7. Per-game integrations where technically and legally supported.

## Build

Requirements: JDK 17, Android SDK 35, Android NDK 27.2.12479018 and CMake 3.22.1.

Run:

```bash
gradle --no-daemon assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
