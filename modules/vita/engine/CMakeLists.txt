# Omnidroid's Vita engine: Vita3K's emulator libraries plus Omnidroid's Android
# host and JNI adapter in one library. Staged into vita3k/omnidroid-engine by
# stage_project.py; the upstream SDL activity frontend (vita3k/android/jni) is
# not part of this target.
if(NOT ANDROID OR NOT OMNIDROID_ENGINE)
    message(FATAL_ERROR "Configure through modules/vita/engine/stage_project.py with -DOMNIDROID_ENGINE=ON")
endif()
find_package(Python3 REQUIRED COMPONENTS Interpreter)

set(engine_dir "${CMAKE_CURRENT_SOURCE_DIR}")
set(host_dir "${CMAKE_CURRENT_SOURCE_DIR}/host")
set(vita3k_dir "${CMAKE_CURRENT_SOURCE_DIR}/..")

# Static assets the core reads by path; embedded so they always match this engine.
set(assets_zip "${CMAKE_CURRENT_BINARY_DIR}/omnidroid-vita-assets.zip")
set(assets_id_file "${CMAKE_CURRENT_BINARY_DIR}/omnidroid-vita-assets.id")
add_custom_command(
    OUTPUT "${assets_zip}" "${assets_id_file}"
    COMMAND "${Python3_EXECUTABLE}" -I "${engine_dir}/pack_assets.py"
        --root "${vita3k_dir}/.." --output "${assets_zip}" --id-output "${assets_id_file}"
    DEPENDS "${engine_dir}/pack_assets.py"
    COMMENT "Packing Vita3K static assets"
    VERBATIM)
set(assets_asm "${CMAKE_CURRENT_BINARY_DIR}/omnidroid_vita_assets.S")
add_custom_command(
    OUTPUT "${assets_asm}"
    COMMAND "${Python3_EXECUTABLE}" -I "${engine_dir}/pack_assets.py" --assembly
        --input "${assets_zip}" --id-input "${assets_id_file}" --output "${assets_asm}"
    DEPENDS "${assets_zip}" "${assets_id_file}" "${engine_dir}/pack_assets.py"
    VERBATIM)
set_source_files_properties("${assets_asm}" PROPERTIES OBJECT_DEPENDS "${assets_zip}")
enable_language(ASM)

add_library(omnidroid-vita-engine SHARED
    api.cpp
    assets.cpp
    content.cpp
    runtime.cpp
    settings.cpp
    "${host_dir}/common/jni_host.cpp"
    "${host_dir}/common/host_json.cpp"
    "${vita3k_dir}/interface.cpp"
    "${vita3k_dir}/performance.cpp"
    "${assets_asm}")
target_compile_features(omnidroid-vita-engine PRIVATE cxx_std_23)
target_include_directories(omnidroid-vita-engine PRIVATE
    "${engine_dir}" "${engine_dir}/include" "${host_dir}/include" "${host_dir}/common" "${vita3k_dir}")
target_link_libraries(omnidroid-vita-engine PRIVATE
    app audio cheat codec compat config cppcommon ctrl dialog display ime lang gdbstub gxm io miniz
    modules motion packages patch renderer shader touch util psvpfsparser
    SDL3::SDL3 pugixml::pugixml android log)
target_link_options(omnidroid-vita-engine PRIVATE
    "-Wl,--no-undefined" "-Wl,-z,max-page-size=16384"
    "-Wl,-z,start-stop-visibility=hidden"
    "-Wl,--exclude-libs,ALL"
    "-Wl,--version-script=${engine_dir}/exports.map")
set_target_properties(omnidroid-vita-engine PROPERTIES
    OUTPUT_NAME omnidroid-vita3k
    CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN YES)
if(TRACY_ENABLE_ON_CORE_COMPONENTS)
    target_link_libraries(omnidroid-vita-engine PRIVATE tracy)
endif()
