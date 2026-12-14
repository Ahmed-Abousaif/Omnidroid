#include <jni.h>
#include <pthread.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "rar_extract.h"

/*
 * Handle table mirroring omnidroid-7z's sevenzip_jni.c: Kotlin holds an opaque, generation-tagged
 * handle; close() waits for in-flight calls so a racing extract never touches freed memory.
 */
#define RAR_MAX_SLOTS 256u

typedef struct {
    RarArchive *archive;
    uint32_t generation;
    uint32_t active_ops;
    bool in_use;
    bool closing;
} RarSlot;

static pthread_mutex_t g_table_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_table_cond = PTHREAD_COND_INITIALIZER;
static RarSlot g_slots[RAR_MAX_SLOTS];

static jlong make_handle(uint32_t idx, uint32_t gen) {
    /* Keep bit 63 clear so valid handles are always strictly > 0. */
    uint64_t high = (uint64_t)(gen & 0x7FFFFFFFu) << 32u;
    uint64_t low = (uint64_t)(idx + 1u);
    return (jlong)(high | low);
}

static RarSlot *find_slot_locked(jlong handle) {
    if (handle <= 0) {
        return NULL;
    }
    uint64_t u = (uint64_t)handle;
    uint32_t idx_plus_one = (uint32_t)(u & 0xFFFFFFFFu);
    uint32_t gen = (uint32_t)(u >> 32u);
    if (idx_plus_one == 0 || idx_plus_one > RAR_MAX_SLOTS) {
        return NULL;
    }
    RarSlot *slot = &g_slots[idx_plus_one - 1u];
    if (!slot->in_use || slot->generation != gen) {
        return NULL;
    }
    return slot;
}

static RarArchive *acquire_archive(jlong handle) {
    pthread_mutex_lock(&g_table_lock);
    RarSlot *slot = find_slot_locked(handle);
    if (slot == NULL || slot->closing || slot->archive == NULL) {
        pthread_mutex_unlock(&g_table_lock);
        return NULL;
    }
    slot->active_ops++;
    RarArchive *archive = slot->archive;
    pthread_mutex_unlock(&g_table_lock);
    return archive;
}

static void release_archive(jlong handle) {
    pthread_mutex_lock(&g_table_lock);
    RarSlot *slot = find_slot_locked(handle);
    if (slot != NULL && slot->active_ops > 0u) {
        slot->active_ops--;
        if (slot->active_ops == 0u && slot->closing) {
            pthread_cond_broadcast(&g_table_cond);
        }
    }
    pthread_mutex_unlock(&g_table_lock);
}

/*
 * Decodes UTF-8 into UTF-16, replacing malformed sequences with U+FFFD. `out` must hold at least
 * strlen(src) code units (UTF-16 never needs more units than UTF-8 needs bytes).
 */
static jsize utf8_to_utf16(const char *src, jchar *out) {
    const unsigned char *p = (const unsigned char *)src;
    jsize n = 0;
    while (*p != 0u) {
        uint32_t cp;
        unsigned int extra;
        unsigned char c = *p;
        if (c < 0x80u) {
            cp = c;
            extra = 0;
        } else if ((c & 0xE0u) == 0xC0u) {
            cp = c & 0x1Fu;
            extra = 1;
        } else if ((c & 0xF0u) == 0xE0u) {
            cp = c & 0x0Fu;
            extra = 2;
        } else if ((c & 0xF8u) == 0xF0u) {
            cp = c & 0x07u;
            extra = 3;
        } else {
            out[n++] = 0xFFFD;
            p++;
            continue;
        }
        p++;
        bool bad = false;
        for (unsigned int i = 0; i < extra; i++) {
            if ((*p & 0xC0u) != 0x80u) {
                bad = true;
                break;
            }
            cp = (cp << 6u) | (*p & 0x3Fu);
            p++;
        }
        static const uint32_t min_for_len[4] = {0u, 0x80u, 0x800u, 0x10000u};
        if (bad || cp < min_for_len[extra] || cp > 0x10FFFFu || (cp >= 0xD800u && cp <= 0xDFFFu)) {
            out[n++] = 0xFFFD;
            continue;
        }
        if (cp >= 0x10000u) {
            cp -= 0x10000u;
            out[n++] = (jchar)(0xD800u + (cp >> 10u));
            out[n++] = (jchar)(0xDC00u + (cp & 0x3FFu));
        } else {
            out[n++] = (jchar)cp;
        }
    }
    return n;
}

JNIEXPORT jlong JNICALL
Java_com_omnidroid_rar_RarNative_open(JNIEnv *env, jclass clazz, jint archive_fd) {
    (void)env;
    (void)clazz;

    RarArchive *archive = NULL;
    int err = rar_open_fd((int)archive_fd, &archive);
    if (err != RAR_EXT_OK || archive == NULL) {
        return (jlong)(err < 0 ? err : RAR_EXT_ERR_IO);
    }

    pthread_mutex_lock(&g_table_lock);
    uint32_t free_idx = RAR_MAX_SLOTS;
    for (uint32_t i = 0; i < RAR_MAX_SLOTS; i++) {
        if (!g_slots[i].in_use) {
            free_idx = i;
            break;
        }
    }
    if (free_idx >= RAR_MAX_SLOTS) {
        pthread_mutex_unlock(&g_table_lock);
        rar_close(archive);
        return (jlong)RAR_EXT_ERR_MEM_LIMIT;
    }
    RarSlot *slot = &g_slots[free_idx];
    slot->generation = (slot->generation + 1u) & 0x7FFFFFFFu;
    slot->archive = archive;
    slot->active_ops = 0;
    slot->in_use = true;
    slot->closing = false;
    jlong handle = make_handle(free_idx, slot->generation);
    pthread_mutex_unlock(&g_table_lock);
    return handle;
}

JNIEXPORT jobjectArray JNICALL
Java_com_omnidroid_rar_RarNative_entryNames(JNIEnv *env, jclass clazz, jlong handle) {
    (void)clazz;
    jclass str_cls = (*env)->FindClass(env, "java/lang/String");
    if (str_cls == NULL) {
        return NULL;
    }

    RarArchive *archive = acquire_archive(handle);
    if (archive == NULL) {
        return (*env)->NewObjectArray(env, 0, str_cls, NULL);
    }

    uint32_t count = rar_entry_count(archive);
    jobjectArray result = (*env)->NewObjectArray(env, (jsize)count, str_cls, NULL);
    jchar *buf = NULL;
    size_t buf_cap = 0;
    if (result == NULL) {
        goto done;
    }

    for (uint32_t i = 0; i < count; i++) {
        const char *name = rar_entry_name_utf8(archive, i);
        size_t len = (name != NULL) ? strlen(name) : 0u;
        if (len > buf_cap) {
            jchar *grown = (jchar *)realloc(buf, len * sizeof(jchar));
            if (grown == NULL) {
                result = NULL;
                goto done;
            }
            buf = grown;
            buf_cap = len;
        }
        static const jchar empty_jchar = 0;
        jsize units = (len > 0u) ? utf8_to_utf16(name, buf) : 0;
        jstring s = (*env)->NewString(env, (units > 0) ? buf : &empty_jchar, units);
        if (s == NULL) {
            result = NULL;
            goto done;
        }
        (*env)->SetObjectArrayElement(env, result, (jsize)i, s);
        (*env)->DeleteLocalRef(env, s);
    }

done:
    free(buf);
    release_archive(handle);
    return result;
}

JNIEXPORT jlongArray JNICALL
Java_com_omnidroid_rar_RarNative_entryInfo(JNIEnv *env, jclass clazz, jlong handle) {
    (void)clazz;
    RarArchive *archive = acquire_archive(handle);
    if (archive == NULL) {
        return (*env)->NewLongArray(env, 0);
    }

    uint32_t count = rar_entry_count(archive);
    jsize len = (jsize)(count * 2u);
    jlongArray result = (*env)->NewLongArray(env, len);
    if (result == NULL) {
        release_archive(handle);
        return NULL;
    }

    if (count > 0) {
        jlong *pairs = (jlong *)malloc((size_t)len * sizeof(jlong));
        if (pairs == NULL) {
            release_archive(handle);
            return (*env)->NewLongArray(env, 0);
        }
        for (uint32_t i = 0; i < count; i++) {
            pairs[(size_t)i * 2u] = (jlong)rar_entry_size(archive, i);
            pairs[(size_t)i * 2u + 1u] = (jlong)rar_entry_flags(archive, i);
        }
        (*env)->SetLongArrayRegion(env, result, 0, len, pairs);
        free(pairs);
    }

    release_archive(handle);
    return result;
}

JNIEXPORT jint JNICALL
Java_com_omnidroid_rar_RarNative_extract(
    JNIEnv *env,
    jclass clazz,
    jlong handle,
    jint index,
    jint out_fd
) {
    (void)env;
    (void)clazz;
    if (index < 0 || out_fd < 0) {
        return (jint)RAR_EXT_ERR_INVALID_ARG;
    }

    RarArchive *archive = acquire_archive(handle);
    if (archive == NULL) {
        return (jint)RAR_EXT_ERR_INVALID_ARG;
    }

    int dup_out = dup((int)out_fd);
    if (dup_out < 0) {
        release_archive(handle);
        return (jint)RAR_EXT_ERR_IO;
    }

    int rc = rar_extract_to_fd(archive, (uint32_t)index, dup_out);
    close(dup_out);
    release_archive(handle);
    return (jint)rc;
}

JNIEXPORT jlong JNICALL
Java_com_omnidroid_rar_RarNative_progress(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    RarArchive *archive = acquire_archive(handle);
    if (archive == NULL) {
        return 0;
    }
    uint64_t bytes = rar_progress(archive);
    release_archive(handle);
    return (jlong)bytes;
}

JNIEXPORT void JNICALL
Java_com_omnidroid_rar_RarNative_cancel(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    pthread_mutex_lock(&g_table_lock);
    RarSlot *slot = find_slot_locked(handle);
    if (slot != NULL && slot->archive != NULL) {
        rar_cancel(slot->archive);
    }
    pthread_mutex_unlock(&g_table_lock);
}

JNIEXPORT void JNICALL
Java_com_omnidroid_rar_RarNative_close(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    pthread_mutex_lock(&g_table_lock);
    RarSlot *slot = find_slot_locked(handle);
    if (slot == NULL || slot->closing) {
        pthread_mutex_unlock(&g_table_lock);
        return;
    }
    slot->closing = true;
    if (slot->archive != NULL) {
        rar_cancel(slot->archive);
    }
    while (slot->active_ops > 0u) {
        pthread_cond_wait(&g_table_cond, &g_table_lock);
    }
    RarArchive *archive = slot->archive;
    slot->archive = NULL;
    slot->in_use = false;
    slot->closing = false;
    pthread_mutex_unlock(&g_table_lock);

    rar_close(archive);
}
