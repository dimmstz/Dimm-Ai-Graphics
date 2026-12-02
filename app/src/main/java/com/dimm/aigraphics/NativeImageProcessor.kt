package com.dimm.aigraphics

/**
 * Native spatial detail filter for frames owned by DIMM AI Graphics.
 * It does not intercept or modify frames rendered by other applications.
 */
object NativeImageProcessor {
    init {
        System.loadLibrary("dimm_graphics")
    }

    /**
     * Applies a bounded 3x3 Gaussian unsharp mask to an ARGB_8888 pixel buffer.
     * @param pixels row-major ARGB pixels
     * @param width image width
     * @param height image height
     * @param strength sharpening strength in the 0.0..1.0 range
     * @return processed ARGB pixels, or null when dimensions/input are invalid
     */
    external fun nativeLastBackend(): String

    external fun nativeSharpenArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        strength: Float
    ): IntArray?
}
