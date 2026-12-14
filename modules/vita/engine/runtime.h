#pragma once

#include "omnidroid_vita.h"
#include "host_requests.h"

#include <app/session_controller.h>
#include <emuenv/state.h>
#include <util/fs.h>

#include <atomic>
#include <memory>
#include <mutex>
#include <string>

namespace omnidroid::vita {

struct engine_state {
    std::unique_ptr<EmuEnvState> emuenv;
    std::unique_ptr<app::AppSessionController> session;
    Root root_paths;
    fs::path data_path;
    bool initialized = false;
};

extern omni_host_callbacks callbacks;
/* Serializes initialize, boot, stop, install and settings writes. */
extern std::recursive_mutex lifecycle;
engine_state &engine();
std::shared_ptr<host::host_requests> dialogs();
void log(int severity, const std::string &message);

/* Battery state reported by the host ("host.battery"). */
struct power_state {
    int percent = -1;
    int seconds = -1;
    bool charging = false;
    bool present = true;
};
power_state current_power();
void set_power(const power_state &state);

/* runtime.cpp */
omni_host_result initialize(const char *data, const char *cache, const omni_host_callbacks *host);
omni_host_result boot(const char *title_id);
int32_t state();
omni_host_result pause();
omni_host_result resume();
omni_host_result stop();
void surface(void *window, uint32_t width, uint32_t height);
void display_rate(double hz);
void input(uint32_t port, const omni_host_pad *pad);
void touch(uint32_t panel, uint32_t pointer, omni_host_touch_action action, float x, float y);
void sensor(omni_host_sensor_kind kind, float x, float y, float z, uint64_t timestamp_ns);
omni_host_result dialog_result(uint64_t token, int32_t status, const char *text);
bool session_active();

/* settings.cpp */
omni_host_result setting(const char *key, const char *json);
size_t settings(const char *key, char *buffer, size_t capacity);

/* content.cpp */
size_t probe(const char *path, const char *icon_path, char *buffer, size_t capacity);
omni_host_result install(uint32_t kind, int32_t fd, const char *path, const char *argument, uint64_t operation);

/* assets.cpp: extracts the engine's bundled static assets under data/assets. */
fs::path prepare_static_assets(const fs::path &data_path);

/* json.cpp: minimal JSON helpers for the host contract. */
std::string json_quote(const std::string &value);
bool json_bool(const std::string &json, bool fallback);
double json_number(const std::string &json, double fallback);
std::string json_string(const std::string &json);
/* Reads a member of a flat JSON object as raw JSON text ("" when absent). */
std::string json_member(const std::string &object, const std::string &name);

} // namespace omnidroid::vita
