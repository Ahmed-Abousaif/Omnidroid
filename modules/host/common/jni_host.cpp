#include "jni_host.h"
#include <android/log.h>
#include <cstdlib>
#include <string>

namespace omnidroid::host::jni {
namespace {
JavaVM* vm = nullptr;
jclass host = nullptr, storage = nullptr;
std::string tag = "Omnidroid-Engine";
struct {
    jmethodID log, progress, installed, property, dialog, rumble;
    jmethodID stat, list, open, mkdir, remove, rename;
} methods{};

class callback_env {
    JNIEnv* env_ = nullptr;
public:
    callback_env() {
        if (!vm) return;
        if (vm->GetEnv(reinterpret_cast<void**>(&env_), JNI_VERSION_1_6) != JNI_OK) {
            struct attachment { bool attached = false; ~attachment() { if (attached) vm->DetachCurrentThread(); } };
            thread_local attachment tls;
            if (vm->AttachCurrentThreadAsDaemon(&env_, nullptr) != JNI_OK) { env_ = nullptr; return; }
            tls.attached = true;
        }
        if (env_->PushLocalFrame(32) < 0) env_ = nullptr;
    }
    ~callback_env() {
        if (!env_) return;
        if (env_->ExceptionCheck()) {
            __android_log_write(ANDROID_LOG_ERROR, tag.c_str(), "Host callback raised an exception");
            env_->ExceptionDescribe(); env_->ExceptionClear();
        }
        env_->PopLocalFrame(nullptr);
    }
    JNIEnv* operator->() const { return env_; }
    operator JNIEnv*() const { return env_; }
    explicit operator bool() const { return env_ != nullptr; }
};

std::u16string to_utf16(const char* text) {
    std::u16string out;
    if (!text) return out;
    const auto* s = reinterpret_cast<const unsigned char*>(text);
    while (*s) {
        char32_t c = *s++;
        int extra = 0;
        if (c >= 0xf0) { c &= 0x07; extra = 3; }
        else if (c >= 0xe0) { c &= 0x0f; extra = 2; }
        else if (c >= 0xc0) { c &= 0x1f; extra = 1; }
        else if (c >= 0x80) { out.push_back(0xfffd); continue; }
        for (; extra > 0; --extra) {
            if ((*s & 0xc0) != 0x80) { c = 0xfffd; break; }
            c = (c << 6) | (*s++ & 0x3f);
        }
        if (c > 0xffff) {
            c -= 0x10000;
            out.push_back(static_cast<char16_t>(0xd800 + (c >> 10)));
            out.push_back(static_cast<char16_t>(0xdc00 + (c & 0x3ff)));
        } else {
            out.push_back(static_cast<char16_t>(c));
        }
    }
    return out;
}

std::string to_utf8(const jchar* text, jsize length) {
    std::string out;
    for (jsize i = 0; i < length; ++i) {
        char32_t c = text[i];
        if (c >= 0xd800 && c < 0xdc00 && i + 1 < length && text[i + 1] >= 0xdc00 && text[i + 1] < 0xe000)
            c = 0x10000 + ((c - 0xd800) << 10) + (text[++i] - 0xdc00);
        else if (c >= 0xd800 && c < 0xe000)
            c = 0xfffd;
        if (c < 0x80) out.push_back(static_cast<char>(c));
        else if (c < 0x800) { out.push_back(0xc0 | (c >> 6)); out.push_back(0x80 | (c & 0x3f)); }
        else if (c < 0x10000) { out.push_back(0xe0 | (c >> 12)); out.push_back(0x80 | ((c >> 6) & 0x3f)); out.push_back(0x80 | (c & 0x3f)); }
        else { out.push_back(0xf0 | (c >> 18)); out.push_back(0x80 | ((c >> 12) & 0x3f)); out.push_back(0x80 | ((c >> 6) & 0x3f)); out.push_back(0x80 | (c & 0x3f)); }
    }
    return out;
}
} // namespace

std::string utf8(JNIEnv* env, jstring value) {
    if (!value) return {};
    const auto* chars = env->GetStringChars(value, nullptr);
    if (!chars) return {};
    auto text = to_utf8(chars, env->GetStringLength(value));
    env->ReleaseStringChars(value, chars);
    return text;
}

jstring java_string(JNIEnv* env, const char* value) {
    const auto text = to_utf16(value);
    return env->NewString(reinterpret_cast<const jchar*>(text.data()), static_cast<jsize>(text.size()));
}

void fail(JNIEnv* env, const char* message) {
    if (env->ExceptionCheck()) return;
    if (auto type = env->FindClass("java/lang/IllegalStateException")) {
        env->ThrowNew(type, message);
        env->DeleteLocalRef(type);
    }
}

bool attach(JNIEnv* env, jclass callbacks, jclass storage_class, const char* log_tag) {
    if (host) return true;
    if (log_tag) tag = log_tag;
    env->GetJavaVM(&vm);
    methods.log = env->GetStaticMethodID(callbacks, "onLog", "(ILjava/lang/String;)V");
    methods.progress = env->GetStaticMethodID(callbacks, "onProgress", "(JJJLjava/lang/String;)V");
    methods.installed = env->GetStaticMethodID(callbacks, "onInstalled", "(JILjava/lang/String;)V");
    methods.property = env->GetStaticMethodID(callbacks, "onProperty", "(Ljava/lang/String;Ljava/lang/String;)V");
    methods.dialog = env->GetStaticMethodID(callbacks, "onDialog", "(JILjava/lang/String;)V");
    methods.rumble = env->GetStaticMethodID(callbacks, "onRumble", "(III)V");
    if (storage_class) {
        methods.stat = env->GetStaticMethodID(storage_class, "statPath", "(Ljava/lang/String;)[J");
        methods.list = env->GetStaticMethodID(storage_class, "listDir", "(Ljava/lang/String;)[Ljava/lang/String;");
        methods.open = env->GetStaticMethodID(storage_class, "openFd", "(Ljava/lang/String;Ljava/lang/String;Z)I");
        methods.mkdir = env->GetStaticMethodID(storage_class, "createDir", "(Ljava/lang/String;)Z");
        methods.remove = env->GetStaticMethodID(storage_class, "deletePath", "(Ljava/lang/String;)Z");
        methods.rename = env->GetStaticMethodID(storage_class, "renamePath", "(Ljava/lang/String;Ljava/lang/String;)Z");
    }
    if (env->ExceptionCheck()) return false;
    host = static_cast<jclass>(env->NewGlobalRef(callbacks));
    if (storage_class) storage = static_cast<jclass>(env->NewGlobalRef(storage_class));
    return host != nullptr;
}

JavaVM* java_vm() { return vm; }

JNIEnv* current_env() {
    if (!vm) return nullptr;
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_OK) return env;
    return vm->AttachCurrentThreadAsDaemon(&env, nullptr) == JNI_OK ? env : nullptr;
}

omni_host_callbacks callbacks() {
    omni_host_callbacks result{};
    result.size = sizeof(result);
    result.log = [](void*, int32_t severity, const char* message) {
        __android_log_write(severity <= 2 ? ANDROID_LOG_ERROR : ANDROID_LOG_INFO, tag.c_str(), message ? message : "");
        if (severity <= 1) {
            callback_env env; if (env) env->CallStaticVoidMethod(host, methods.log, jint(severity), java_string(env, message));
        }
    };
    result.progress = [](void*, uint64_t id, int64_t value, int64_t maximum, const char* message) {
        callback_env env; if (env) env->CallStaticVoidMethod(host, methods.progress, jlong(id), jlong(value), jlong(maximum), java_string(env, message));
    };
    result.installation_finished = [](void*, uint64_t id, omni_host_result status, const char* message) {
        callback_env env; if (env) env->CallStaticVoidMethod(host, methods.installed, jlong(id), jint(status), java_string(env, message));
    };
    result.property = [](void*, const char* key, const char* value) {
        callback_env env; if (env) env->CallStaticVoidMethod(host, methods.property, java_string(env, key), java_string(env, value));
    };
    result.dialog = [](void*, uint64_t token, omni_host_dialog_kind kind, const char* json) {
        callback_env env; if (env) env->CallStaticVoidMethod(host, methods.dialog, jlong(token), jint(kind), java_string(env, json));
    };
    result.rumble = [](void*, uint32_t port, uint8_t large, uint8_t small) {
        callback_env env; if (env) env->CallStaticVoidMethod(host, methods.rumble, jint(port), jint(large), jint(small));
    };
    if (!storage) return result;
    result.stat_file = [](void*, const char* path, omni_host_file_info* info) -> int32_t {
        callback_env env; if (!env) return 0;
        auto reply = static_cast<jlongArray>(env->CallStaticObjectMethod(storage, methods.stat, java_string(env, path)));
        if (env->ExceptionCheck() || !reply || env->GetArrayLength(reply) < 3) return 0;
        jlong fields[3]; env->GetLongArrayRegion(reply, 0, 3, fields);
        if (fields[0] < 0) return 0;
        *info = {int32_t(fields[0]), uint64_t(fields[1]), fields[2]};
        return 1;
    };
    result.list_directory = [](void*, const char* path, void* sink, omni_host_directory_entry emit) -> int32_t {
        callback_env env; if (!env) return 0;
        auto reply = static_cast<jobjectArray>(env->CallStaticObjectMethod(storage, methods.list, java_string(env, path)));
        if (env->ExceptionCheck() || !reply) return 0;
        for (jsize i = 0; i < env->GetArrayLength(reply); ++i) {
            auto item = static_cast<jstring>(env->GetObjectArrayElement(reply, i));
            const auto record = utf8(env, item);
            env->DeleteLocalRef(item);
            const auto a = record.find('\t');
            if (a == std::string::npos) continue;
            const auto b = record.find('\t', a + 1);
            if (b == std::string::npos) continue;
            const auto c = record.find('\t', b + 1);
            if (c == std::string::npos) continue;
            omni_host_file_info info{record[0] == 'D', std::strtoull(record.c_str() + a + 1, nullptr, 10),
                std::strtoll(record.c_str() + b + 1, nullptr, 10)};
            emit(sink, record.c_str() + c + 1, &info);
        }
        return 1;
    };
    result.open_file = [](void*, const char* path, const char* mode, int32_t create) -> int32_t {
        callback_env env; if (!env) return -1;
        const auto fd = env->CallStaticIntMethod(storage, methods.open, java_string(env, path), java_string(env, mode), create ? JNI_TRUE : JNI_FALSE);
        return env->ExceptionCheck() ? -1 : fd;
    };
    result.create_directory = [](void*, const char* path) -> int32_t {
        callback_env env; if (!env) return 0;
        return env->CallStaticBooleanMethod(storage, methods.mkdir, java_string(env, path)) && !env->ExceptionCheck();
    };
    result.remove_file = [](void*, const char* path) -> int32_t {
        callback_env env; if (!env) return 0;
        return env->CallStaticBooleanMethod(storage, methods.remove, java_string(env, path)) && !env->ExceptionCheck();
    };
    result.rename_file = [](void*, const char* from, const char* to) -> int32_t {
        callback_env env; if (!env) return 0;
        return env->CallStaticBooleanMethod(storage, methods.rename, java_string(env, from), java_string(env, to)) && !env->ExceptionCheck();
    };
    return result;
}

} // namespace omnidroid::host::jni
