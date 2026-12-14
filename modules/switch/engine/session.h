#pragma once

#include "omnidroid_eden.h"
#include "host_json.h"
#include "host_requests.h"

#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace Common { class DynamicLibrary; }
namespace Core { class System; }

namespace omnidroid::eden {

extern omni_host_callbacks callbacks;
/* Serializes initialize, boot, stop, install and settings writes. */
extern std::recursive_mutex lifecycle;
std::shared_ptr<host::host_requests> dialogs();
void log(int severity, const std::string &message);
bool initialized();
bool running();

/* session.cpp */
omni_host_result initialize(const char *data, const char *cache, const omni_host_callbacks *host);
omni_host_result boot(const char *path);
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

Core::System &core_system();

/* Host-side state that settings.cpp configures before boot. */
void set_docked(bool docked);
void set_gpu_driver(const std::string &hook_dir, const std::string &driver_dir, const std::string &driver_name,
    const std::string &redirect_dir);
void set_content_files(std::vector<std::string> files);

/* settings.cpp */
omni_host_result setting(const char *key, const char *value);
size_t settings(const char *key, char *buffer, size_t capacity);
void load_global_config();
void save_global_config();

/* content.cpp */
size_t probe(const char *path, const char *icon_path, char *buffer, size_t capacity);
omni_host_result install(uint32_t kind, int32_t fd, const char *path, const char *argument, uint64_t operation);

using host::json_bool;
using host::json_member;
using host::json_number;
using host::json_quote;
using host::json_string;

} // namespace omnidroid::eden
