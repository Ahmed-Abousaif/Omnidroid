cmake_minimum_required(VERSION 3.22.1)
project(omnidroid-rar C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)

# ---------- Vendored libarchive (RAR + RAR5 readers only; see libarchive/README.omnidroid.md) ----------

set(LIBARCHIVE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/libarchive")
set(LIBARCHIVE_SRC_DIR "${LIBARCHIVE_DIR}/libarchive")

set(LIBARCHIVE_SOURCES
    "${LIBARCHIVE_SRC_DIR}/archive_acl.c"
    "${LIBARCHIVE_SRC_DIR}/archive_blake2s_ref.c"
    "${LIBARCHIVE_SRC_DIR}/archive_blake2sp_ref.c"
    "${LIBARCHIVE_SRC_DIR}/archive_check_magic.c"
    "${LIBARCHIVE_SRC_DIR}/archive_crc32.c"
    "${LIBARCHIVE_SRC_DIR}/archive_entry.c"
    "${LIBARCHIVE_SRC_DIR}/archive_entry_sparse.c"
    "${LIBARCHIVE_SRC_DIR}/archive_entry_xattr.c"
    "${LIBARCHIVE_SRC_DIR}/archive_ppmd7.c"
    "${LIBARCHIVE_SRC_DIR}/archive_read.c"
    "${LIBARCHIVE_SRC_DIR}/archive_read_support_format_rar.c"
    "${LIBARCHIVE_SRC_DIR}/archive_read_support_format_rar5.c"
    "${LIBARCHIVE_SRC_DIR}/archive_string.c"
    "${LIBARCHIVE_SRC_DIR}/archive_string_sprintf.c"
    "${LIBARCHIVE_SRC_DIR}/archive_time.c"
    "${LIBARCHIVE_SRC_DIR}/archive_util.c"
    "${LIBARCHIVE_SRC_DIR}/archive_virtual.c"
)

if(WIN32)
    # Windows host test builds only: POSIX shims and the RNG used by archive_util.c.
    list(APPEND LIBARCHIVE_SOURCES
        "${LIBARCHIVE_SRC_DIR}/archive_random.c"
        "${LIBARCHIVE_SRC_DIR}/archive_windows.c"
    )
endif()

add_library(rar_libarchive STATIC ${LIBARCHIVE_SOURCES})

if(WIN32)
    target_link_libraries(rar_libarchive PUBLIC bcrypt)
endif()

target_include_directories(rar_libarchive
    PUBLIC
        "${LIBARCHIVE_SRC_DIR}"
        "$<$<BOOL:${ANDROID}>:${LIBARCHIVE_DIR}/android-include>"
    PRIVATE
        "${LIBARCHIVE_DIR}/config"
)

target_compile_definitions(rar_libarchive
    PUBLIC
        LIBARCHIVE_STATIC
    PRIVATE
        "PLATFORM_CONFIG_H=\"omnidroid_config.h\""
        _FILE_OFFSET_BITS=64
        _LARGEFILE64_SOURCE
)

if(NOT ANDROID)
    # Host builds use libarchive's own CRC32 rather than requiring zlib.
    target_compile_definitions(rar_libarchive PRIVATE OMNIDROID_RAR_NO_ZLIB)

    # Linux hosts use the vendored linux_host.h. Elsewhere (e.g. MSVC) point this at a config.h
    # produced by configuring upstream libarchive with CMake.
    set(OMNIDROID_RAR_HOST_CONFIG "" CACHE FILEPATH "libarchive config.h for host builds")
    if(OMNIDROID_RAR_HOST_CONFIG)
        file(TO_CMAKE_PATH "${OMNIDROID_RAR_HOST_CONFIG}" _rar_host_config)
        target_compile_definitions(rar_libarchive PRIVATE "OMNIDROID_RAR_HOST_CONFIG=\"${_rar_host_config}\"")
    endif()
endif()

if(MSVC)
    target_compile_options(rar_libarchive PRIVATE /w /D_CRT_SECURE_NO_WARNINGS)
elseif(CMAKE_C_COMPILER_ID MATCHES "Clang|GNU")
    # Vendored third-party code: build it as upstream ships it, without our warning set.
    target_compile_options(rar_libarchive PRIVATE
        -O2
        -fPIC
        -fvisibility=hidden
        -ffunction-sections
        -fdata-sections
        -w
    )
endif()

if(ANDROID)
    target_link_libraries(rar_libarchive PUBLIC z)
endif()

# ---------- Omnidroid RAR core ----------

add_library(rar_core STATIC
    "${CMAKE_CURRENT_SOURCE_DIR}/core/rar_extract.c"
)

target_include_directories(rar_core
    PUBLIC
        "${CMAKE_CURRENT_SOURCE_DIR}/core"
)

target_link_libraries(rar_core PUBLIC rar_libarchive)

target_compile_definitions(rar_core
    PRIVATE
        _FILE_OFFSET_BITS=64
        _LARGEFILE64_SOURCE
)

if(MSVC)
    target_compile_options(rar_core PRIVATE /W3 /experimental:c11atomics /D_CRT_SECURE_NO_WARNINGS)
elseif(CMAKE_C_COMPILER_ID MATCHES "Clang|GNU")
    target_compile_options(rar_core PRIVATE
        -O2
        -fPIC
        -fvisibility=hidden
        -ffunction-sections
        -fdata-sections
        -Wall
        -Wextra
        -Wconversion
        -Wno-sign-conversion
    )
endif()

if(ANDROID)
    add_library(omnidroid-rar SHARED
        "${CMAKE_CURRENT_SOURCE_DIR}/jni/rar_jni.c"
    )
    target_link_libraries(omnidroid-rar PRIVATE rar_core log)
    target_compile_options(omnidroid-rar PRIVATE
        -O2
        -fvisibility=hidden
        -ffunction-sections
        -fdata-sections
        -Wall
        -Wextra
    )
    target_link_options(omnidroid-rar PRIVATE
        -Wl,--gc-sections
        -Wl,-z,max-page-size=16384
        -Wl,--exclude-libs,ALL
        -Wl,--no-undefined
    )
else()
    option(OMNIDROID_RAR_BUILD_TESTS "Build host CTest runner" ON)

    if(OMNIDROID_RAR_BUILD_TESTS)
        enable_testing()
        add_executable(rar_extract_test
            "${CMAKE_CURRENT_SOURCE_DIR}/tests/rar_extract_test.c"
        )
        target_link_libraries(rar_extract_test PRIVATE rar_core)
        if(MSVC)
            target_compile_options(rar_extract_test PRIVATE /experimental:c11atomics /D_CRT_SECURE_NO_WARNINGS)
        elseif(CMAKE_C_COMPILER_ID MATCHES "Clang|GNU")
            target_link_libraries(rar_extract_test PRIVATE pthread)
        endif()
        add_test(
            NAME rar_extract_test
            COMMAND rar_extract_test
                "${CMAKE_CURRENT_SOURCE_DIR}/tests/fixtures"
                "${CMAKE_CURRENT_BINARY_DIR}"
        )
    endif()
endif()
