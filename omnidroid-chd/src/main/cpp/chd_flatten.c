/*
 * Joins a child CHD with its parents into one CHD that needs no parent.
 *
 * A child holds only the hunks that differ from its parent, and few emulators can follow the reference.
 * Compressed hunks are copied as they are, from whichever file has them, so this costs about as much as
 * copying the files. Only a hunk that can't be copied is decoded, and it is stored uncompressed.
 */
#include <errno.h>
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include <libchdr/chd.h>

/* Keep in step with ChdNative.kt. */
#define FLATTEN_OK 0
#define FLATTEN_INVALID (-1)
#define FLATTEN_IO (-2)
#define FLATTEN_NO_SPACE (-3)
#define FLATTEN_CANCELLED (-4)

#define MAX_LEVELS 8
#define HEADER_BYTES 124u
#define MAP_ENTRY_BYTES 12u
#define MAP_HEADER_BYTES 16u
#define METADATA_HEADER_BYTES 16u
#define MAX_METADATA_BYTES (16u * 1024u * 1024u)
#define OUTPUT_BUFFER_BYTES (1024u * 1024u)
#define PROGRESS_HUNKS 256u
#define NO_CODEC 0xFFu

/* Entry types of a version 5 map. The first four pick one of the file's codecs. */
enum { MAP_CODEC_LAST = 3, MAP_NONE = 4, MAP_SELF = 5, MAP_PARENT = 6 };

typedef struct {
    int fd;
    FILE *stdio;
    chd_file *file; /* owned by the level below it once that one is open */
    const chd_header *header;
    uint8_t codec_slots[4];
    uint32_t *written; /* output hunk + 1 that holds each of this file's hunks */
} Level;

typedef struct {
    int fd;
    uint8_t *buffer;
    size_t used;
    uint64_t offset;
} Output;

typedef struct {
    uint8_t *data;
    size_t size;
    size_t used;
    uint32_t pending;
    int bits;
} BitWriter;

static uint16_t crc_table[256];

static void init_crc_table(void) {
    for (uint32_t i = 0; i < 256; ++i) {
        uint16_t crc = (uint16_t) (i << 8);
        for (int bit = 0; bit < 8; ++bit) {
            crc = (uint16_t) ((crc & 0x8000u) ? (crc << 1) ^ 0x1021u : crc << 1);
        }
        crc_table[i] = crc;
    }
}

static uint16_t crc16(const uint8_t *data, size_t length) {
    uint16_t crc = 0xFFFFu;
    while (length-- > 0) {
        crc = (uint16_t) ((crc << 8) ^ crc_table[(crc >> 8) ^ *data++]);
    }
    return crc;
}

static void put_be(uint8_t *out, uint64_t value, int bytes) {
    while (bytes-- > 0) {
        out[bytes] = (uint8_t) value;
        value >>= 8;
    }
}

static uint64_t get_be(const uint8_t *in, int bytes) {
    uint64_t value = 0;
    for (int i = 0; i < bytes; ++i) value = (value << 8) | in[i];
    return value;
}

static int write_fully(int fd, const uint8_t *data, size_t length, uint64_t offset) {
    while (length > 0) {
        ssize_t count = pwrite64(fd, data, length, (off64_t) offset);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) return errno == ENOSPC || errno == EDQUOT ? FLATTEN_NO_SPACE : FLATTEN_IO;
        data += count;
        offset += (uint64_t) count;
        length -= (size_t) count;
    }
    return FLATTEN_OK;
}

static int read_fully(int fd, uint8_t *data, size_t length, uint64_t offset) {
    while (length > 0) {
        ssize_t count = pread64(fd, data, length, (off64_t) offset);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) return FLATTEN_IO;
        data += count;
        offset += (uint64_t) count;
        length -= (size_t) count;
    }
    return FLATTEN_OK;
}

static int output_flush(Output *out) {
    int result = write_fully(out->fd, out->buffer, out->used, out->offset - out->used);
    out->used = 0;
    return result;
}

static int output_write(Output *out, const uint8_t *data, size_t length) {
    while (length > 0) {
        size_t chunk = OUTPUT_BUFFER_BYTES - out->used;
        if (chunk > length) chunk = length;
        memcpy(out->buffer + out->used, data, chunk);
        out->used += chunk;
        out->offset += chunk;
        data += chunk;
        length -= chunk;
        if (out->used == OUTPUT_BUFFER_BYTES) {
            int result = output_flush(out);
            if (result != FLATTEN_OK) return result;
        }
    }
    return FLATTEN_OK;
}

static void put_bits(BitWriter *writer, uint32_t value, int count) {
    while (count-- > 0) {
        writer->pending = (writer->pending << 1) | ((value >> count) & 1u);
        if (++writer->bits == 8) {
            if (writer->used < writer->size) writer->data[writer->used] = (uint8_t) writer->pending;
            writer->used++;
            writer->pending = 0;
            writer->bits = 0;
        }
    }
}

static int bits_for(uint64_t value) {
    int bits = 0;
    while (value > 0) {
        bits++;
        value >>= 1;
    }
    return bits;
}

/*
 * Follows references from a hunk of the child to the file and hunk that hold its data. Returns 0 when it
 * has to be decoded instead: it spans two parent hunks, or its file has no compressed map.
 */
static int locate(const Level *levels, int count, uint32_t hunk, int *out_level, uint32_t *out_hunk) {
    int level = 0;
    for (;;) {
        const chd_header *header = levels[level].header;
        const uint8_t *entry;
        uint64_t offset;
        if (hunk >= header->hunkcount || header->rawmap == NULL) return 0;
        if (header->compression[0] == 0) {
            if (get_be(header->rawmap + (size_t) hunk * 4u, 4) != 0 || level + 1 >= count) return 0;
            level++;
            continue;
        }
        entry = header->rawmap + (size_t) hunk * MAP_ENTRY_BYTES;
        offset = get_be(entry + 4, 6);
        if (entry[0] <= MAP_NONE) {
            *out_level = level;
            *out_hunk = hunk;
            return 1;
        }
        if (entry[0] == MAP_SELF) {
            /* Only an earlier hunk is valid, which also rules out a loop. */
            if (offset >= hunk) return 0;
            hunk = (uint32_t) offset;
        } else if (entry[0] == MAP_PARENT) {
            uint32_t units = header->hunkbytes / header->unitbytes;
            if (level + 1 >= count || offset % units != 0 || offset / units > UINT32_MAX) return 0;
            level++;
            hunk = (uint32_t) (offset / units);
        } else {
            return 0;
        }
    }
}

/* Gives each file's codecs a place among the four the output can have. */
static void assign_codecs(Level *levels, int count, uint32_t codecs[4]) {
    int used = 0;
    for (int level = 0; level < count; ++level) {
        for (int i = 0; i < 4; ++i) {
            uint32_t codec = levels[level].header->compression[i];
            int slot = 0;
            levels[level].codec_slots[i] = NO_CODEC;
            if (codec == 0) continue;
            while (slot < used && codecs[slot] != codec) slot++;
            if (slot == 4) continue;
            if (slot == used) codecs[used++] = codec;
            levels[level].codec_slots[i] = (uint8_t) slot;
        }
    }
    /* Without a codec the map would be read as an uncompressed one. */
    if (used == 0) codecs[0] = CHD_CODEC_ZLIB;
}

/* Copies the metadata, such as the track list, as a chain at the current output position. */
static int write_metadata(chd_file *source, Output *out, uint64_t *first) {
    *first = 0;
    for (uint32_t index = 0;; ++index) {
        uint8_t probe[4];
        uint32_t length = 0, tag = 0, copied = 0;
        uint8_t flags = 0;
        uint8_t *data;
        uint32_t next_length = 0;
        uint64_t next = 0;
        int result;
        if (chd_get_metadata(source, CHDMETATAG_WILDCARD, index, probe, sizeof(probe), &length, &tag, &flags) != CHDERR_NONE) {
            return FLATTEN_OK;
        }
        if (length > MAX_METADATA_BYTES) return FLATTEN_INVALID;
        data = calloc(1, METADATA_HEADER_BYTES + length);
        if (data == NULL) return FLATTEN_INVALID;
        if (length > 0 &&
            chd_get_metadata(source, CHDMETATAG_WILDCARD, index, data + METADATA_HEADER_BYTES, length, &copied, &tag, &flags) != CHDERR_NONE) {
            free(data);
            return FLATTEN_INVALID;
        }
        if (index == 0) *first = out->offset;
        if (chd_get_metadata(source, CHDMETATAG_WILDCARD, index + 1, probe, sizeof(probe), &next_length, NULL, NULL) == CHDERR_NONE) {
            next = out->offset + METADATA_HEADER_BYTES + length;
        }
        put_be(data, tag, 4);
        data[4] = flags;
        put_be(data + 5, length, 3);
        put_be(data + 8, next, 8);
        result = output_write(out, data, METADATA_HEADER_BYTES + length);
        free(data);
        if (result != FLATTEN_OK) return result;
    }
}

static int write_map(const uint8_t *map, uint32_t hunks, Output *out) {
    uint32_t longest = 0, last_self = 0;
    int length_bits, self_bits, result;
    uint64_t total_bits = 16u * 4u + (uint64_t) hunks * 4u;
    uint8_t header[MAP_HEADER_BYTES] = {0};
    BitWriter writer = {0};

    for (uint32_t hunk = 0; hunk < hunks; ++hunk) {
        const uint8_t *entry = map + (size_t) hunk * MAP_ENTRY_BYTES;
        if (entry[0] <= MAP_CODEC_LAST) {
            uint32_t length = (uint32_t) get_be(entry + 1, 3);
            if (length > longest) longest = length;
        } else if (entry[0] == MAP_SELF) {
            uint32_t target = (uint32_t) get_be(entry + 4, 6);
            if (target > last_self) last_self = target;
        }
    }
    length_bits = bits_for(longest);
    self_bits = bits_for(last_self);
    total_bits += (uint64_t) hunks * (uint64_t) ((length_bits + 16) > self_bits ? length_bits + 16 : self_bits);
    writer.size = (size_t) (total_bits / 8u + 8u);
    writer.data = malloc(writer.size);
    if (writer.data == NULL) return FLATTEN_INVALID;

    /* Sixteen Huffman codes of four bits each, so every type is written as its own number. */
    for (int code = 0; code < 16; ++code) put_bits(&writer, 4, 4);
    for (uint32_t hunk = 0; hunk < hunks; ++hunk) put_bits(&writer, map[(size_t) hunk * MAP_ENTRY_BYTES], 4);
    for (uint32_t hunk = 0; hunk < hunks; ++hunk) {
        const uint8_t *entry = map + (size_t) hunk * MAP_ENTRY_BYTES;
        if (entry[0] == MAP_SELF) {
            put_bits(&writer, (uint32_t) get_be(entry + 4, 6), self_bits);
        } else {
            if (entry[0] <= MAP_CODEC_LAST) put_bits(&writer, (uint32_t) get_be(entry + 1, 3), length_bits);
            put_bits(&writer, (uint32_t) get_be(entry + 10, 2), 16);
        }
    }
    if (writer.bits > 0) put_bits(&writer, 0, 8 - writer.bits);
    if (writer.used > writer.size) {
        free(writer.data);
        return FLATTEN_INVALID;
    }

    put_be(header, writer.used, 4);
    put_be(header + 4, HEADER_BYTES, 6);
    put_be(header + 10, crc16(map, (size_t) hunks * MAP_ENTRY_BYTES), 2);
    header[12] = (uint8_t) length_bits;
    header[13] = (uint8_t) self_bits;
    result = output_write(out, header, sizeof(header));
    if (result == FLATTEN_OK) result = output_write(out, writer.data, writer.used);
    free(writer.data);
    return result;
}

static int write_header(int fd, const chd_header *source, const uint32_t codecs[4], uint64_t map_offset, uint64_t metadata_offset) {
    uint8_t header[HEADER_BYTES] = {0};
    memcpy(header, "MComprHD", 8);
    put_be(header + 8, HEADER_BYTES, 4);
    put_be(header + 12, 5, 4);
    for (int i = 0; i < 4; ++i) put_be(header + 16 + i * 4, codecs[i], 4);
    put_be(header + 32, source->logicalbytes, 8);
    put_be(header + 40, map_offset, 8);
    put_be(header + 48, metadata_offset, 8);
    put_be(header + 56, source->hunkbytes, 4);
    put_be(header + 60, source->unitbytes, 4);
    /* The hashes cover the decoded disc and its metadata, and neither changes. */
    memcpy(header + 64, source->rawsha1, CHD_SHA1_BYTES);
    memcpy(header + 84, source->sha1, CHD_SHA1_BYTES);
    return write_fully(fd, header, sizeof(header), 0);
}

static int report(JNIEnv *env, jobject progress, jmethodID method, uint32_t done, uint32_t total) {
    jboolean keep_going;
    if (progress == NULL) return FLATTEN_OK;
    keep_going = (*env)->CallBooleanMethod(env, progress, method, (jlong) done, (jlong) total);
    if ((*env)->ExceptionCheck(env) || !keep_going) return FLATTEN_CANCELLED;
    return FLATTEN_OK;
}

static int write_hunks(JNIEnv *env, jobject progress, jmethodID method, Level *levels, int count, Output *out, uint8_t *map) {
    const chd_header *child = levels[0].header;
    uint8_t *data = malloc(child->hunkbytes);
    int result = data == NULL ? FLATTEN_INVALID : FLATTEN_OK;
    for (uint32_t hunk = 0; result == FLATTEN_OK && hunk < child->hunkcount; ++hunk) {
        uint8_t *entry = map + (size_t) hunk * MAP_ENTRY_BYTES;
        uint32_t length = child->hunkbytes;
        uint8_t type = MAP_NONE;
        uint16_t crc = 0;
        int level = 0, copied = 0;
        uint32_t source = 0;
        if (hunk % PROGRESS_HUNKS == 0) {
            result = report(env, progress, method, hunk, child->hunkcount);
            if (result != FLATTEN_OK) break;
        }
        if (locate(levels, count, hunk, &level, &source)) {
            Level *owner = &levels[level];
            const uint8_t *found = owner->header->rawmap + (size_t) source * MAP_ENTRY_BYTES;
            if (owner->written[source] != 0) {
                entry[0] = MAP_SELF;
                put_be(entry + 4, owner->written[source] - 1u, 6);
                continue;
            }
            type = found[0] == MAP_NONE ? MAP_NONE : owner->codec_slots[found[0]];
            if (type != NO_CODEC) {
                length = found[0] == MAP_NONE ? child->hunkbytes : (uint32_t) get_be(found + 1, 3);
                if (length > child->hunkbytes) {
                    result = FLATTEN_INVALID;
                    break;
                }
                result = read_fully(owner->fd, data, length, get_be(found + 4, 6));
                if (result != FLATTEN_OK) break;
                crc = (uint16_t) get_be(found + 10, 2);
                copied = 1;
            }
            owner->written[source] = hunk + 1u;
        }
        if (!copied) {
            type = MAP_NONE;
            length = child->hunkbytes;
            if (chd_read(levels[0].file, hunk, data) != CHDERR_NONE) {
                result = FLATTEN_INVALID;
                break;
            }
            crc = crc16(data, length);
        }
        entry[0] = type;
        put_be(entry + 1, length, 3);
        put_be(entry + 4, out->offset, 6);
        put_be(entry + 10, crc, 2);
        result = output_write(out, data, length);
    }
    free(data);
    return result;
}

static int open_levels(Level *levels, int count) {
    chd_file *parent = NULL;
    /* From the root down, since each file needs its parent open. */
    for (int level = count - 1; level >= 0; --level) {
        Level *current = &levels[level];
        int duplicated = dup(current->fd);
        chd_file *file = NULL;
        if (duplicated >= 0) {
            current->stdio = fdopen(duplicated, "rb");
            if (current->stdio == NULL) close(duplicated);
        }
        if (current->stdio == NULL) {
            if (parent != NULL) chd_close(parent);
            levels[0].file = NULL;
            return FLATTEN_IO;
        }
        /* Takes the parent over, also when it fails. */
        if (chd_open_file(current->stdio, CHD_OPEN_READ, parent, &file) != CHDERR_NONE || file == NULL) {
            levels[0].file = NULL;
            return FLATTEN_INVALID;
        }
        current->file = file;
        current->header = chd_get_header(file);
        parent = file;
    }
    for (int level = 0; level < count; ++level) {
        const chd_header *header = levels[level].header;
        if (header == NULL || header->version != 5 || header->rawmap == NULL || header->unitbytes == 0 ||
            header->hunkbytes == 0 || header->hunkbytes >= (1u << 24) || header->hunkbytes % header->unitbytes != 0 ||
            header->hunkbytes != levels[0].header->hunkbytes || header->unitbytes != levels[0].header->unitbytes) {
            return FLATTEN_INVALID;
        }
        levels[level].written = calloc(header->hunkcount > 0 ? header->hunkcount : 1, sizeof(uint32_t));
        if (levels[level].written == NULL) return FLATTEN_INVALID;
    }
    return FLATTEN_OK;
}

static int flatten(JNIEnv *env, jobject progress, jmethodID method, Level *levels, int count, int output_fd) {
    uint32_t codecs[4] = {0};
    uint8_t placeholder[HEADER_BYTES] = {0};
    Output out = {.fd = output_fd};
    uint8_t *map = NULL;
    uint64_t metadata_offset = 0, map_offset;
    uint32_t hunks;
    int result = open_levels(levels, count);
    if (result != FLATTEN_OK) return result;
    hunks = levels[0].header->hunkcount;
    assign_codecs(levels, count, codecs);
    out.buffer = malloc(OUTPUT_BUFFER_BYTES);
    map = calloc(hunks > 0 ? hunks : 1, MAP_ENTRY_BYTES);
    if (out.buffer == NULL || map == NULL) result = FLATTEN_INVALID;
    if (result == FLATTEN_OK) result = output_write(&out, placeholder, sizeof(placeholder));
    if (result == FLATTEN_OK) result = write_hunks(env, progress, method, levels, count, &out, map);
    for (int level = 0; result == FLATTEN_OK && metadata_offset == 0 && level < count; ++level) {
        result = write_metadata(levels[level].file, &out, &metadata_offset);
    }
    map_offset = out.offset;
    if (result == FLATTEN_OK) result = write_map(map, hunks, &out);
    if (result == FLATTEN_OK) result = output_flush(&out);
    /* Last, so an unfinished file is never a valid CHD. */
    if (result == FLATTEN_OK) result = write_header(output_fd, levels[0].header, codecs, map_offset, metadata_offset);
    if (result == FLATTEN_OK) result = report(env, progress, method, hunks, hunks);
    free(out.buffer);
    free(map);
    return result;
}

JNIEXPORT jint JNICALL
Java_com_omnidroid_chd_ChdNative_flatten(JNIEnv *env, jclass clazz, jintArray sources, jint output_fd, jobject progress) {
    Level levels[MAX_LEVELS] = {0};
    jint fds[MAX_LEVELS];
    jmethodID method = NULL;
    jsize count = (*env)->GetArrayLength(env, sources);
    int result;
    (void) clazz;
    if (count < 1 || count > MAX_LEVELS) return FLATTEN_INVALID;
    (*env)->GetIntArrayRegion(env, sources, 0, count, fds);
    if (progress != NULL) {
        method = (*env)->GetMethodID(env, (*env)->GetObjectClass(env, progress), "onProgress", "(JJ)Z");
        if (method == NULL) return FLATTEN_INVALID;
    }
    for (jsize i = 0; i < count; ++i) levels[i].fd = fds[i];
    init_crc_table();
    result = flatten(env, progress, method, levels, count, output_fd);
    /* Closing the child closes its parents too. */
    if (levels[0].file != NULL) chd_close(levels[0].file);
    for (jsize i = 0; i < count; ++i) {
        if (levels[i].stdio != NULL) fclose(levels[i].stdio);
        free(levels[i].written);
    }
    return result;
}
