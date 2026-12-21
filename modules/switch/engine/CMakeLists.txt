# Omnidroid's Switch engine: Eden's emulation libraries plus Omnidroid's Android host
# and JNI adapter in one library. Added to a staged Eden tree by stage_project.py in
# place of Eden's Android application host (src/android/app/src/main/jni).
if(NOT ANDROID OR NOT TARGET core OR NOT TARGET input_common)
    message(FATAL_ERROR "Configure through modules/switch/engine/stage_project.py")
endif()
find_package(Python3 REQUIRED COMPONENTS Interpreter)

set(engine_dir "${CMAKE_CURRENT_SOURCE_DIR}")
set(host_dir "${CMAKE_CURRENT_SOURCE_DIR}/host")
set(eden_jni "${CMAKE_SOURCE_DIR}/src/android/app/src/main/jni")

# Eden's core libraries carry three Android sources that call its Java frontend.
# Remove them; the engine provides replacements with the same functions. Some are
# PUBLIC sources, so they also reach consumers through INTERFACE_SOURCES.
foreach(target common input_common)
    foreach(property SOURCES INTERFACE_SOURCES)
        get_target_property(sources ${target} ${property})
        if(sources)
            list(FILTER sources EXCLUDE REGEX "(android/id_cache\\.cpp|fs/fs_android\\.cpp|drivers/android\\.cpp)$")
            set_property(TARGET ${target} PROPERTY ${property} "${sources}")
        endif()
    endforeach()
endforeach()

# Two of them implement functions of Eden's common.android and common.fs modules, so
# their replacements must be units of those modules, built inside the common target.
# id_cache's replacement is generated from the pinned module interface (no Java classes).
set(id_cache_interface "${CMAKE_SOURCE_DIR}/src/common/android/id_cache.ixx")
set(id_cache "${CMAKE_CURRENT_BINARY_DIR}/id_cache_host.cpp")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS
    "${engine_dir}/gen_id_cache.py" "${id_cache_interface}")
execute_process(
    COMMAND "${Python3_EXECUTABLE}" -I "${engine_dir}/gen_id_cache.py" "${id_cache_interface}" "${id_cache}"
    COMMAND_ERROR_IS_FATAL ANY)
set(module_replacements "${id_cache}" "${engine_dir}/platform/fs_android_host.cpp")
target_sources(common PRIVATE ${module_replacements})
# Eden's precompiled header cannot precede a module declaration (see ModulePCH).
set_source_files_properties(${module_replacements} TARGET_DIRECTORY common PROPERTIES
    SKIP_PRECOMPILE_HEADERS ON
    INCLUDE_DIRECTORIES "${engine_dir};${engine_dir}/include;${host_dir}/include;${host_dir}/common")

add_library(omnidroid-eden-engine SHARED
    api.cpp
    content.cpp
    keyboard.cpp
    session.cpp
    settings.cpp
    platform/android_input_host.cpp
    platform/power_state.cpp
    platform/vma.cpp
    "${host_dir}/common/host_json.cpp"
    "${host_dir}/common/jni_host.cpp"
    # Plain C++ parts of Eden's Android frontend, compiled unchanged.
    "${eden_jni}/android_config.cpp"
    "${eden_jni}/android_settings.cpp"
    "${eden_jni}/emu_window/emu_window.cpp")
target_compile_features(omnidroid-eden-engine PRIVATE cxx_std_23)
# The engine imports Eden's modules; the staged root CMakeLists.txt turns scanning off.
set_target_properties(omnidroid-eden-engine PROPERTIES CXX_SCAN_FOR_MODULES ON)
# Eden builds everything under src/ without RTTI (fix_modules in src/CMakeLists.txt).
target_compile_options(omnidroid-eden-engine PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-fno-rtti> -fwrapv)
# shim/jni/native.h must win over Eden's own jni/native.h.
target_include_directories(omnidroid-eden-engine BEFORE PRIVATE "${engine_dir}/shim")
target_include_directories(omnidroid-eden-engine PRIVATE
    "${engine_dir}" "${engine_dir}/include" "${host_dir}/include" "${host_dir}/common"
    "${eden_jni}" "${CMAKE_SOURCE_DIR}/src/android/app/src/main" "${CMAKE_SOURCE_DIR}/src")
target_link_libraries(omnidroid-eden-engine PRIVATE
    audio_core common core input_common frontend_common video_core
    android log adrenotools ${FFmpeg_LIBRARIES} OpenSSL::SSL)
if(TARGET jacinth::jacinth)
    target_link_libraries(omnidroid-eden-engine PRIVATE jacinth::jacinth)
endif()
if(ENABLE_WEB_SERVICE)
    target_link_libraries(omnidroid-eden-engine PRIVATE web_service)
endif()
include("${host_dir}/cmake/OmnidroidEngine.cmake")
omnidroid_engine_library(omnidroid-eden-engine "${engine_dir}/exports.map")
target_link_options(omnidroid-eden-engine PRIVATE "-Wl,-Bsymbolic")
set_target_properties(omnidroid-eden-engine PROPERTIES OUTPUT_NAME omnidroid-eden)
