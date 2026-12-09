#include "rar_extract.h"

#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#ifdef _WIN32
#include <io.h>
#include <sys/stat.h>
#define open_rd(p) _open((p), _O_RDONLY | _O_BINARY)
#define open_wr_tmp(p) _open((p), _O_RDWR | _O_CREAT | _O_TRUNC | _O_BINARY, _S_IREAD | _S_IWRITE)
#define close_fd(f) _close(f)
#define lseek_start(f) _lseeki64((f), 0, SEEK_SET)
#define lseek_end(f) _lseeki64((f), 0, SEEK_END)
#define read_fd(f, b, n) _read((f), (b), (unsigned int)(n))
#define write_fd(f, b, n) _write((f), (b), (unsigned int)(n))
#define unlink_file(p) _unlink(p)
#else
#include <sys/stat.h>
#include <unistd.h>
#define open_rd(p) open((p), O_RDONLY)
#define open_wr_tmp(p) open((p), O_RDWR | O_CREAT | O_TRUNC, 0600)
#define close_fd(f) close(f)
#define lseek_start(f) lseek((f), 0, SEEK_SET)
#define lseek_end(f) lseek((f), 0, SEEK_END)
#define read_fd(f, b, n) read((f), (b), (n))
#define write_fd(f, b, n) write((f), (b), (n))
#define unlink_file(p) unlink(p)
#endif

#define ASSERT_TRUE(cond)                                                     \
    do {                                                                      \
        if (!(cond)) {                                                        \
            fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);   \
            exit(1);                                                          \
        }                                                                     \
    } while (0)

#define ASSERT_EQ_INT(expected, actual)                                       \
    do {                                                                      \
        int _e = (expected);                                                  \
        int _a = (actual);                                                    \
        if (_e != _a) {                                                       \
            fprintf(stderr, "FAIL %s:%d: expected %d, got %d\n",              \
                    __FILE__, __LINE__, _e, _a);                              \
            exit(1);                                                          \
        }                                                                     \
    } while (0)

static void join_path(char *out, size_t cap, const char *dir, const char *name) {
    snprintf(out, cap, "%s/%s", dir, name);
}

static uint8_t *read_entire_fd(int fd, size_t *out_len) {
    int64_t sz = (int64_t)lseek_end(fd);
    ASSERT_TRUE(sz >= 0);
    ASSERT_TRUE(lseek_start(fd) >= 0);
    uint8_t *buf = (uint8_t *)malloc((size_t)(sz > 0 ? sz : 1));
    ASSERT_TRUE(buf != NULL);
    size_t off = 0;
    while (off < (size_t)sz) {
        int r = (int)read_fd(fd, buf + off, (size_t)sz - off);
        ASSERT_TRUE(r > 0);
        off += (size_t)r;
    }
    *out_len = (size_t)sz;
    return buf;
}

static RarArchive *open_fixture(const char *fixtures, const char *name) {
    char path[1024];
    join_path(path, sizeof(path), fixtures, name);
    int fd = open_rd(path);
    ASSERT_TRUE(fd >= 0);
    RarArchive *ar = NULL;
    ASSERT_EQ_INT(RAR_EXT_OK, rar_open_fd(fd, &ar));
    /* The archive holds its own dup()ed descriptor. */
    close_fd(fd);
    ASSERT_TRUE(ar != NULL);
    return ar;
}

static int open_fixture_error(const char *fixtures, const char *name) {
    char path[1024];
    join_path(path, sizeof(path), fixtures, name);
    int fd = open_rd(path);
    ASSERT_TRUE(fd >= 0);
    RarArchive *ar = NULL;
    int rc = rar_open_fd(fd, &ar);
    close_fd(fd);
    ASSERT_TRUE(ar == NULL);
    return rc;
}

static int find_entry(const RarArchive *ar, const char *name) {
    for (uint32_t i = 0; i < rar_entry_count(ar); i++) {
        if (strcmp(rar_entry_name_utf8(ar, i), name) == 0) {
            return (int)i;
        }
    }
    return -1;
}

/* Extracts into a temp file; returns the rc and (on success) the bytes. */
static int extract_entry(RarArchive *ar, int index, const char *tmp_dir, uint8_t **out, size_t *out_len) {
    char path[1024];
    join_path(path, sizeof(path), tmp_dir, "rar_extract_out.bin");
    int out_fd = open_wr_tmp(path);
    ASSERT_TRUE(out_fd >= 0);
    int rc = rar_extract_to_fd(ar, (uint32_t)index, out_fd);
    if (rc == RAR_EXT_OK && out != NULL) {
        *out = read_entire_fd(out_fd, out_len);
    }
    close_fd(out_fd);
    unlink_file(path);
    return rc;
}

static void assert_extracts_text(RarArchive *ar, const char *name, const char *expected, const char *tmp_dir) {
    int idx = find_entry(ar, name);
    ASSERT_TRUE(idx >= 0);
    uint8_t *data = NULL;
    size_t len = 0;
    ASSERT_EQ_INT(RAR_EXT_OK, extract_entry(ar, idx, tmp_dir, &data, &len));
    ASSERT_EQ_INT((int)strlen(expected), (int)len);
    ASSERT_TRUE(memcmp(data, expected, len) == 0);
    ASSERT_EQ_INT((int)len, (int)rar_progress(ar));
    free(data);
}

/* Data generator used by libarchive's RAR5 test archives (test_read_format_rar5.c). */
static int verify_rar5_pattern(const uint8_t *data, int magic, size_t size) {
    for (size_t i = 0; i < size / 4u; i++) {
        int64_t k = (int64_t)i + 1;
        int64_t val = k * k - 3 * k + (1 + magic);
        if (val < 0) {
            val = 0;
        }
        uint32_t got = (uint32_t)data[i * 4u] | ((uint32_t)data[i * 4u + 1u] << 8u) |
            ((uint32_t)data[i * 4u + 2u] << 16u) | ((uint32_t)data[i * 4u + 3u] << 24u);
        if (got != (uint32_t)val) {
            return 0;
        }
    }
    return 1;
}

static void test_rar4_basic(const char *fixtures, const char *tmp_dir) {
    RarArchive *ar = open_fixture(fixtures, "rar4_basic.rar");
    ASSERT_TRUE(rar_entry_count(ar) >= 4u);

    int txt = find_entry(ar, "test.txt");
    ASSERT_TRUE(txt >= 0);
    ASSERT_EQ_INT(20, (int)rar_entry_size(ar, (uint32_t)txt));
    uint64_t flags = rar_entry_flags(ar, (uint32_t)txt);
    ASSERT_TRUE((flags & RAR_ENTRY_FLAG_SUPPORTED_CODER) != 0u);
    ASSERT_TRUE((flags & (RAR_ENTRY_FLAG_DIR | RAR_ENTRY_FLAG_ENCRYPTED | RAR_ENTRY_FLAG_HAS_CRC)) == 0u);

    assert_extracts_text(ar, "test.txt", "test text document\r\n", tmp_dir);
    assert_extracts_text(ar, "testdir/test.txt", "test text document\r\n", tmp_dir);

    int dir = find_entry(ar, "testdir");
    ASSERT_TRUE(dir >= 0);
    ASSERT_TRUE((rar_entry_flags(ar, (uint32_t)dir) & RAR_ENTRY_FLAG_DIR) != 0u);
    ASSERT_EQ_INT(RAR_EXT_ERR_IS_DIRECTORY, extract_entry(ar, dir, tmp_dir, NULL, NULL));
    ASSERT_EQ_INT(RAR_EXT_ERR_INDEX_OUT_OF_RANGE, extract_entry(ar, (int)rar_entry_count(ar), tmp_dir, NULL, NULL));

    rar_close(ar);
}

static void test_rar5_stored_and_compressed(const char *fixtures, const char *tmp_dir) {
    RarArchive *ar = open_fixture(fixtures, "rar5_stored.rar");
    ASSERT_EQ_INT(1, (int)rar_entry_count(ar));
    assert_extracts_text(ar, "helloworld.txt", "hello libarchive test suite!\n", tmp_dir);
    rar_close(ar);

    ar = open_fixture(fixtures, "rar5_compressed.rar");
    ASSERT_EQ_INT(1, (int)rar_entry_count(ar));
    ASSERT_EQ_INT(1200, (int)rar_entry_size(ar, 0));
    uint8_t *data = NULL;
    size_t len = 0;
    ASSERT_EQ_INT(RAR_EXT_OK, extract_entry(ar, 0, tmp_dir, &data, &len));
    ASSERT_EQ_INT(1200, (int)len);
    ASSERT_TRUE(verify_rar5_pattern(data, 0, len));
    free(data);
    rar_close(ar);
}

static void test_rar5_solid_out_of_order(const char *fixtures, const char *tmp_dir) {
    RarArchive *ar = open_fixture(fixtures, "rar5_solid_multi.rar");
    ASSERT_EQ_INT(4, (int)rar_entry_count(ar));

    /* Third entry first: entries 1-2 must be decoded internally to rebuild the solid window. */
    static const char *const names[] = {"test3.bin", "test1.bin", "test4.bin", "test2.bin"};
    static const int magics[] = {3, 1, 4, 2};
    for (int i = 0; i < 4; i++) {
        int idx = find_entry(ar, names[i]);
        ASSERT_TRUE(idx >= 0);
        uint8_t *data = NULL;
        size_t len = 0;
        ASSERT_EQ_INT(RAR_EXT_OK, extract_entry(ar, idx, tmp_dir, &data, &len));
        ASSERT_EQ_INT(4096, (int)len);
        ASSERT_TRUE(verify_rar5_pattern(data, magics[i], len));
        free(data);
    }
    rar_close(ar);
}

static void test_encrypted(const char *fixtures, const char *tmp_dir) {
    static const char *const archives[] = {"rar4_encrypted_data.rar", "rar5_encrypted_data.rar"};
    for (int i = 0; i < 2; i++) {
        RarArchive *ar = open_fixture(fixtures, archives[i]);
        int a = find_entry(ar, "a.txt");
        int b = find_entry(ar, "b.txt");
        int c = find_entry(ar, "c.txt");
        ASSERT_TRUE(a >= 0 && b >= 0 && c >= 0);

        ASSERT_TRUE((rar_entry_flags(ar, (uint32_t)a) & RAR_ENTRY_FLAG_ENCRYPTED) == 0u);
        uint64_t b_flags = rar_entry_flags(ar, (uint32_t)b);
        ASSERT_TRUE((b_flags & RAR_ENTRY_FLAG_ENCRYPTED) != 0u);
        ASSERT_TRUE((b_flags & RAR_ENTRY_FLAG_SUPPORTED_CODER) == 0u);

        assert_extracts_text(ar, "a.txt", "This is from a.txt", tmp_dir);
        ASSERT_EQ_INT(RAR_EXT_ERR_ENCRYPTED, extract_entry(ar, b, tmp_dir, NULL, NULL));
        /* An encrypted neighbour must not stop plain entries after it. */
        assert_extracts_text(ar, "c.txt", "This is from c.txt", tmp_dir);
        rar_close(ar);
    }

    ASSERT_EQ_INT(RAR_EXT_ERR_ENCRYPTED, open_fixture_error(fixtures, "rar5_encrypted_header.rar"));
}

static void test_unicode_names(const char *fixtures) {
    RarArchive *ar = open_fixture(fixtures, "rar5_unicode.rar");
    ASSERT_TRUE(rar_entry_count(ar) >= 1u);
    /* "👋🌎.txt" */
    ASSERT_TRUE(strcmp(rar_entry_name_utf8(ar, 0), "\xF0\x9F\x91\x8B\xF0\x9F\x8C\x8E.txt") == 0);
    rar_close(ar);
}

static void test_error_cases(const char *fixtures, const char *tmp_dir) {
    char path[1024];

    /* Not an archive. */
    join_path(path, sizeof(path), tmp_dir, "not_a_rar.bin");
    int fd = open_wr_tmp(path);
    ASSERT_TRUE(fd >= 0);
    const char junk[] = "this is definitely not a RAR archive, just some text";
    ASSERT_TRUE(write_fd(fd, junk, sizeof(junk)) == (int)sizeof(junk));
    RarArchive *ar = NULL;
    ASSERT_EQ_INT(RAR_EXT_ERR_NO_ARCHIVE, rar_open_fd(fd, &ar));
    ASSERT_TRUE(ar == NULL);
    close_fd(fd);
    unlink_file(path);

    ASSERT_EQ_INT(RAR_EXT_ERR_INVALID_ARG, rar_open_fd(-1, &ar));

    /*
     * Corrupt payload: flip one bit late in the compressed stream of rar5_compressed.rar (436
     * bytes); the data still decodes but fails its CRC32. Compressed data is used because
     * libarchive does not CRC-check stored (uncompressed) entries, in RAR4 or RAR5.
     */
    char src[1024];
    join_path(src, sizeof(src), fixtures, "rar5_compressed.rar");
    int src_fd = open_rd(src);
    ASSERT_TRUE(src_fd >= 0);
    size_t len = 0;
    uint8_t *bytes = read_entire_fd(src_fd, &len);
    close_fd(src_fd);
    ASSERT_EQ_INT(436, (int)len);
    bytes[400] ^= 0x01u;
    join_path(path, sizeof(path), tmp_dir, "bad_crc.rar");
    fd = open_wr_tmp(path);
    ASSERT_TRUE(fd >= 0);
    ASSERT_TRUE(write_fd(fd, bytes, len) == (int)len);
    free(bytes);
    ar = NULL;
    ASSERT_EQ_INT(RAR_EXT_OK, rar_open_fd(fd, &ar));
    close_fd(fd);
    ASSERT_EQ_INT(RAR_EXT_ERR_CRC, extract_entry(ar, 0, tmp_dir, NULL, NULL));
    rar_close(ar);
    unlink_file(path);

    /* Parts of multi-volume sets are rejected up front, for both formats. */
    ASSERT_EQ_INT(RAR_EXT_ERR_UNSUPPORTED_CODER, open_fixture_error(fixtures, "rar5_multivolume.part01.rar"));
    ASSERT_EQ_INT(RAR_EXT_ERR_UNSUPPORTED_CODER, open_fixture_error(fixtures, "rar4_multivolume.part0001.rar"));

    /* Cancellation is sticky. */
    ar = open_fixture(fixtures, "rar5_stored.rar");
    rar_cancel(ar);
    ASSERT_EQ_INT(RAR_EXT_ERR_CANCELLED, extract_entry(ar, 0, tmp_dir, NULL, NULL));
    rar_close(ar);

#ifndef _WIN32
    /* Pipes cannot be opened as archives (the Kotlin side copies them to a temp file)... */
    int fds[2];
    ASSERT_TRUE(pipe(fds) == 0);
    ar = NULL;
    ASSERT_EQ_INT(RAR_EXT_ERR_NOT_SEEKABLE, rar_open_fd(fds[0], &ar));
    close(fds[0]);
    close(fds[1]);

    /* ...but extraction writes sequentially, so a pipe works as the destination. */
    ar = open_fixture(fixtures, "rar5_stored.rar");
    ASSERT_TRUE(pipe(fds) == 0);
    ASSERT_EQ_INT(RAR_EXT_OK, rar_extract_to_fd(ar, 0, fds[1]));
    close(fds[1]);
    char buf[64] = {0};
    ssize_t n = read(fds[0], buf, sizeof(buf) - 1u);
    close(fds[0]);
    ASSERT_TRUE(n == 29 && strcmp(buf, "hello libarchive test suite!\n") == 0);
    rar_close(ar);
#endif
}

int main(int argc, char **argv) {
    const char *fixtures = (argc > 1) ? argv[1] : "tests/fixtures";
    const char *tmp_dir = (argc > 2) ? argv[2] : ".";

    test_rar4_basic(fixtures, tmp_dir);
    test_rar5_stored_and_compressed(fixtures, tmp_dir);
    test_rar5_solid_out_of_order(fixtures, tmp_dir);
    test_encrypted(fixtures, tmp_dir);
    test_unicode_names(fixtures);
    test_error_cases(fixtures, tmp_dir);

    printf("ALL HOST RAR TESTS PASSED\n");
    return 0;
}
