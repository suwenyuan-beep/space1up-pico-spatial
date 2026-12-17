#include <android/bitmap.h>
#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstdarg>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <mutex>
#include <string>
#include <vector>

#include "libretro.h"

#define LOG_TAG "LibretroBridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

using FnRetroInit = void (*)();
using FnRetroDeinit = void (*)();
using FnRetroApiVersion = unsigned (*)();
using FnRetroGetSystemInfo = void (*)(struct retro_system_info*);
using FnRetroGetSystemAvInfo = void (*)(struct retro_system_av_info*);
using FnRetroSetEnvironment = void (*)(retro_environment_t);
using FnRetroSetVideoRefresh = void (*)(retro_video_refresh_t);
using FnRetroSetAudioSample = void (*)(retro_audio_sample_t);
using FnRetroSetAudioSampleBatch = void (*)(retro_audio_sample_batch_t);
using FnRetroSetInputPoll = void (*)(retro_input_poll_t);
using FnRetroSetInputState = void (*)(retro_input_state_t);
using FnRetroSetControllerPortDevice = void (*)(unsigned, unsigned);
using FnRetroReset = void (*)();
using FnRetroRun = void (*)();
using FnRetroSerializeSize = size_t (*)();
using FnRetroSerialize = bool (*)(void*, size_t);
using FnRetroUnserialize = bool (*)(const void*, size_t);
using FnRetroLoadGame = bool (*)(const struct retro_game_info*);
using FnRetroUnloadGame = void (*)();
using FnRetroGetMemoryData = void* (*)(unsigned);
using FnRetroGetMemorySize = size_t (*)(unsigned);
using FnRetroCheatReset = void (*)();
using FnRetroCheatSet = void (*)(unsigned, bool, const char*);

struct CoreSymbols {
    FnRetroInit init = nullptr;
    FnRetroDeinit deinit = nullptr;
    FnRetroApiVersion api_version = nullptr;
    FnRetroGetSystemInfo get_system_info = nullptr;
    FnRetroGetSystemAvInfo get_system_av_info = nullptr;
    FnRetroSetEnvironment set_environment = nullptr;
    FnRetroSetVideoRefresh set_video_refresh = nullptr;
    FnRetroSetAudioSample set_audio_sample = nullptr;
    FnRetroSetAudioSampleBatch set_audio_sample_batch = nullptr;
    FnRetroSetInputPoll set_input_poll = nullptr;
    FnRetroSetInputState set_input_state = nullptr;
    FnRetroSetControllerPortDevice set_controller_port_device = nullptr;
    FnRetroReset reset = nullptr;
    FnRetroRun run = nullptr;
    FnRetroSerializeSize serialize_size = nullptr;
    FnRetroSerialize serialize = nullptr;
    FnRetroUnserialize unserialize = nullptr;
    FnRetroLoadGame load_game = nullptr;
    FnRetroUnloadGame unload_game = nullptr;
    FnRetroGetMemoryData get_memory_data = nullptr;
    FnRetroGetMemorySize get_memory_size = nullptr;
    FnRetroCheatReset cheat_reset = nullptr;
    FnRetroCheatSet cheat_set = nullptr;
};

struct BridgeState {
    std::mutex coreMutex;
    std::mutex frameMutex;
    std::mutex audioMutex;

    void* dlHandle = nullptr;
    CoreSymbols sym{};

    bool coreInitialized = false;
    bool gameLoaded = false;
    bool needFullpath = false;

    std::string systemDir;
    std::string saveDir;
    std::string romPath;

    enum retro_pixel_format pixelFormat = RETRO_PIXEL_FORMAT_0RGB1555;
    double fps = 60.0;
    double sampleRate = 48000.0;

    unsigned frameWidth = 0;
    unsigned frameHeight = 0;
    std::vector<uint32_t> framePixels;

    std::vector<int16_t> audioBuffer;
    std::atomic<uint16_t> joypadMasks[2]{{0}, {0}};
};

BridgeState gState;

template <typename T>
bool resolveSymbol(void* handle, const char* name, T& outFn) {
    outFn = reinterpret_cast<T>(dlsym(handle, name));
    if (!outFn) {
        LOGE("Missing libretro symbol: %s (%s)", name, dlerror());
        return false;
    }
    return true;
}

std::string jstringToString(JNIEnv* env, jstring str) {
    if (!str) return {};
    const char* utf = env->GetStringUTFChars(str, nullptr);
    if (!utf) return {};
    std::string result(utf);
    env->ReleaseStringUTFChars(str, utf);
    return result;
}

void retroLogPrintf(enum retro_log_level level, const char* fmt, ...) {
    int prio = ANDROID_LOG_INFO;
    switch (level) {
        case RETRO_LOG_DEBUG: prio = ANDROID_LOG_DEBUG; break;
        case RETRO_LOG_INFO:  prio = ANDROID_LOG_INFO;  break;
        case RETRO_LOG_WARN:  prio = ANDROID_LOG_WARN;  break;
        case RETRO_LOG_ERROR: prio = ANDROID_LOG_ERROR; break;
        default: break;
    }
    va_list ap;
    va_start(ap, fmt);
    __android_log_vprint(prio, "LibretroCore", fmt, ap);
    va_end(ap);
}

bool RETRO_CALLCONV envCallback(unsigned cmd, void* data) {
    switch (cmd) {
        case RETRO_ENVIRONMENT_SET_ROTATION:
            return true;

        case RETRO_ENVIRONMENT_GET_CAN_DUPE: {
            if (data) *reinterpret_cast<bool*>(data) = true;
            return true;
        }

        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: {
            if (!data) return false;
            *reinterpret_cast<const char**>(data) = gState.systemDir.c_str();
            return true;
        }

        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY: {
            if (!data) return false;
            *reinterpret_cast<const char**>(data) = gState.saveDir.c_str();
            return true;
        }

        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: {
            if (!data) return false;
            auto fmt = *reinterpret_cast<const enum retro_pixel_format*>(data);
            if (fmt == RETRO_PIXEL_FORMAT_0RGB1555 ||
                fmt == RETRO_PIXEL_FORMAT_XRGB8888 ||
                fmt == RETRO_PIXEL_FORMAT_RGB565) {
                gState.pixelFormat = fmt;
                LOGI("Core pixel format set to %d", static_cast<int>(fmt));
                return true;
            }
            LOGW("Unsupported pixel format requested: %d", static_cast<int>(fmt));
            return false;
        }

        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_VARIABLES:
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_INTL:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_UPDATE_DISPLAY_CALLBACK:
            return true;

        case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: {
            if (data) *reinterpret_cast<unsigned*>(data) = 2;
            return true;
        }

        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: {
            if (data) *reinterpret_cast<bool*>(data) = false;
            return true;
        }

        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE: {
            if (!data) return false;
            auto* cb = reinterpret_cast<struct retro_log_callback*>(data);
            cb->log = retroLogPrintf;
            return true;
        }

        case RETRO_ENVIRONMENT_SET_GEOMETRY: {
            if (data) {
                const auto* geom = reinterpret_cast<const struct retro_game_geometry*>(data);
                LOGI("Core geometry updated: %ux%u (aspect %.3f)",
                     geom->base_width, geom->base_height, geom->aspect_ratio);
            }
            return true;
        }

        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS: {
            if (data) *reinterpret_cast<bool*>(data) = true;
            return true;
        }

        default:
            return false;
    }
}

inline uint32_t expand5To8(uint32_t c) {
    return (c << 3) | (c >> 2);
}

inline uint32_t expand6To8(uint32_t c) {
    return (c << 2) | (c >> 4);
}

void RETRO_CALLCONV videoRefreshCallback(const void* data, unsigned width, unsigned height, size_t pitch) {
    if (!data || width == 0 || height == 0) {
        return; // Dupe frame or invalid dimensions
    }

    const size_t totalPixels = static_cast<size_t>(width) * static_cast<size_t>(height);
    std::lock_guard<std::mutex> lock(gState.frameMutex);
    gState.frameWidth = width;
    gState.frameHeight = height;
    gState.framePixels.resize(totalPixels);

    const auto* srcBytes = static_cast<const uint8_t*>(data);
    uint32_t* dst = gState.framePixels.data();

    switch (gState.pixelFormat) {
        case RETRO_PIXEL_FORMAT_RGB565: {
            for (unsigned y = 0; y < height; ++y) {
                const auto* row = reinterpret_cast<const uint16_t*>(srcBytes + y * pitch);
                uint32_t* dstRow = dst + static_cast<size_t>(y) * width;
                for (unsigned x = 0; x < width; ++x) {
                    const uint16_t px = row[x];
                    const uint32_t r = expand5To8((px >> 11) & 0x1Fu);
                    const uint32_t g = expand6To8((px >> 5) & 0x3Fu);
                    const uint32_t b = expand5To8(px & 0x1Fu);
                    // Android ARGB_8888 is RGBA bytes in memory (0xAABBGGRR on little-endian)
                    dstRow[x] = 0xFF000000u | (b << 16) | (g << 8) | r;
                }
            }
            break;
        }
        case RETRO_PIXEL_FORMAT_XRGB8888: {
            for (unsigned y = 0; y < height; ++y) {
                const auto* row = reinterpret_cast<const uint32_t*>(srcBytes + y * pitch);
                uint32_t* dstRow = dst + static_cast<size_t>(y) * width;
                for (unsigned x = 0; x < width; ++x) {
                    const uint32_t px = row[x];
                    const uint32_t r = (px >> 16) & 0xFFu;
                    const uint32_t g = (px >> 8) & 0xFFu;
                    const uint32_t b = px & 0xFFu;
                    dstRow[x] = 0xFF000000u | (b << 16) | (g << 8) | r;
                }
            }
            break;
        }
        case RETRO_PIXEL_FORMAT_0RGB1555:
        default: {
            for (unsigned y = 0; y < height; ++y) {
                const auto* row = reinterpret_cast<const uint16_t*>(srcBytes + y * pitch);
                uint32_t* dstRow = dst + static_cast<size_t>(y) * width;
                for (unsigned x = 0; x < width; ++x) {
                    const uint16_t px = row[x];
                    const uint32_t r = expand5To8((px >> 10) & 0x1Fu);
                    const uint32_t g = expand5To8((px >> 5) & 0x1Fu);
                    const uint32_t b = expand5To8(px & 0x1Fu);
                    dstRow[x] = 0xFF000000u | (b << 16) | (g << 8) | r;
                }
            }
            break;
        }
    }
}

void RETRO_CALLCONV audioSampleCallback(int16_t left, int16_t right) {
    std::lock_guard<std::mutex> lock(gState.audioMutex);
    if (gState.audioBuffer.size() < 65536) {
        gState.audioBuffer.push_back(left);
        gState.audioBuffer.push_back(right);
    }
}

size_t RETRO_CALLCONV audioSampleBatchCallback(const int16_t* data, size_t frames) {
    if (!data || frames == 0) return 0;
    std::lock_guard<std::mutex> lock(gState.audioMutex);
    const size_t maxSamples = 65536;
    if (gState.audioBuffer.size() < maxSamples) {
        const size_t avail = (maxSamples - gState.audioBuffer.size()) / 2;
        const size_t copyFrames = std::min(frames, avail);
        gState.audioBuffer.insert(
            gState.audioBuffer.end(),
            data,
            data + copyFrames * 2
        );
    }
    return frames;
}

void RETRO_CALLCONV inputPollCallback() {
    // Input masks are updated atomically from JNI before retro_run().
}

int16_t RETRO_CALLCONV inputStateCallback(unsigned port, unsigned device, unsigned index, unsigned id) {
    if (port >= 2 || index != 0) return 0;
    if (device != RETRO_DEVICE_JOYPAD) return 0;

    const uint16_t mask = gState.joypadMasks[port].load(std::memory_order_relaxed);
    if (id == RETRO_DEVICE_ID_JOYPAD_MASK) {
        return static_cast<int16_t>(mask);
    }
    if (id < 16) {
        return (mask & (1u << id)) ? 1 : 0;
    }
    return 0;
}

void unloadCoreLocked() {
    if (gState.gameLoaded && gState.sym.unload_game) {
        gState.sym.unload_game();
    }
    gState.gameLoaded = false;

    if (gState.coreInitialized && gState.sym.deinit) {
        gState.sym.deinit();
    }
    gState.coreInitialized = false;

    if (gState.dlHandle) {
        dlclose(gState.dlHandle);
        gState.dlHandle = nullptr;
    }
    gState.sym = CoreSymbols{};
    gState.needFullpath = false;
    gState.pixelFormat = RETRO_PIXEL_FORMAT_0RGB1555;
    gState.fps = 60.0;
    gState.sampleRate = 48000.0;
    gState.romPath.clear();

    {
        std::lock_guard<std::mutex> flock(gState.frameMutex);
        gState.frameWidth = 0;
        gState.frameHeight = 0;
        gState.framePixels.clear();
    }
    {
        std::lock_guard<std::mutex> alock(gState.audioMutex);
        gState.audioBuffer.clear();
    }
    gState.joypadMasks[0].store(0, std::memory_order_relaxed);
    gState.joypadMasks[1].store(0, std::memory_order_relaxed);
}

std::string basenameOf(const std::string& path) {
    const auto pos = path.find_last_of('/');
    return (pos == std::string::npos) ? path : path.substr(pos + 1);
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeLoadCore(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jCorePath,
    jstring jSystemDir,
    jstring jSaveDir
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    unloadCoreLocked();

    const std::string corePath = jstringToString(env, jCorePath);
    gState.systemDir = jstringToString(env, jSystemDir);
    gState.saveDir = jstringToString(env, jSaveDir);

    void* handle = dlopen(corePath.c_str(), RTLD_LAZY);
    if (!handle) {
        const std::string soName = basenameOf(corePath);
        LOGW("dlopen(%s) failed (%s), retrying %s", corePath.c_str(), dlerror(), soName.c_str());
        handle = dlopen(soName.c_str(), RTLD_LAZY);
    }
    if (!handle) {
        LOGE("Failed to dlopen core %s: %s", corePath.c_str(), dlerror());
        return JNI_FALSE;
    }
    gState.dlHandle = handle;

    CoreSymbols& s = gState.sym;
    const bool ok =
        resolveSymbol(handle, "retro_init", s.init) &&
        resolveSymbol(handle, "retro_deinit", s.deinit) &&
        resolveSymbol(handle, "retro_api_version", s.api_version) &&
        resolveSymbol(handle, "retro_get_system_info", s.get_system_info) &&
        resolveSymbol(handle, "retro_get_system_av_info", s.get_system_av_info) &&
        resolveSymbol(handle, "retro_set_environment", s.set_environment) &&
        resolveSymbol(handle, "retro_set_video_refresh", s.set_video_refresh) &&
        resolveSymbol(handle, "retro_set_audio_sample", s.set_audio_sample) &&
        resolveSymbol(handle, "retro_set_audio_sample_batch", s.set_audio_sample_batch) &&
        resolveSymbol(handle, "retro_set_input_poll", s.set_input_poll) &&
        resolveSymbol(handle, "retro_set_input_state", s.set_input_state) &&
        resolveSymbol(handle, "retro_set_controller_port_device", s.set_controller_port_device) &&
        resolveSymbol(handle, "retro_reset", s.reset) &&
        resolveSymbol(handle, "retro_run", s.run) &&
        resolveSymbol(handle, "retro_serialize_size", s.serialize_size) &&
        resolveSymbol(handle, "retro_serialize", s.serialize) &&
        resolveSymbol(handle, "retro_unserialize", s.unserialize) &&
        resolveSymbol(handle, "retro_load_game", s.load_game) &&
        resolveSymbol(handle, "retro_unload_game", s.unload_game) &&
        resolveSymbol(handle, "retro_get_memory_data", s.get_memory_data) &&
        resolveSymbol(handle, "retro_get_memory_size", s.get_memory_size);

    // Optional cheat API symbols (present in fceumm, snes9x, mgba, genesis_plus_gx, fbneo, pcsx_rearmed)
    s.cheat_reset = reinterpret_cast<FnRetroCheatReset>(dlsym(handle, "retro_cheat_reset"));
    s.cheat_set = reinterpret_cast<FnRetroCheatSet>(dlsym(handle, "retro_cheat_set"));

    if (!ok) {
        unloadCoreLocked();
        return JNI_FALSE;
    }

    struct retro_system_info sysInfo{};
    s.get_system_info(&sysInfo);
    gState.needFullpath = sysInfo.need_fullpath;

    s.set_environment(envCallback);
    s.set_video_refresh(videoRefreshCallback);
    s.set_audio_sample(audioSampleCallback);
    s.set_audio_sample_batch(audioSampleBatchCallback);
    s.set_input_poll(inputPollCallback);
    s.set_input_state(inputStateCallback);

    s.init();
    gState.coreInitialized = true;

    LOGI("Loaded core: %s %s (API v%u, need_fullpath=%d)",
         sysInfo.library_name ? sysInfo.library_name : "unknown",
         sysInfo.library_version ? sysInfo.library_version : "",
         s.api_version(),
         static_cast<int>(gState.needFullpath));
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeLoadRom(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jRomPath
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (!gState.coreInitialized || !gState.sym.load_game) {
        LOGE("nativeLoadRom called before core initialized");
        return JNI_FALSE;
    }

    if (gState.gameLoaded && gState.sym.unload_game) {
        gState.sym.unload_game();
        gState.gameLoaded = false;
    }

    gState.romPath = jstringToString(env, jRomPath);
    struct retro_game_info gameInfo{};
    gameInfo.path = gState.romPath.c_str();
    gameInfo.meta = nullptr;

    std::vector<uint8_t> romBytes;
    if (!gState.needFullpath) {
        std::ifstream ifs(gState.romPath, std::ios::binary | std::ios::ate);
        if (!ifs) {
            LOGE("Failed to open ROM file: %s", gState.romPath.c_str());
            return JNI_FALSE;
        }
        const std::streamsize size = ifs.tellg();
        if (size <= 0) {
            LOGE("ROM file is empty or unreadable: %s", gState.romPath.c_str());
            return JNI_FALSE;
        }
        ifs.seekg(0, std::ios::beg);
        romBytes.resize(static_cast<size_t>(size));
        if (!ifs.read(reinterpret_cast<char*>(romBytes.data()), size)) {
            LOGE("Failed to read ROM bytes: %s", gState.romPath.c_str());
            return JNI_FALSE;
        }
        gameInfo.data = romBytes.data();
        gameInfo.size = romBytes.size();
    }

    if (!gState.sym.load_game(&gameInfo)) {
        LOGE("retro_load_game failed for: %s", gState.romPath.c_str());
        return JNI_FALSE;
    }
    gState.gameLoaded = true;

    gState.sym.set_controller_port_device(0, RETRO_DEVICE_JOYPAD);

    struct retro_system_av_info avInfo{};
    gState.sym.get_system_av_info(&avInfo);
    gState.fps = (avInfo.timing.fps > 1.0) ? avInfo.timing.fps : 60.0;
    gState.sampleRate = (avInfo.timing.sample_rate > 1000.0) ? avInfo.timing.sample_rate : 48000.0;

    LOGI("ROM loaded: %s | geom %ux%u | fps=%.4f | audio=%.1fHz",
         gState.romPath.c_str(),
         avInfo.geometry.base_width,
         avInfo.geometry.base_height,
         gState.fps,
         gState.sampleRate);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeRunFrame(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (!gState.gameLoaded || !gState.sym.run) return;
    {
        std::lock_guard<std::mutex> alock(gState.audioMutex);
        gState.audioBuffer.clear();
    }
    gState.sym.run();
}

JNIEXPORT void JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeReset(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (gState.gameLoaded && gState.sym.reset) {
        gState.sym.reset();
    }
}

JNIEXPORT void JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeCheatReset(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (gState.gameLoaded && gState.sym.cheat_reset) {
        gState.sym.cheat_reset();
    }
}

JNIEXPORT void JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeCheatSet(
    JNIEnv* env,
    jobject /*thiz*/,
    jint index,
    jboolean enabled,
    jstring code
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (!gState.gameLoaded || !gState.sym.cheat_set || !code) {
        return;
    }
    const char* codeChars = env->GetStringUTFChars(code, nullptr);
    if (codeChars) {
        gState.sym.cheat_set(static_cast<unsigned>(index), enabled == JNI_TRUE, codeChars);
        env->ReleaseStringUTFChars(code, codeChars);
    }
}

JNIEXPORT void JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeUnload(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    unloadCoreLocked();
}

JNIEXPORT void JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeSetInputMask(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint port,
    jint mask
) {
    if (port >= 0 && port < 2) {
        gState.joypadMasks[port].store(static_cast<uint16_t>(mask & 0xFFFF), std::memory_order_relaxed);
    }
}

JNIEXPORT jint JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeGetFrameWidth(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.frameMutex);
    return static_cast<jint>(gState.frameWidth);
}

JNIEXPORT jint JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeGetFrameHeight(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.frameMutex);
    return static_cast<jint>(gState.frameHeight);
}

JNIEXPORT jdouble JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeGetFps(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    return static_cast<jdouble>(gState.fps);
}

JNIEXPORT jdouble JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeGetSampleRate(
    JNIEnv* /*env*/,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    return static_cast<jdouble>(gState.sampleRate);
}

JNIEXPORT jboolean JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeCopyFrameToBitmap(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject bitmap
) {
    if (!bitmap) return JNI_FALSE;

    std::lock_guard<std::mutex> lock(gState.frameMutex);
    if (gState.frameWidth == 0 || gState.frameHeight == 0 || gState.framePixels.empty()) {
        return JNI_FALSE;
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return JNI_FALSE;
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        info.width != gState.frameWidth ||
        info.height != gState.frameHeight) {
        return JNI_FALSE;
    }

    void* dstPixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &dstPixels) != ANDROID_BITMAP_RESULT_SUCCESS || !dstPixels) {
        return JNI_FALSE;
    }

    const size_t rowBytes = static_cast<size_t>(gState.frameWidth) * sizeof(uint32_t);
    auto* dstBytes = static_cast<uint8_t*>(dstPixels);
    const auto* srcBytes = reinterpret_cast<const uint8_t*>(gState.framePixels.data());

    if (info.stride == rowBytes) {
        std::memcpy(dstBytes, srcBytes, rowBytes * gState.frameHeight);
    } else {
        for (unsigned y = 0; y < gState.frameHeight; ++y) {
            std::memcpy(dstBytes + y * info.stride, srcBytes + y * rowBytes, rowBytes);
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeDrainAudio(
    JNIEnv* env,
    jobject /*thiz*/,
    jshortArray outPcm
) {
    if (!outPcm) return 0;
    const jsize cap = env->GetArrayLength(outPcm);
    if (cap <= 0) return 0;

    std::lock_guard<std::mutex> lock(gState.audioMutex);
    if (gState.audioBuffer.empty()) return 0;

    const size_t count = std::min(static_cast<size_t>(cap), gState.audioBuffer.size());
    env->SetShortArrayRegion(outPcm, 0, static_cast<jsize>(count), gState.audioBuffer.data());
    if (count == gState.audioBuffer.size()) {
        gState.audioBuffer.clear();
    } else {
        gState.audioBuffer.erase(gState.audioBuffer.begin(), gState.audioBuffer.begin() + static_cast<ptrdiff_t>(count));
    }
    return static_cast<jint>(count);
}

JNIEXPORT jbyteArray JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeSaveState(
    JNIEnv* env,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (!gState.gameLoaded || !gState.sym.serialize_size || !gState.sym.serialize) {
        return nullptr;
    }
    const size_t size = gState.sym.serialize_size();
    if (size == 0) return nullptr;

    std::vector<uint8_t> buf(size);
    if (!gState.sym.serialize(buf.data(), size)) {
        LOGE("retro_serialize failed (size=%zu)", size);
        return nullptr;
    }

    jbyteArray result = env->NewByteArray(static_cast<jsize>(size));
    if (!result) return nullptr;
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(size), reinterpret_cast<const jbyte*>(buf.data()));
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeLoadState(
    JNIEnv* env,
    jobject /*thiz*/,
    jbyteArray jState
) {
    if (!jState) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (!gState.gameLoaded || !gState.sym.unserialize) {
        return JNI_FALSE;
    }

    const jsize len = env->GetArrayLength(jState);
    if (len <= 0) return JNI_FALSE;

    std::vector<uint8_t> buf(static_cast<size_t>(len));
    env->GetByteArrayRegion(jState, 0, len, reinterpret_cast<jbyte*>(buf.data()));
    const bool ok = gState.sym.unserialize(buf.data(), buf.size());
    if (!ok) {
        LOGE("retro_unserialize failed (size=%d)", static_cast<int>(len));
    }
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeGetSram(
    JNIEnv* env,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (!gState.gameLoaded || !gState.sym.get_memory_data || !gState.sym.get_memory_size) {
        return nullptr;
    }
    const size_t size = gState.sym.get_memory_size(RETRO_MEMORY_SAVE_RAM);
    void* ptr = gState.sym.get_memory_data(RETRO_MEMORY_SAVE_RAM);
    if (!ptr || size == 0) return nullptr;

    jbyteArray result = env->NewByteArray(static_cast<jsize>(size));
    if (!result) return nullptr;
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(size), reinterpret_cast<const jbyte*>(ptr));
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_yuha_picoretromuseum_emulator_LibretroNativeBridge_nativeSetSram(
    JNIEnv* env,
    jobject /*thiz*/,
    jbyteArray jSram
) {
    if (!jSram) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(gState.coreMutex);
    if (!gState.gameLoaded || !gState.sym.get_memory_data || !gState.sym.get_memory_size) {
        return JNI_FALSE;
    }
    const size_t memSize = gState.sym.get_memory_size(RETRO_MEMORY_SAVE_RAM);
    void* memPtr = gState.sym.get_memory_data(RETRO_MEMORY_SAVE_RAM);
    if (!memPtr || memSize == 0) return JNI_FALSE;

    const jsize len = env->GetArrayLength(jSram);
    if (len <= 0) return JNI_FALSE;
    const size_t copySize = std::min(memSize, static_cast<size_t>(len));
    env->GetByteArrayRegion(jSram, 0, static_cast<jsize>(copySize), reinterpret_cast<jbyte*>(memPtr));
    return JNI_TRUE;
}

} // extern "C"
