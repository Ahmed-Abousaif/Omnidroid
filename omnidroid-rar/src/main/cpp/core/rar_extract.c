#include "rar_extract.h"

#include <errno.h>
#include <limits.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdlib.h>
#include <string.h>

#include "archive.h"
#include "archive_entry.h"

#ifndef ECANCELED
#define ECANCELED 125
#endif

/* ---------- Platform shims ---------- */

#if defined(_WIN32)
#include <io.h>
#include <windows.h>

typedef CRITICAL_SECTION rar_mutex_t;
static void rar_mutex_init(rar_mutex_t *m) { InitializeCriticalSection(m); }
static void rar_mutex_destroy(rar_mutex_t *m) { DeleteCriticalSection(m); }
static void rar_mutex_lock(rar_mutex_t *m) { EnterCriticalSection(m); }
static int rar_mutex_trylock(rar_mutex_t *m) { return TryEnterCriticalSection(m) ? 0 : EBUSY; }
static void rar_mutex_unlock(rar_mutex_t *m) { LeaveCriticalSection(m); }

static int rar_dup_fd(int fd) { return _dup(fd); }
static void rar_close_fd(int fd) { (void)_close(fd); }

static int rar_probe_seekable_size(int fd, int64_t *out_size) {
    __int64 end = _lseeki64(fd, 0, SEEK_END);
    if (end < 0) {
        return RAR_EXT_ERR_NOT_SEEKABLE;
    }
    *out_size = (int64_t)end;
    return RAR_EXT_OK;
}

/* Extraction is serialised per archive, so seek+read on the archive's own fd is safe. */
static int64_t rar_pread(int fd, void *buf, size_t len, int64_t offset) {
    if (_lseeki64(fd, (__int64)offset, SEEK_SET) < 0) {
        return -1;
    }
    unsigned int chunk = (len > (size_t)INT_MAX) ? (unsigned int)INT_MAX : (unsigned int)len;
    return (int64_t)_read(fd, buf, chunk);
}

static int rar_write_all_fd(int fd, const uint8_t *buf, size_t len) {
    size_t off = 0;
    while (off < len) {
        unsigned int chunk = ((len - off) > (size_t)INT_MAX) ? (unsigned int)INT_MAX : (unsigned int)(len - off);
        int w = _write(fd, buf + off, chunk);
        if (w < 0) {
            return (errno == ENOSPC) ? RAR_EXT_ERR_DISK_FULL : RAR_EXT_ERR_IO;
        }
        if (w == 0) {
            return RAR_EXT_ERR_IO;
        }
        off += (size_t)w;
    }
    return RAR_EXT_OK;
}
#else
#include <pthread.h>
#include <sys/types.h>
#include <unistd.h>

typedef pthread_mutex_t rar_mutex_t;
static void rar_mutex_init(rar_mutex_t *m) { pthread_mutex_init(m, NULL); }
static void rar_mutex_destroy(rar_mutex_t *m) { pthread_mutex_destroy(m); }
static void rar_mutex_lock(rar_mutex_t *m) { pthread_mutex_lock(m); }
static int rar_mutex_trylock(rar_mutex_t *m) { return pthread_mutex_trylock(m); }
static void rar_mutex_unlock(rar_mutex_t *m) { pthread_mutex_unlock(m); }

static int rar_dup_fd(int fd) { return dup(fd); }
static void rar_close_fd(int fd) { (void)close(fd); }

static int rar_probe_seekable_size(int fd, int64_t *out_size) {
    off64_t end = lseek64(fd, 0, SEEK_END);
    if (end < 0) {
        return (errno == ESPIPE) ? RAR_EXT_ERR_NOT_SEEKABLE : RAR_EXT_ERR_IO;
    }
    /* Probe pread64 too, in case lseek64 succeeds on a wrapper fd that cannot really seek. */
    uint8_t probe = 0;
    if (end > 0 && pread64(fd, &probe, 1, 0) < 0) {
        return (errno == ESPIPE) ? RAR_EXT_ERR_NOT_SEEKABLE : RAR_EXT_ERR_IO;
    }
    *out_size = (int64_t)end;
    return RAR_EXT_OK;
}

static int64_t rar_pread(int fd, void *buf, size_t len, int64_t offset) {
    ssize_t n;
    do {
        n = pread64(fd, buf, len, (off64_t)offset);
    } while (n < 0 && errno == EINTR);
    return (int64_t)n;
}

static int rar_write_all_fd(int fd, const uint8_t *buf, size_t len) {
    size_t off = 0;
    while (off < len) {
        ssize_t w = write(fd, buf + off, len - off);
        if (w < 0) {
            if (errno == EINTR) {
                continue;
            }
            return (errno == ENOSPC || errno == EDQUOT) ? RAR_EXT_ERR_DISK_FULL : RAR_EXT_ERR_IO;
        }
        if (w == 0) {
            return RAR_EXT_ERR_IO;
        }
        off += (size_t)w;
    }
    return RAR_EXT_OK;
}
#endif

/* ---------- Archive state ---------- */

#define RAR_READ_BUFFER_SIZE (128u * 1024u)
#define RAR_DATA_BUFFER_SIZE (256u * 1024u)

typedef struct {
    char *name;
    uint64_t size;
    uint64_t flags;
} RarEntry;

struct RarArchive {
    int fd;
    int64_t size;
    RarEntry *entries;
    uint32_t count;
    uint32_t capacity;
    rar_mutex_t extract_mutex;
    _Atomic uint64_t progress_bytes;
    _Atomic int cancelled;
};

/* One libarchive read session over the archive's fd. */
typedef struct {
    RarArchive *owner;
    struct archive *ar;
    int64_t offset;
    bool io_failed;
    bool cancel_hit;
    uint8_t buf[RAR_READ_BUFFER_SIZE];
} RarSession;

static bool is_cancelled(const RarArchive *archive) {
    return atomic_load_explicit(&((RarArchive *)archive)->cancelled, memory_order_acquire) != 0;
}

static la_ssize_t session_read(struct archive *a, void *user_data, const void **out_buf) {
    RarSession *s = (RarSession *)user_data;
    /* Checked here so cancellation also interrupts solid-archive skipping inside libarchive. */
    if (is_cancelled(s->owner)) {
        s->cancel_hit = true;
        archive_set_error(a, ECANCELED, "Extraction cancelled");
        return -1;
    }
    if (s->offset >= s->owner->size) {
        *out_buf = s->buf;
        return 0;
    }
    int64_t n = rar_pread(s->owner->fd, s->buf, sizeof(s->buf), s->offset);
    if (n < 0) {
        s->io_failed = true;
        archive_set_error(a, errno, "Read failed");
        return -1;
    }
    s->offset += n;
    *out_buf = s->buf;
    return (la_ssize_t)n;
}

static la_int64_t session_skip(struct archive *a, void *user_data, la_int64_t request) {
    (void)a;
    RarSession *s = (RarSession *)user_data;
    if (request <= 0) {
        return 0;
    }
    int64_t remaining = s->owner->size - s->offset;
    int64_t step = (request < remaining) ? request : remaining;
    if (step < 0) {
        step = 0;
    }
    s->offset += step;
    return step;
}

static la_int64_t session_seek(struct archive *a, void *user_data, la_int64_t offset, int whence) {
    RarSession *s = (RarSession *)user_data;
    int64_t target;
    switch (whence) {
    case SEEK_SET:
        target = offset;
        break;
    case SEEK_CUR:
        target = s->offset + offset;
        break;
    case SEEK_END:
        target = s->owner->size + offset;
        break;
    default:
        archive_set_error(a, EINVAL, "Invalid seek");
        return ARCHIVE_FATAL;
    }
    if (target < 0) {
        archive_set_error(a, EINVAL, "Seek before start of archive");
        return ARCHIVE_FATAL;
    }
    s->offset = target;
    return target;
}

static bool message_contains(const char *message, const char *needle) {
    return message != NULL && strstr(message, needle) != NULL;
}

/*
 * Messages libarchive's RAR readers use for valid archives that need a feature it lacks. Matched
 * literally: broader patterns like "Unsupported" would also catch corruption ("Unsupported block
 * header size"), which should surface as a corrupt archive instead.
 */
static const char *const k_unsupported_feature_messages[] = {
    "Compression method not supported",        /* rar5 */
    "Declared dictionary size is not supported", /* rar5 */
    "Files with unknown unpacked size are not supported", /* rar5 */
    "file continues in a subsequent volume",   /* rar5: multi-volume set, later parts missing */
    "Unsupported compression method for RAR file", /* rar4 */
    "RAR solid archive support unavailable",   /* rar4: solid continuation files */
    "No support for RAR VM program filter",    /* rar4 */
    "Parsing filters is unsupported",          /* rar4 */
    "Mismatch of file parts split across multi-volume archive", /* rar4 */
};

static bool is_unsupported_feature(const char *message) {
    for (size_t i = 0; i < sizeof(k_unsupported_feature_messages) / sizeof(k_unsupported_feature_messages[0]); i++) {
        if (message_contains(message, k_unsupported_feature_messages[i])) {
            return true;
        }
    }
    return false;
}

/* Maps a libarchive failure onto the shared error codes; `fallback` covers anything unrecognised. */
static int session_error(const RarSession *s, int fallback) {
    if (s->cancel_hit || is_cancelled(s->owner)) {
        return RAR_EXT_ERR_CANCELLED;
    }
    if (s->io_failed) {
        return RAR_EXT_ERR_IO;
    }
    const char *msg = archive_error_string(s->ar);
    if (archive_errno(s->ar) == ENOMEM || message_contains(msg, "llocate") || message_contains(msg, "memory")) {
        return RAR_EXT_ERR_MEM_LIMIT;
    }
    if (message_contains(msg, "ncrypt")) {
        return RAR_EXT_ERR_ENCRYPTED;
    }
    if (message_contains(msg, "CRC") || message_contains(msg, "hecksum")) {
        return RAR_EXT_ERR_CRC;
    }
    if (is_unsupported_feature(msg)) {
        return RAR_EXT_ERR_UNSUPPORTED_CODER;
    }
    if (message_contains(msg, "Unrecognized archive format")) {
        return RAR_EXT_ERR_NO_ARCHIVE;
    }
    return fallback;
}

static int session_open(RarArchive *archive, RarSession *s) {
    memset(s, 0, offsetof(RarSession, buf));
    s->owner = archive;
    s->ar = archive_read_new();
    if (s->ar == NULL) {
        return RAR_EXT_ERR_MEM_LIMIT;
    }
    if (archive_read_support_format_rar(s->ar) != ARCHIVE_OK ||
        archive_read_support_format_rar5(s->ar) != ARCHIVE_OK) {
        archive_read_free(s->ar);
        s->ar = NULL;
        return RAR_EXT_ERR_IO;
    }
    archive_read_set_read_callback(s->ar, session_read);
    archive_read_set_skip_callback(s->ar, session_skip);
    archive_read_set_seek_callback(s->ar, session_seek);
    archive_read_set_callback_data(s->ar, s);
    if (archive_read_open1(s->ar) != ARCHIVE_OK) {
        int err = session_error(s, RAR_EXT_ERR_NO_ARCHIVE);
        archive_read_free(s->ar);
        s->ar = NULL;
        return err;
    }
    return RAR_EXT_OK;
}

static void session_close(RarSession *s) {
    if (s->ar != NULL) {
        archive_read_free(s->ar);
        s->ar = NULL;
    }
}

static RarSession *session_alloc(void) {
    return (RarSession *)malloc(sizeof(RarSession));
}

/* ---------- Listing ---------- */

static char *dup_string(const char *src) {
    size_t len = strlen(src);
    char *copy = (char *)malloc(len + 1u);
    if (copy != NULL) {
        memcpy(copy, src, len + 1u);
    }
    return copy;
}

static int append_entry(RarArchive *archive, struct archive_entry *entry) {
    if (archive->count == UINT32_MAX) {
        return RAR_EXT_ERR_MEM_LIMIT;
    }
    if (archive->count == archive->capacity) {
        uint32_t grown_cap = (archive->capacity == 0u) ? 16u : archive->capacity * 2u;
        RarEntry *grown = (RarEntry *)realloc(archive->entries, (size_t)grown_cap * sizeof(RarEntry));
        if (grown == NULL) {
            return RAR_EXT_ERR_MEM_LIMIT;
        }
        archive->entries = grown;
        archive->capacity = grown_cap;
    }

    const char *name = archive_entry_pathname_utf8(entry);
    if (name == NULL) {
        name = archive_entry_pathname(entry);
    }
    char *name_copy = dup_string(name != NULL ? name : "");
    if (name_copy == NULL) {
        return RAR_EXT_ERR_MEM_LIMIT;
    }

    uint64_t flags = 0;
    if (archive_entry_filetype(entry) == AE_IFDIR) {
        flags |= RAR_ENTRY_FLAG_DIR;
    }
    if (archive_entry_is_encrypted(entry)) {
        flags |= RAR_ENTRY_FLAG_ENCRYPTED;
    } else {
        flags |= RAR_ENTRY_FLAG_SUPPORTED_CODER;
    }

    RarEntry *slot = &archive->entries[archive->count++];
    slot->name = name_copy;
    slot->size = (archive_entry_size_is_set(entry) && archive_entry_size(entry) > 0)
        ? (uint64_t)archive_entry_size(entry)
        : 0u;
    slot->flags = flags;
    return RAR_EXT_OK;
}

static int list_entries(RarArchive *archive) {
    RarSession *s = session_alloc();
    if (s == NULL) {
        return RAR_EXT_ERR_MEM_LIMIT;
    }
    int err = session_open(archive, s);
    if (err != RAR_EXT_OK) {
        free(s);
        return err;
    }

    for (;;) {
        struct archive_entry *entry = NULL;
        int r = archive_read_next_header(s->ar, &entry);
        if (r == ARCHIVE_EOF) {
            break;
        }
        if (r < ARCHIVE_WARN) {
            err = session_error(s, RAR_EXT_ERR_BAD_ARCHIVE);
            /*
             * libarchive's RAR4 reader stops at the second file of a solid archive. Keep what was
             * listed: the earlier entries still extract, and the scanner only needs one ROM.
             */
            if (err == RAR_EXT_ERR_UNSUPPORTED_CODER && archive->count > 0u) {
                err = RAR_EXT_OK;
            }
            break;
        }
        err = append_entry(archive, entry);
        if (err != RAR_EXT_OK) {
            break;
        }
    }

    session_close(s);
    free(s);
    return err;
}

/* ---------- Multi-volume detection ---------- */

static bool read_vint(const uint8_t *buf, size_t len, size_t *pos, uint64_t *out) {
    uint64_t value = 0;
    for (unsigned int shift = 0; shift < 64u && *pos < len; shift += 7u) {
        uint8_t byte = buf[(*pos)++];
        value |= (uint64_t)(byte & 0x7Fu) << shift;
        if ((byte & 0x80u) == 0u) {
            *out = value;
            return true;
        }
    }
    return false;
}

/*
 * True when the main archive header marks this file as one volume of a multi-volume set. libarchive
 * only fails on those once it runs past the end of the part, often with a generic message, so they
 * are rejected up front. Archives whose layout we do not recognise here (SFX stubs, encrypted
 * headers) are left to libarchive.
 */
static bool is_multivolume_part(int fd) {
    uint8_t buf[64];
    int64_t n = rar_pread(fd, buf, sizeof(buf), 0);
    if (n < 0) {
        return false;
    }
    size_t len = (size_t)n;

    static const uint8_t rar4_sig[7] = {'R', 'a', 'r', '!', 0x1A, 0x07, 0x00};
    static const uint8_t rar5_sig[8] = {'R', 'a', 'r', '!', 0x1A, 0x07, 0x01, 0x00};

    if (len >= sizeof(rar5_sig) && memcmp(buf, rar5_sig, sizeof(rar5_sig)) == 0) {
        /* CRC32, header size, header type (1 = main), header flags, [extra size], [data size], archive flags. */
        size_t pos = sizeof(rar5_sig) + 4u;
        uint64_t header_size, header_type, header_flags, skip, archive_flags;
        if (!read_vint(buf, len, &pos, &header_size) || !read_vint(buf, len, &pos, &header_type) ||
            header_type != 1u || !read_vint(buf, len, &pos, &header_flags)) {
            return false;
        }
        if ((header_flags & 0x0001u) != 0u && !read_vint(buf, len, &pos, &skip)) {
            return false;
        }
        if ((header_flags & 0x0002u) != 0u && !read_vint(buf, len, &pos, &skip)) {
            return false;
        }
        return read_vint(buf, len, &pos, &archive_flags) && (archive_flags & 0x0001u) != 0u;
    }

    if (len >= sizeof(rar4_sig) + 5u && memcmp(buf, rar4_sig, sizeof(rar4_sig)) == 0) {
        /* HEAD_CRC (2), HEAD_TYPE (1, 0x73 = main), HEAD_FLAGS (2, little-endian; 0x0001 = volume). */
        const uint8_t *main_head = buf + sizeof(rar4_sig);
        uint16_t flags = (uint16_t)(main_head[3] | (main_head[4] << 8u));
        return main_head[2] == 0x73u && (flags & 0x0001u) != 0u;
    }
    return false;
}

/* ---------- Public API ---------- */

int rar_open_fd(int fd, RarArchive **out_archive) {
    if (out_archive == NULL) {
        return RAR_EXT_ERR_INVALID_ARG;
    }
    *out_archive = NULL;
    if (fd < 0) {
        return RAR_EXT_ERR_INVALID_ARG;
    }

    int duped = rar_dup_fd(fd);
    if (duped < 0) {
        return RAR_EXT_ERR_IO;
    }
    int64_t size = 0;
    int probe = rar_probe_seekable_size(duped, &size);
    if (probe != RAR_EXT_OK) {
        rar_close_fd(duped);
        return probe;
    }
    if (is_multivolume_part(duped)) {
        rar_close_fd(duped);
        return RAR_EXT_ERR_UNSUPPORTED_CODER;
    }

    RarArchive *archive = (RarArchive *)calloc(1, sizeof(RarArchive));
    if (archive == NULL) {
        rar_close_fd(duped);
        return RAR_EXT_ERR_MEM_LIMIT;
    }
    archive->fd = duped;
    archive->size = size;
    rar_mutex_init(&archive->extract_mutex);
    atomic_init(&archive->progress_bytes, 0);
    atomic_init(&archive->cancelled, 0);

    int err = list_entries(archive);
    if (err != RAR_EXT_OK) {
        rar_close(archive);
        return err;
    }
    *out_archive = archive;
    return RAR_EXT_OK;
}

uint32_t rar_entry_count(const RarArchive *archive) {
    return (archive == NULL) ? 0u : archive->count;
}

const char *rar_entry_name_utf8(const RarArchive *archive, uint32_t index) {
    if (archive == NULL || index >= archive->count) {
        return NULL;
    }
    return archive->entries[index].name;
}

uint64_t rar_entry_size(const RarArchive *archive, uint32_t index) {
    if (archive == NULL || index >= archive->count) {
        return 0;
    }
    return archive->entries[index].size;
}

uint64_t rar_entry_flags(const RarArchive *archive, uint32_t index) {
    if (archive == NULL || index >= archive->count) {
        return 0;
    }
    return archive->entries[index].flags;
}

static int extract_locked(RarArchive *archive, uint32_t index, int out_fd) {
    atomic_store_explicit(&archive->progress_bytes, 0, memory_order_relaxed);
    if (is_cancelled(archive)) {
        return RAR_EXT_ERR_CANCELLED;
    }
    if (index >= archive->count) {
        return RAR_EXT_ERR_INDEX_OUT_OF_RANGE;
    }
    const RarEntry *target = &archive->entries[index];
    if ((target->flags & RAR_ENTRY_FLAG_DIR) != 0u) {
        return RAR_EXT_ERR_IS_DIRECTORY;
    }
    if ((target->flags & RAR_ENTRY_FLAG_ENCRYPTED) != 0u) {
        return RAR_EXT_ERR_ENCRYPTED;
    }

    uint8_t *data = (uint8_t *)malloc(RAR_DATA_BUFFER_SIZE);
    RarSession *s = session_alloc();
    if (data == NULL || s == NULL) {
        free(data);
        free(s);
        return RAR_EXT_ERR_MEM_LIMIT;
    }
    int err = session_open(archive, s);
    if (err != RAR_EXT_OK) {
        free(data);
        free(s);
        return err;
    }

    /* Archives are read forward only: walk the headers up to the target (solid data is decoded). */
    for (uint32_t i = 0; i <= index; i++) {
        struct archive_entry *entry = NULL;
        int r = archive_read_next_header(s->ar, &entry);
        if (r == ARCHIVE_EOF) {
            err = RAR_EXT_ERR_INDEX_OUT_OF_RANGE;
            break;
        }
        if (r < ARCHIVE_WARN) {
            err = session_error(s, RAR_EXT_ERR_BAD_ARCHIVE);
            break;
        }
    }

    uint64_t written = 0;
    while (err == RAR_EXT_OK) {
        if (is_cancelled(archive)) {
            err = RAR_EXT_ERR_CANCELLED;
            break;
        }
        la_ssize_t n = archive_read_data(s->ar, data, RAR_DATA_BUFFER_SIZE);
        if (n == 0) {
            break;
        }
        if (n < 0) {
            err = session_error(s, RAR_EXT_ERR_BAD_ARCHIVE);
            break;
        }
        err = rar_write_all_fd(out_fd, data, (size_t)n);
        if (err != RAR_EXT_OK) {
            break;
        }
        written += (uint64_t)n;
        atomic_store_explicit(&archive->progress_bytes, written, memory_order_relaxed);
    }

    session_close(s);
    free(s);
    free(data);
    return err;
}

int rar_extract_to_fd(RarArchive *archive, uint32_t index, int out_fd) {
    if (archive == NULL || out_fd < 0) {
        return RAR_EXT_ERR_INVALID_ARG;
    }
    if (rar_mutex_trylock(&archive->extract_mutex) != 0) {
        return RAR_EXT_ERR_BUSY;
    }
    int rc = extract_locked(archive, index, out_fd);
    rar_mutex_unlock(&archive->extract_mutex);
    return rc;
}

uint64_t rar_progress(const RarArchive *archive) {
    if (archive == NULL) {
        return 0;
    }
    return atomic_load_explicit(&((RarArchive *)archive)->progress_bytes, memory_order_relaxed);
}

void rar_cancel(RarArchive *archive) {
    if (archive != NULL) {
        atomic_store_explicit(&archive->cancelled, 1, memory_order_release);
    }
}

void rar_close(RarArchive *archive) {
    if (archive == NULL) {
        return;
    }
    rar_cancel(archive);
    rar_mutex_lock(&archive->extract_mutex);
    rar_mutex_unlock(&archive->extract_mutex);
    rar_mutex_destroy(&archive->extract_mutex);

    for (uint32_t i = 0; i < archive->count; i++) {
        free(archive->entries[i].name);
    }
    free(archive->entries);
    rar_close_fd(archive->fd);
    free(archive);
}
