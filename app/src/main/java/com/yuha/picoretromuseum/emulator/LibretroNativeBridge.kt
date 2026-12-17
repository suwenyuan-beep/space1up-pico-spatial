package com.yuha.picoretromuseum.emulator

import android.graphics.Bitmap

/**
 * Thin JNI wrapper around `libretro_bridge.cpp`.
 * Gracefully reports `isNativeAvailable = false` in JVM unit tests where native libraries are absent.
 */
object LibretroNativeBridge {
    val isNativeAvailable: Boolean = runCatching {
        System.loadLibrary("retro_bridge")
    }.isSuccess

    external fun nativeLoadCore(corePath: String, systemDir: String, saveDir: String): Boolean
    external fun nativeLoadRom(romPath: String): Boolean
    external fun nativeRunFrame()
    external fun nativeReset()
    external fun nativeCheatReset()
    external fun nativeCheatSet(index: Int, enabled: Boolean, code: String)
    external fun nativeUnload()
    external fun nativeSetInputMask(port: Int, mask: Int)
    external fun nativeGetFrameWidth(): Int
    external fun nativeGetFrameHeight(): Int
    external fun nativeGetFps(): Double
    external fun nativeGetSampleRate(): Double
    external fun nativeCopyFrameToBitmap(bitmap: Bitmap): Boolean
    external fun nativeDrainAudio(outPcm: ShortArray): Int
    external fun nativeSaveState(): ByteArray?
    external fun nativeLoadState(state: ByteArray): Boolean
    external fun nativeGetSram(): ByteArray?
    external fun nativeSetSram(sram: ByteArray): Boolean
}
