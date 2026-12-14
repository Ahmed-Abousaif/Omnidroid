# Link settings shared by Omnidroid's engine-only libraries (Eden, Vita3K, ARMSX3).
#
# Each engine builds one shared library that exports only its JNI adapter. Calling
# omnidroid_engine_library() on it gives all three the same release link:
#   - ThinLTO for the library itself (each project turns it on for its own static
#     libraries: Eden ENABLE_LTO, ARMSX3 USE_LTO, Vita3K by default);
#   - hidden visibility, the version script and --exclude-libs, so the linker can
#     drop and inline everything that is not the adapter;
#   - safe identical code folding and linker -O2 (string tail merging);
#   - packed relocations below API 28 (the NDK already uses RELR from API 28);
#   - 16 KB pages and no undefined symbols.
include_guard(GLOBAL)

function(omnidroid_engine_library target exports)
    set_target_properties(${target} PROPERTIES
        C_VISIBILITY_PRESET hidden CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN YES
        INTERPROCEDURAL_OPTIMIZATION ON)
    target_link_options(${target} PRIVATE
        "-Wl,--no-undefined" "-Wl,-z,max-page-size=16384"
        "-Wl,-z,start-stop-visibility=hidden" "-Wl,--exclude-libs,ALL"
        "-Wl,--version-script=${exports}"
        # Folds functions with identical code whose address is never compared.
        "-Wl,--icf=safe"
        "-Wl,-O2"
        # Rebuilds only re-run the LTO backend for modules whose code changed.
        "-Wl,--thinlto-cache-dir=${CMAKE_BINARY_DIR}/thinlto-cache")
    set(api "${ANDROID_PLATFORM_LEVEL}")
    if(NOT api)
        set(api "${CMAKE_SYSTEM_VERSION}")
    endif()
    if(api AND api LESS 28)
        target_link_options(${target} PRIVATE "-Wl,--pack-dyn-relocs=android")
    endif()
endfunction()
