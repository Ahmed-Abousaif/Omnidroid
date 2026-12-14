#include "session.h"

#include "api_boundary.h"

#include "android_config.h"
#include "android_settings.h"

#include "common/settings.h"
#include "core/core.h"
#include "core/file_sys/patch_manager.h"
#include "core/file_sys/savedata_factory.h"
#include "core/hle/service/acc/profile_manager.h"
#include "core/hle/service/filesystem/filesystem.h"
#include "core/hle/service/set/system_settings_server.h"
#include "core/loader/loader.h"
#include "frontend_common/firmware_manager.h"
#include "frontend_common/settings_generator.h"

#include <memory>

namespace omnidroid::eden {
namespace {

std::unique_ptr<AndroidConfig> global_config;

Settings::BasicSetting *find(const std::string &key) {
    if (auto found = Settings::values.linkage.by_key.find(key); found != Settings::values.linkage.by_key.end())
        return found->second;
    if (auto found = AndroidSettings::values.linkage.by_key.find(key); found != AndroidSettings::values.linkage.by_key.end())
        return found->second;
    return nullptr;
}

/* Accepts JSON scalars and Eden's own string forms ("true", "3", "Docked"). */
std::string eden_value(const std::string &json) {
    const auto value = json_string(json);
    return value;
}

std::string firmware_json() {
    auto &system = core_system();
    const bool present = FirmwareManager::CheckFirmwarePresence(system);
    std::string version;
    if (present) {
        const auto [firmware, result] = Service::Set::GetInstalledFirmwareVersion(system);
        if (!result.IsError())
            version = std::string(firmware.display_version.data());
    }
    return std::string("{\"present\":") + (present ? "true" : "false") + ",\"version\":" + json_quote(version) + "}";
}

/* The default profile's save roots: before and after Eden's account-based layout. */
std::string save_roots() {
    Service::Account::ProfileManager manager;
    const auto user = manager.GetUser(0);
    if (!user)
        return "{}";
    return "{\"legacy\":" + json_quote(FileSys::SaveDataFactory::GetUserGameSaveDataRoot(user->AsU128(), false))
        + ",\"account\":" + json_quote(FileSys::SaveDataFactory::GetUserGameSaveDataRoot(user->AsU128(), true)) + "}";
}

std::string patches_json(const std::string &path) {
    auto &system = core_system();
    const auto file = Core::GetGameFileFromPath(system.GetFilesystem(), path);
    if (!file)
        return "[]";
    const auto loader = Loader::GetLoader(system, file);
    if (!loader)
        return "[]";
    u64 program_id = 0;
    loader->ReadProgramId(program_id);
    FileSys::VirtualFile update_raw;
    loader->ReadUpdateRaw(update_raw);
    const FileSys::PatchManager manager{program_id, system.GetFileSystemController(), system.GetContentProvider()};
    std::string out = "[";
    for (const auto &patch : manager.GetPatches(update_raw)) {
        if (out.size() > 1)
            out += ",";
        out += "{\"name\":" + json_quote(patch.name) + ",\"version\":" + json_quote(patch.version)
            + ",\"type\":" + std::to_string(static_cast<int>(patch.type))
            + ",\"enabled\":" + (patch.enabled ? "true" : "false") + "}";
    }
    return out + "]";
}

} // namespace

void load_global_config() {
    global_config = std::make_unique<AndroidConfig>();
    FrontendCommon::GenerateSettings();
}

void save_global_config() {
    if (global_config)
        global_config->SaveAllValues();
}

omni_host_result setting(const char *key_value, const char *value_json) {
    if (!key_value || !value_json)
        return OMNI_HOST_INVALID_ARGUMENT;
    const std::string key = key_value, json = value_json;
    std::lock_guard lock(lifecycle);
    if (!initialized())
        return OMNI_HOST_BUSY;

    if (key == "host.docked") {
        set_docked(json_bool(json, false));
        save_global_config();
        return OMNI_HOST_OK;
    }
    if (key == "host.gpu-driver") {
        set_gpu_driver(json_string(json_member(json, "hookDir")), json_string(json_member(json, "driverDir")),
            json_string(json_member(json, "driverName")), json_string(json_member(json, "redirectDir")));
        return OMNI_HOST_OK;
    }
    if (key == "host.content") {
        std::vector<std::string> files;
        // A flat JSON array of strings.
        size_t position = 0;
        while ((position = json.find('"', position)) != std::string::npos) {
            size_t end = position + 1;
            while (end < json.size() && (json[end] != '"' || json[end - 1] == '\\'))
                ++end;
            files.push_back(json_string(json.substr(position, end - position + 1)));
            position = end + 1;
        }
        set_content_files(std::move(files));
        return OMNI_HOST_OK;
    }
    // Omnidroid owns audio routing and the controller layout.
    if (key == "output_engine" || key == "use_docked_mode")
        return OMNI_HOST_INVALID_ARGUMENT;

    auto *setting = find(key);
    if (!setting)
        return OMNI_HOST_NOT_FOUND;
    setting->LoadString(eden_value(json));
    if (running())
        core_system().ApplySettings();
    save_global_config();
    return OMNI_HOST_OK;
}

size_t settings(const char *key_value, char *buffer, size_t capacity) {
    const std::string key = key_value ? key_value : "";
    std::lock_guard lock(lifecycle);
    if (!initialized())
        return host::copy_string("null", buffer, capacity);
    if (key == "firmware")
        return host::copy_string(firmware_json(), buffer, capacity);
    if (key == "save-roots")
        return host::copy_string(save_roots(), buffer, capacity);
    if (key.starts_with("patches:"))
        return host::copy_string(patches_json(key.substr(8)), buffer, capacity);
    auto *setting = find(key);
    return host::copy_string(setting ? json_quote(setting->ToString()) : "null", buffer, capacity);
}

} // namespace omnidroid::eden
