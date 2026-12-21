#include "runtime.h"

#include "api_boundary.h"
#include "archive.h"

#include <app/functions.h>
#include <packages/functions.h>
#include <packages/license.h>
#include <packages/pkg.h>
#include <packages/sfo.h>
#include <util/log.h>

#include <miniz.h>

#include <algorithm>
#include <cctype>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <optional>
#include <vector>

namespace omnidroid::vita {
namespace {

std::optional<std::vector<uint8_t>> read_file(const fs::path &path, size_t limit = 64u << 20) {
    fs::ifstream stream(path, std::ios::binary);
    if (!stream)
        return std::nullopt;
    std::vector<uint8_t> data((std::istreambuf_iterator<char>(stream)), std::istreambuf_iterator<char>());
    if (data.empty() || data.size() > limit)
        return std::nullopt;
    return data;
}

bool write_file(const std::string &path, const std::vector<uint8_t> &data) {
    if (path.empty() || data.empty())
        return false;
    std::ofstream stream(path, std::ios::binary | std::ios::trunc);
    stream.write(reinterpret_cast<const char *>(data.data()), static_cast<std::streamsize>(data.size()));
    return static_cast<bool>(stream);
}

std::string ends_with_lower(std::string value) {
    for (auto &c : value)
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return value;
}

struct metadata {
    std::string title_id, title, version, category;
};

std::optional<metadata> parse_sfo(const std::vector<uint8_t> &bytes) {
    SfoFile file;
    if (!sfo::load(file, bytes))
        return std::nullopt;
    metadata info;
    sfo::get_data_by_key(info.title_id, file, "TITLE_ID");
    sfo::get_data_by_key(info.title, file, "TITLE");
    sfo::get_data_by_key(info.version, file, "APP_VER");
    sfo::get_data_by_key(info.category, file, "CATEGORY");
    if (info.title_id.empty())
        return std::nullopt;
    if (info.title.empty())
        info.title = info.title_id;
    return info;
}

std::optional<std::vector<uint8_t>> zip_entry(mz_zip_archive &zip, const std::string &name) {
    const int index = mz_zip_reader_locate_file(&zip, name.c_str(), nullptr, 0);
    if (index < 0)
        return std::nullopt;
    size_t size = 0;
    void *data = mz_zip_reader_extract_to_heap(&zip, static_cast<mz_uint>(index), &size, 0);
    if (!data)
        return std::nullopt;
    std::vector<uint8_t> bytes(static_cast<uint8_t *>(data), static_cast<uint8_t *>(data) + size);
    mz_free(data);
    return bytes;
}

/* Reads param.sfo and icon0.png from a .vpk/.zip, which may hold the app at its
 * root or inside one top-level folder (NoNpDrm dumps). */
std::optional<metadata> probe_archive(const fs::path &path, const std::string &icon) {
    mz_zip_archive zip{};
    if (!mz_zip_reader_init_file(&zip, path.string().c_str(), 0))
        return std::nullopt;
    std::optional<metadata> result;
    std::string prefix;
    bool found = false;
    const mz_uint count = mz_zip_reader_get_num_files(&zip);
    for (mz_uint i = 0; i < count; ++i) {
        char name[1024];
        if (!mz_zip_reader_get_filename(&zip, i, name, sizeof(name)))
            continue;
        const std::string entry = name;
        const std::string marker = "sce_sys/param.sfo";
        if (entry.size() >= marker.size() && ends_with_lower(entry.substr(entry.size() - marker.size())) == marker) {
            const auto candidate = entry.substr(0, entry.size() - marker.size());
            // Root, GAME/ or app/GAME/; prefer the shallowest over nested patch or DLC folders.
            if (std::count(candidate.begin(), candidate.end(), '/') <= 2 && (!found || candidate.size() < prefix.size())) {
                prefix = candidate;
                found = true;
            }
        }
    }
    if (found) {
        if (auto sfo = zip_entry(zip, prefix + "sce_sys/param.sfo"))
            result = parse_sfo(*sfo);
        if (result && !icon.empty()) {
            if (auto png = zip_entry(zip, prefix + "sce_sys/icon0.png"))
                write_file(icon, *png);
        }
    }
    mz_zip_reader_end(&zip);
    return result;
}

std::optional<metadata> probe_folder(const fs::path &path, const std::string &icon) {
    auto sfo = read_file(path / "sce_sys" / "param.sfo");
    if (!sfo)
        return std::nullopt;
    auto result = parse_sfo(*sfo);
    if (result && !icon.empty()) {
        if (auto png = read_file(path / "sce_sys" / "icon0.png"))
            write_file(icon, *png);
    }
    return result;
}

/* A PKG header holds its content ID (e.g. UP0000-PCSE00000_00-...) at 0x30. */
std::optional<metadata> probe_pkg(const fs::path &path) {
    fs::ifstream stream(path, std::ios::binary);
    char header[0x60] = {};
    if (!stream.read(header, sizeof(header)) || std::string(header, 4) != std::string("\x7fPKG", 4))
        return std::nullopt;
    const std::string content_id(header + 0x30, strnlen(header + 0x30, 0x24));
    if (content_id.size() < 16)
        return std::nullopt;
    metadata info;
    info.title_id = content_id.substr(7, 9);
    info.title = info.title_id;
    info.category = "pkg";
    return info;
}

/* Vita3K refuses Vitamin dumps (decrypted with steroid.suprx); say so before trying. */
bool is_vitamin_dump(const fs::path &path) {
    mz_zip_archive zip{};
    if (!mz_zip_reader_init_file(&zip, path.string().c_str(), 0))
        return false;
    bool found = false;
    const mz_uint count = mz_zip_reader_get_num_files(&zip);
    for (mz_uint i = 0; i < count && !found; ++i) {
        char name[1024];
        if (mz_zip_reader_get_filename(&zip, i, name, sizeof(name)))
            found = std::string(name).find("sce_module/steroid.suprx") != std::string::npos;
    }
    mz_zip_reader_end(&zip);
    return found;
}

std::string source_path(int32_t fd, const char *path) {
    if (fd >= 0)
        return "/proc/self/fd/" + std::to_string(fd);
    return path ? path : "";
}

void report_progress(uint64_t operation, int64_t value, int64_t maximum, const std::string &message) {
    if (callbacks.progress)
        callbacks.progress(callbacks.userdata, operation, value, maximum, message.c_str());
}

omni_host_result finish(uint64_t operation, omni_host_result result, const std::string &message) {
    if (result == OMNI_HOST_OK)
        LOG_INFO("Install {}: {}", operation, message);
    else
        LOG_ERROR("Install {} failed: {}", operation, message);
    if (callbacks.installation_finished)
        callbacks.installation_finished(callbacks.userdata, operation, result, message.c_str());
    return result;
}

} // namespace

size_t probe(const char *path_value, const char *icon_value, char *buffer, size_t capacity) {
    const fs::path path = path_value ? path_value : "";
    const std::string icon = icon_value ? icon_value : "";
    std::optional<metadata> info;
    boost::system::error_code error;
    if (fs::is_directory(path, error)) {
        info = probe_folder(path, icon);
    } else {
        const auto extension = ends_with_lower(path.extension().string());
        if (extension == ".pkg")
            info = probe_pkg(path);
        else
            info = probe_archive(path, icon);
    }
    if (!info)
        return host::copy_string("{}", buffer, capacity);
    const std::string json = "{\"titleId\":" + json_quote(info->title_id) + ",\"title\":" + json_quote(info->title)
        + ",\"version\":" + json_quote(info->version) + ",\"category\":" + json_quote(info->category) + "}";
    return host::copy_string(json, buffer, capacity);
}

omni_host_result install(uint32_t kind, int32_t fd, const char *path, const char *argument_value, uint64_t operation) {
    std::lock_guard lock(lifecycle);
    auto &state = engine();
    if (!state.initialized)
        return finish(operation, OMNI_HOST_BUSY, "The Vita engine is not initialised.");
    if (session_active())
        return finish(operation, OMNI_HOST_BUSY, "Stop the running Vita game before installing.");
    auto &emuenv = *state.emuenv;
    const fs::path source = source_path(fd, path);
    const std::string argument = argument_value ? argument_value : "";

    switch (kind) {
    case OMNI_VITA_INSTALL_FIRMWARE: {
        report_progress(operation, 0, 100, "Installing firmware");
        const std::string version = install_pup(emuenv.vita_fs_path, source, [operation](uint32_t percent) {
            report_progress(operation, percent, 100, "Installing firmware");
        });
        if (version.empty())
            return finish(operation, OMNI_HOST_FAILED, "This is not a valid PS Vita firmware file.");
        app::scan_apps(emuenv);
        if (callbacks.property)
            callbacks.property(callbacks.userdata, "firmware_version", version.c_str());
        return finish(operation, OMNI_HOST_OK, "Firmware " + version + " installed");
    }
    case OMNI_VITA_INSTALL_PKG: {
        std::string zrif = argument;
        if (zrif.empty())
            zrif = find_pkg_zrif(source, emuenv.vita_fs_path);
        if (zrif.empty())
            return finish(operation, OMNI_HOST_NOT_FOUND, "This package needs its license (zRIF or work.bin).");
        report_progress(operation, 0, 100, "Installing package");
        const bool installed = install_pkg(source, emuenv, zrif, [operation](float progress) {
            report_progress(operation, static_cast<int64_t>(progress), 100, "Installing package");
        });
        if (!installed)
            return finish(operation, OMNI_HOST_FAILED, "The package could not be installed. Check the file and its license.");
        app::scan_apps(emuenv);
        return finish(operation, OMNI_HOST_OK, "{\"installed\":[" + json_quote(emuenv.app_info.app_title_id) + "]}");
    }
    case OMNI_VITA_INSTALL_ARCHIVE: {
        if (is_vitamin_dump(source))
            return finish(operation, OMNI_HOST_INCOMPATIBLE,
                "This is a Vitamin dump, which Vita3K cannot run. Use a NoNpDrm dump or the game's PKG with its license.");
        report_progress(operation, 0, 100, "Installing");
        const auto progress = [operation](ArchiveContents contents) {
            int64_t percent = 0;
            if (contents.progress)
                percent = static_cast<int64_t>(*contents.progress);
            else if (contents.count && contents.current && *contents.count > 0)
                percent = static_cast<int64_t>(*contents.current / *contents.count * 100.0f);
            report_progress(operation, percent, 100, "Installing");
        };
        // Reinstalling replaces the app's files but keeps its saves.
        const auto contents = install_archive(emuenv, source, progress, [](const std::string &, const std::string &) { return true; });
        std::string ids;
        for (const auto &content : contents) {
            if (!content.state)
                continue;
            if (!ids.empty())
                ids += ",";
            ids += json_quote(content.title_id);
        }
        if (ids.empty())
            return finish(operation, OMNI_HOST_FAILED, "Nothing could be installed from this archive.");
        app::scan_apps(emuenv);
        return finish(operation, OMNI_HOST_OK, "{\"installed\":[" + ids + "]}");
    }
    case OMNI_VITA_INSTALL_FOLDER: {
        if (!fs::is_directory(source))
            return finish(operation, OMNI_HOST_INVALID_ARGUMENT, "Select a dumped Vita game folder.");
        const auto info = probe_folder(source, {});
        report_progress(operation, 0, 100, "Installing");
        if (install_contents(emuenv, source) == 0)
            return finish(operation, OMNI_HOST_FAILED, "Nothing could be installed from this folder.");
        app::scan_apps(emuenv);
        return finish(operation, OMNI_HOST_OK, "{\"installed\":[" + json_quote(info ? info->title_id : "") + "]}");
    }
    case OMNI_VITA_INSTALL_LICENSE: {
        const bool imported = argument.empty() ? copy_license(emuenv, source) : create_license(emuenv, argument);
        return imported ? finish(operation, OMNI_HOST_OK, "License imported")
                        : finish(operation, OMNI_HOST_FAILED, "This is not a valid Vita license.");
    }
    default:
        return finish(operation, OMNI_HOST_INVALID_ARGUMENT, "Unknown Vita installation.");
    }
}

} // namespace omnidroid::vita
