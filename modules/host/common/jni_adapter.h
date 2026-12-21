#pragma once

/* Defines the JNI methods of one engine's Kotlin `*Native` object from its
 * omni_host_api table. Use exactly once per engine library:
 *
 *   OMNI_HOST_JNI_ADAPTER(Java_com_omnidroid_app_shared_vita_Vita3kNative_, omni_vita_get_api, "Omnidroid-Vita")
 *
 * Kotlin signatures (identical for every engine):
 *   external fun open()
 *   external fun initialize(root: String, cache: String, callbacks: Class<*>, storage: Class<*>?): Boolean
 *   external fun boot(target: String): Int
 *   external fun state(): Int
 *   external fun control(action: Int)                 // 0 pause, 1 resume, 2 stop
 *   external fun surface(surface: Surface?, width: Int, height: Int)
 *   external fun displayRate(hz: Float)
 *   external fun input(port: Int, buttons: Int, lx: Int, ly: Int, rx: Int, ry: Int, l2: Int, r2: Int)
 *   external fun touch(panel: Int, pointer: Int, action: Int, x: Float, y: Float)
 *   external fun sensor(kind: Int, x: Float, y: Float, z: Float, timestampNs: Long)
 *   external fun setting(key: String, value: String): Boolean
 *   external fun settings(key: String): String?
 *   external fun probe(path: String, icon: String): String?
 *   external fun install(kind: Int, fd: Int, path: String, argument: String, id: Long): Int
 *   external fun dialogResult(token: Long, status: Int, text: String): Boolean
 *   external fun stateSlot(save: Boolean, slot: Int): Boolean
 *   external fun supportsSnapshots(): Boolean
 */
#include "jni_host.h"
#include <android/native_window_jni.h>
#include <cstring>
#include <vector>

#define OMNI_HOST_JNI_CONCAT_(a, b) a##b
#define OMNI_HOST_JNI_CONCAT(a, b) OMNI_HOST_JNI_CONCAT_(a, b)

#define OMNI_HOST_JNI_ADAPTER(PREFIX, GET_API, LOG_TAG) \
namespace { \
const omni_host_api* omni_jni_api = nullptr; \
template<class Read> jstring omni_jni_read(JNIEnv* env, Read read) { \
    std::vector<char> buffer(64 * 1024); \
    auto needed = read(buffer.data(), buffer.size()); \
    if (needed > buffer.size()) { buffer.resize(needed); needed = read(buffer.data(), buffer.size()); } \
    if (!needed || needed > buffer.size()) return nullptr; \
    return omnidroid::host::jni::java_string(env, buffer.data()); \
} \
} \
extern "C" JNIEXPORT void JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, open)(JNIEnv* env, jobject) { \
    if (omni_jni_api) return; \
    const auto* contract = GET_API(OMNI_HOST_ABI_VERSION); \
    if (!contract || contract->size < sizeof(omni_host_api) || contract->version != OMNI_HOST_ABI_VERSION || \
        !contract->profile || std::strcmp(contract->profile, OMNI_HOST_PROFILE)) { \
        omnidroid::host::jni::fail(env, "The installed engine is incompatible. Update it in Omnidroid."); return; \
    } \
    omni_jni_api = contract; \
} \
extern "C" JNIEXPORT jboolean JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, initialize)(JNIEnv* env, jobject, jstring root, jstring cache, jclass callbacks, jclass storage) { \
    if (!omni_jni_api || !omnidroid::host::jni::attach(env, callbacks, storage, LOG_TAG)) return JNI_FALSE; \
    const auto host = omnidroid::host::jni::callbacks(); \
    return omni_jni_api->initialize(omnidroid::host::jni::utf8(env, root).c_str(), \
        omnidroid::host::jni::utf8(env, cache).c_str(), &host) == OMNI_HOST_OK; \
} \
extern "C" JNIEXPORT jint JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, boot)(JNIEnv* env, jobject, jstring target) { \
    return omni_jni_api ? omni_jni_api->boot(omnidroid::host::jni::utf8(env, target).c_str()) : OMNI_HOST_FAILED; \
} \
extern "C" JNIEXPORT jint JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, state)(JNIEnv*, jobject) { \
    return omni_jni_api ? omni_jni_api->state() : 0; \
} \
extern "C" JNIEXPORT void JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, control)(JNIEnv*, jobject, jint action) { \
    if (!omni_jni_api) return; \
    if (action == 0) omni_jni_api->pause(); else if (action == 1) omni_jni_api->resume(); else if (action == 2) omni_jni_api->stop(); \
} \
extern "C" JNIEXPORT void JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, surface)(JNIEnv* env, jobject, jobject surface, jint width, jint height) { \
    if (!omni_jni_api) return; \
    auto* window = surface ? ANativeWindow_fromSurface(env, surface) : nullptr; \
    omni_jni_api->surface(window, width > 0 ? width : 0, height > 0 ? height : 0); \
    if (window) ANativeWindow_release(window); \
} \
extern "C" JNIEXPORT void JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, displayRate)(JNIEnv*, jobject, jfloat hz) { \
    if (omni_jni_api) omni_jni_api->display_rate(hz); \
} \
extern "C" JNIEXPORT void JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, input)(JNIEnv*, jobject, jint port, jint buttons, jint lx, jint ly, jint rx, jint ry, jint l2, jint r2) { \
    if (!omni_jni_api || port < 0 || port > 7) return; \
    const omni_host_pad pad{static_cast<uint32_t>(buttons), static_cast<int16_t>(lx), static_cast<int16_t>(ly), \
        static_cast<int16_t>(rx), static_cast<int16_t>(ry), static_cast<uint8_t>(l2), static_cast<uint8_t>(r2), 0}; \
    omni_jni_api->input(static_cast<uint32_t>(port), &pad); \
} \
extern "C" JNIEXPORT void JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, touch)(JNIEnv*, jobject, jint panel, jint pointer, jint action, jfloat x, jfloat y) { \
    if (omni_jni_api && omni_jni_api->touch && panel >= 0 && pointer >= 0) \
        omni_jni_api->touch(panel, pointer, static_cast<omni_host_touch_action>(action), x, y); \
} \
extern "C" JNIEXPORT void JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, sensor)(JNIEnv*, jobject, jint kind, jfloat x, jfloat y, jfloat z, jlong timestamp) { \
    if (omni_jni_api && omni_jni_api->sensor) \
        omni_jni_api->sensor(static_cast<omni_host_sensor_kind>(kind), x, y, z, static_cast<uint64_t>(timestamp)); \
} \
extern "C" JNIEXPORT jboolean JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, setting)(JNIEnv* env, jobject, jstring key, jstring value) { \
    return omni_jni_api && omni_jni_api->setting(omnidroid::host::jni::utf8(env, key).c_str(), \
        omnidroid::host::jni::utf8(env, value).c_str()) == OMNI_HOST_OK; \
} \
extern "C" JNIEXPORT jstring JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, settings)(JNIEnv* env, jobject, jstring key) { \
    if (!omni_jni_api) return nullptr; \
    const auto name = omnidroid::host::jni::utf8(env, key); \
    return omni_jni_read(env, [&](char* buffer, size_t capacity) { return omni_jni_api->settings(name.c_str(), buffer, capacity); }); \
} \
extern "C" JNIEXPORT jstring JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, probe)(JNIEnv* env, jobject, jstring path, jstring icon) { \
    if (!omni_jni_api) return nullptr; \
    const auto source = omnidroid::host::jni::utf8(env, path), destination = omnidroid::host::jni::utf8(env, icon); \
    return omni_jni_read(env, [&](char* buffer, size_t capacity) { return omni_jni_api->probe(source.c_str(), destination.c_str(), buffer, capacity); }); \
} \
extern "C" JNIEXPORT jint JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, install)(JNIEnv* env, jobject, jint kind, jint fd, jstring path, jstring argument, jlong id) { \
    return omni_jni_api ? omni_jni_api->install(kind, fd, omnidroid::host::jni::utf8(env, path).c_str(), \
        omnidroid::host::jni::utf8(env, argument).c_str(), static_cast<uint64_t>(id)) : OMNI_HOST_FAILED; \
} \
extern "C" JNIEXPORT jboolean JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, dialogResult)(JNIEnv* env, jobject, jlong token, jint status, jstring text) { \
    return omni_jni_api && omni_jni_api->dialog_result(token, status, omnidroid::host::jni::utf8(env, text).c_str()) == OMNI_HOST_OK; \
} \
extern "C" JNIEXPORT jboolean JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, supportsSnapshots)(JNIEnv*, jobject) { \
    return omni_jni_api && omni_jni_api->save_slot && omni_jni_api->load_slot; \
} \
extern "C" JNIEXPORT jboolean JNICALL OMNI_HOST_JNI_CONCAT(PREFIX, stateSlot)(JNIEnv*, jobject, jboolean save, jint slot) { \
    if (!omni_jni_api || slot < 0) return JNI_FALSE; \
    const auto call = save ? omni_jni_api->save_slot : omni_jni_api->load_slot; \
    return call && call(static_cast<uint32_t>(slot)) == OMNI_HOST_OK; \
}
