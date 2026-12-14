#include "session.h"

#include "api_boundary.h"

#include "core/core.h"
#include "core/crypto/key_manager.h"
#include "core/file_sys/control_metadata.h"
#include "core/file_sys/patch_manager.h"
#include "core/hle/service/filesystem/filesystem.h"
#include "core/loader/loader.h"
#include "core/loader/nro.h"
#include "frontend_common/content_manager.h"

#include <cstdio>
#include <format>
#include <fstream>

namespace omnidroid::eden {

size_t probe(const char *path_value, const char *icon_value, char *buffer, size_t capacity) {
    const std::string path = path_value ? path_value : "";
    const std::string icon_path = icon_value ? icon_value : "";
    std::lock_guard lock(lifecycle);
    if (!initialized() || path.empty())
        return host::copy_string("{}", buffer, capacity);
    auto &system = core_system();
    const auto file = Core::GetGameFileFromPath(system.GetFilesystem(), path);
    auto loader = file ? Loader::GetLoader(system, file, 0, 0) : nullptr;
    if (!loader)
        return host::copy_string("{}", buffer, capacity);

    std::string title, developer, version;
    u64 program_id = 0;
    std::vector<u8> icon;
    loader->ReadTitle(title);
    loader->ReadProgramId(program_id);
    loader->ReadIcon(icon);
    const FileSys::PatchManager manager{program_id, system.GetFileSystemController(), system.GetContentProvider()};
    if (const auto control = manager.GetControlMetadata(); control.first) {
        developer = control.first->GetDeveloperName();
        version = control.first->GetVersionString();
    } else {
        FileSys::NACP nacp{};
        if (loader->ReadControlData(nacp) == Loader::ResultStatus::Success)
            developer = nacp.GetDeveloperName();
        version = "1.0.0";
    }
    const bool homebrew = loader->GetFileType() == Loader::FileType::NRO
        && static_cast<Loader::AppLoader_NRO *>(loader.get())->IsHomebrew();
    if (!icon_path.empty() && !icon.empty()) {
        std::ofstream out(icon_path, std::ios::binary | std::ios::trunc);
        out.write(reinterpret_cast<const char *>(icon.data()), static_cast<std::streamsize>(icon.size()));
    }
    const std::string json = "{\"titleId\":" + json_quote(program_id ? std::format("{:016X}", program_id) : "")
        + ",\"title\":" + json_quote(title) + ",\"developer\":" + json_quote(developer)
        + ",\"version\":" + json_quote(version) + ",\"homebrew\":" + (homebrew ? "true" : "false")
        + ",\"icon\":" + (icon.empty() ? "false" : "true") + "}";
    return host::copy_string(json, buffer, capacity);
}

omni_host_result install(uint32_t kind, int32_t, const char *path, const char *, uint64_t operation) {
    std::lock_guard lock(lifecycle);
    const auto finish = [operation](omni_host_result result, const std::string &message) {
        if (callbacks.installation_finished)
            callbacks.installation_finished(callbacks.userdata, operation, result, message.c_str());
        return result;
    };
    if (!initialized())
        return finish(OMNI_HOST_BUSY, "The Switch engine is not initialised.");
    if (running())
        return finish(OMNI_HOST_BUSY, "Stop the running Switch game first.");
    switch (kind) {
    case OMNI_EDEN_RELOAD_KEYS: {
        auto &keys = Core::Crypto::KeyManager::Instance();
        keys.ReloadKeys();
        return keys.AreKeysLoaded() ? finish(OMNI_HOST_OK, "Keys loaded") : finish(OMNI_HOST_FAILED, "These keys could not be loaded.");
    }
    case OMNI_EDEN_RELOAD_SYSTEM: {
        auto &system = core_system();
        system.GetFileSystemController().CreateFactories(*system.GetFilesystem());
        return finish(OMNI_HOST_OK, "System files reloaded");
    }
    case OMNI_EDEN_INSTALL_NSP: {
        if (!path || !*path)
            return finish(OMNI_HOST_INVALID_ARGUMENT, "Select an NSP or XCI file.");
        auto &system = core_system();
        const auto result = ContentManager::InstallNSP(system, *system.GetFilesystem(), path,
            [operation](size_t maximum, size_t progress) {
                if (callbacks.progress)
                    callbacks.progress(callbacks.userdata, operation, static_cast<int64_t>(progress),
                        static_cast<int64_t>(maximum), "Installing");
                return false;
            });
        return result == ContentManager::InstallResult::Success || result == ContentManager::InstallResult::Overwrite
            ? finish(OMNI_HOST_OK, "Installed")
            : finish(OMNI_HOST_FAILED, "This content could not be installed.");
    }
    default:
        return finish(OMNI_HOST_INVALID_ARGUMENT, "Unknown Switch installation.");
    }
}

} // namespace omnidroid::eden
