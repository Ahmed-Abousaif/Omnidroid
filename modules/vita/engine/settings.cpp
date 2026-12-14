#include "runtime.h"

#include "api_boundary.h"

#include <app/functions.h>
#include <config/functions.h>
#include <config/state.h>
#include <motion/functions.h>
#include <touch/functions.h>

#include <string>
#include <type_traits>

namespace omnidroid::vita {
namespace {

template <typename T>
bool assign(T &member, const std::string &json) {
    if constexpr (std::is_same_v<T, bool>) {
        member = json_bool(json, member);
        return true;
    } else if constexpr (std::is_same_v<T, std::string>) {
        member = json_string(json);
        return true;
    } else if constexpr (std::is_floating_point_v<T>) {
        member = static_cast<T>(json_number(json, member));
        return true;
    } else if constexpr (std::is_integral_v<T>) {
        member = static_cast<T>(json_number(json, static_cast<double>(member)));
        return true;
    } else {
        return false; // vectors and key codes are not host settings
    }
}

template <typename T>
std::string to_json(const T &member) {
    if constexpr (std::is_same_v<T, bool>)
        return member ? "true" : "false";
    else if constexpr (std::is_same_v<T, std::string>)
        return json_quote(member);
    else if constexpr (std::is_arithmetic_v<T>)
        return std::to_string(member);
    else
        return {};
}

/* Settings the host must never change: Omnidroid owns the frontend, paths and audio. */
bool reserved(const std::string &key) {
    return key == "pref-path" || key == "audio-backend" || key == "backend-renderer"
        || key == "user-id" || key == "initial-setup" || key == "gdbstub";
}

std::string firmware_json(const EmuEnvState &emuenv) {
    const auto firmware = app::get_firmware_state(emuenv);
    return std::string("{\"main\":") + (firmware.main_firmware ? "true" : "false")
        + ",\"font\":" + (firmware.font_package ? "true" : "false")
        + ",\"preinstalled\":" + (firmware.preinstalled_package ? "true" : "false") + "}";
}

std::string apps_json(EmuEnvState &emuenv) {
    app::scan_apps(emuenv);
    std::string out = "[";
    for (const auto &entry : app::get_apps(emuenv)) {
        if (out.size() > 1)
            out += ",";
        out += "{\"titleId\":" + json_quote(entry.title_id) + ",\"title\":" + json_quote(entry.title)
            + ",\"category\":" + json_quote(entry.category) + ",\"version\":" + json_quote(entry.app_ver)
            + ",\"path\":" + json_quote(entry.path) + "}";
    }
    return out + "]";
}

} // namespace

omni_host_result setting(const char *key_value, const char *json_value) {
    if (!key_value || !json_value)
        return OMNI_HOST_INVALID_ARGUMENT;
    const std::string key = key_value, json = json_value;
    std::lock_guard lock(lifecycle);
    auto &state = engine();
    if (!state.initialized)
        return OMNI_HOST_BUSY;
    auto &emuenv = *state.emuenv;

    if (key == "host.battery") {
        power_state power;
        power.percent = static_cast<int>(json_number(json_member(json, "percent"), -1));
        power.seconds = static_cast<int>(json_number(json_member(json, "seconds"), -1));
        power.charging = json_bool(json_member(json, "charging"), false);
        power.present = json_bool(json_member(json, "present"), true);
        set_power(power);
        return OMNI_HOST_OK;
    }
    if (key == "host.touch-mode") {
        const int mode = static_cast<int>(json_number(json, 0));
        if (mode < 0 || mode > 3)
            return OMNI_HOST_INVALID_ARGUMENT;
        set_touch_mode(emuenv.touch, mode);
        return OMNI_HOST_OK;
    }
    if (key == "host.display-rotation") {
        const int rotation = static_cast<int>(json_number(json, 0));
        if (rotation < 0 || rotation > 3)
            return OMNI_HOST_INVALID_ARGUMENT;
        set_display_rotation(emuenv.motion, rotation);
        return OMNI_HOST_OK;
    }
    if (key == "host.sensors") {
        emuenv.motion.host_sensors = json_bool(json, true);
        return OMNI_HOST_OK;
    }
    if (reserved(key))
        return OMNI_HOST_INVALID_ARGUMENT;

    bool found = false, applied = false;
#define OMNI_SET(option_type, option_name, option_default, member_name) \
    if (!found && key == option_name) {                                 \
        found = true;                                                   \
        applied = assign(emuenv.cfg.member_name, json);                 \
    }
    CONFIG_LIST(OMNI_SET)
#undef OMNI_SET
    if (!found)
        return OMNI_HOST_NOT_FOUND;
    if (!applied)
        return OMNI_HOST_INVALID_ARGUMENT;
    return config::serialize_config(emuenv.cfg, emuenv.cfg.config_path) == Success ? OMNI_HOST_OK : OMNI_HOST_FAILED;
}

size_t settings(const char *key_value, char *buffer, size_t capacity) {
    const std::string key = key_value ? key_value : "";
    std::lock_guard lock(lifecycle);
    auto &state = engine();
    if (!state.initialized)
        return host::copy_string("null", buffer, capacity);
    auto &emuenv = *state.emuenv;
    if (key == "firmware")
        return host::copy_string(firmware_json(emuenv), buffer, capacity);
    if (key == "apps")
        return host::copy_string(apps_json(emuenv), buffer, capacity);

    std::string value;
#define OMNI_GET(option_type, option_name, option_default, member_name) \
    if (value.empty() && key == option_name)                            \
        value = to_json(emuenv.cfg.member_name);
    CONFIG_LIST(OMNI_GET)
#undef OMNI_GET
    return host::copy_string(value.empty() ? "null" : value, buffer, capacity);
}

} // namespace omnidroid::vita
