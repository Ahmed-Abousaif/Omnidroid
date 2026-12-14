# Vendored libarchive (RAR readers only)

This directory holds a read-only subset of [libarchive](https://www.libarchive.org/)
**3.8.11**, under its BSD license (see `COPYING`). Omnidroid uses it only to read RAR4 and
RAR5 archives. Nothing here is modified from upstream except the files under `config/` and
`android-include/`.

## What is included

- `libarchive/`: all public and private headers, plus only the sources the RAR readers need:
  `archive_acl.c`, `archive_blake2s_ref.c`, `archive_blake2sp_ref.c`, `archive_check_magic.c`,
  `archive_crc32.c`, `archive_entry.c`, `archive_entry_sparse.c`, `archive_entry_xattr.c`,
  `archive_ppmd7.c`, `archive_read.c`, `archive_read_support_format_rar.c`,
  `archive_read_support_format_rar5.c`, `archive_string.c`, `archive_string_sprintf.c`,
  `archive_time.c`, `archive_util.c`, `archive_virtual.c`. `archive_random.c` and
  `archive_windows.c` are compiled only for Windows host builds.
- `config/`: platform config headers. `omnidroid_config.h` is the `PLATFORM_CONFIG_H` and
  picks `android.h` (Android) or `linux_host.h` (Linux host tests), or the header named by
  `OMNIDROID_RAR_HOST_CONFIG`. It then turns off every optional dependency (lzma, bzip2,
  lz4, zstd, lzo, xml, iconv, crypto). On Android, zlib from the NDK supplies CRC32; host
  builds set `OMNIDROID_RAR_NO_ZLIB` and use libarchive's own CRC32.
- `android-include/android_lf.h`: upstream's large-file shim for Android.

No writers, filters, or other formats are compiled.

## Known libarchive limitations

- No per-entry CRC is exposed, so entries never report `HAS_CRC`.
- Stored (uncompressed) entries are not CRC-checked by libarchive; compressed ones are.
- Reading is forward-only: extracting an entry of a solid archive decodes the ones before it.
- RAR4 solid archives: files after the first cannot be read.
- Multi-volume sets and encrypted data are not supported. `rar_extract.c` rejects volume parts
  when the archive is opened.

## Updating

1. Download the release tarball from https://github.com/libarchive/libarchive/releases and
   verify its signature or checksum.
2. Replace the files listed above in `libarchive/` and update `COPYING`.
3. If new sources show up as undefined symbols, add them to `rar_libarchive` in
   `../CMakeLists.txt`.
4. Compare `config/android.h` and `config/linux_host.h` with upstream's `contrib/android/config/`.
5. Run the host tests (`cmake -S .. -B build && cmake --build build && ctest --test-dir build`)
   and the instrumented tests in `omnidroid-rar/src/androidTest`.
6. Update the version at the top of this file.
