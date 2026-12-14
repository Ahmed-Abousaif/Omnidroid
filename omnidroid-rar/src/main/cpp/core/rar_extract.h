#ifndef OMNIDROID_RAR_RAR_EXTRACT_H
#define OMNIDROID_RAR_RAR_EXTRACT_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/*
 * Error codes and entry flags deliberately match omnidroid-7z's sz_extract.h: the Kotlin side
 * maps both backends through the same com.omnidroid.archive.ArchiveError / ArchiveEntry.
 */
typedef enum {
    RAR_EXT_OK = 0,
    RAR_EXT_ERR_INVALID_ARG = -1,
    RAR_EXT_ERR_IO = -2,
    RAR_EXT_ERR_NOT_SEEKABLE = -3,
    RAR_EXT_ERR_NO_ARCHIVE = -4,
    RAR_EXT_ERR_BAD_ARCHIVE = -5,
    RAR_EXT_ERR_UNSUPPORTED_CODER = -6,
    RAR_EXT_ERR_ENCRYPTED = -7,
    RAR_EXT_ERR_MEM_LIMIT = -8,
    RAR_EXT_ERR_CRC = -9,
    RAR_EXT_ERR_DISK_FULL = -10,
    RAR_EXT_ERR_CANCELLED = -11,
    RAR_EXT_ERR_INDEX_OUT_OF_RANGE = -12,
    RAR_EXT_ERR_IS_DIRECTORY = -13,
    RAR_EXT_ERR_BUSY = -14
} RarExtractError;

#define RAR_ENTRY_FLAG_DIR             (1ULL << 0)
#define RAR_ENTRY_FLAG_HAS_CRC         (1ULL << 1) /* never set: libarchive does not expose CRCs */
#define RAR_ENTRY_FLAG_ENCRYPTED       (1ULL << 2)
#define RAR_ENTRY_FLAG_SUPPORTED_CODER (1ULL << 3)

typedef struct RarArchive RarArchive;

/*
 * Opens a RAR (v1.5-v4) or RAR5 archive and lists its entries. The descriptor is dup()ed, so the
 * caller may close its own copy right away. Returns RAR_EXT_ERR_NOT_SEEKABLE for pipes.
 */
int rar_open_fd(int fd, RarArchive **out_archive);

uint32_t rar_entry_count(const RarArchive *archive);
/* UTF-8, NUL-terminated, owned by the archive. Never NULL for a valid index. */
const char *rar_entry_name_utf8(const RarArchive *archive, uint32_t index);
uint64_t rar_entry_size(const RarArchive *archive, uint32_t index);
uint64_t rar_entry_flags(const RarArchive *archive, uint32_t index);

/*
 * Decodes entry `index` into out_fd (written sequentially, so pipes work). Only one extraction
 * runs per archive at a time; a concurrent call returns RAR_EXT_ERR_BUSY.
 */
int rar_extract_to_fd(RarArchive *archive, uint32_t index, int out_fd);

uint64_t rar_progress(const RarArchive *archive);
/* Sticky: once cancelled, every later extraction on this archive returns RAR_EXT_ERR_CANCELLED. */
void rar_cancel(RarArchive *archive);
/* Cancels and waits for any running extraction before freeing. */
void rar_close(RarArchive *archive);

#ifdef __cplusplus
}
#endif

#endif /* OMNIDROID_RAR_RAR_EXTRACT_H */
