# DIMM AI Graphics

Kotlin-first Android graphics research project. Native C++20 is reserved for performance-critical processing and future Vulkan compute/rendering backends.

## Foundation 0.1.0

- Android app shell using Kotlin and Jetpack Compose.
- Dark premium dashboard with Leve, Equilibrado and Pesado profiles.
- Native C++20 library scaffold through JNI/CMake.
- GitHub Actions debug APK workflow.
- No game interception, frame injection, upscaling, or frame generation is implemented yet. UI toggles are prototypes only.

## Roadmap

1. GPU/device capability detection (Vulkan first, GLES fallback).
2. Benchmark harness and thermal/power telemetry.
3. Standalone image-processing pipeline with reproducible test images.
4. Spatial upscaling and edge-adaptive sharpening.
5. Temporal reconstruction when motion vectors/history are available.
6. Per-game integrations where technically and legally supported.
7. Adreno and Mali backend validation.

## Important technical boundary

A regular Android application cannot transparently replace the renderer or inject post-processing into arbitrary third-party games. System-wide enhancement requires privileged OS/vendor integration, supported game APIs, or a compatible graphics layer. Screen capture alone is not an equivalent low-latency rendering path.

## Build

Open in Android Studio with JDK 17, Android SDK 35 and CMake 3.22+. Run `gradle assembleDebug` (or import and build using Android Studio).
