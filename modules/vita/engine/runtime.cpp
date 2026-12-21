#include "runtime.h"

#include "api_boundary.h"

#include <app/functions.h>
#include <audio/state.h>
#include <compat/functions.h>
#include <config/functions.h>
#include <ctrl/functions.h>
#include <dialog/state.h>
#include <ime/functions.h>
#include <ime/keyboard.h>
#include <io/state.h>
#include <modules/module_parent.h>
#include <motion/event_handler.h>
#include <motion/functions.h>
#include <renderer/frame_host.h>
#include <renderer/functions.h>
#include <renderer/state.h>
#include <touch/functions.h>
#include <util/android_driver.h>
#include <util/log.h>
#include <util/string_utils.h>

#include <SDL3/SDL_events.h>
#include <SDL3/SDL_gamepad.h>
#include <SDL3/SDL_sensor.h>

#include <android/native_window.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdlib>
#include <cstring>
#include <optional>
#include <thread>

void omnidroid_vita_set_surface_status(bool surface_present);

namespace omnidroid::vita {

omni_host_callbacks callbacks{};
std::recursive_mutex lifecycle;

namespace {

std::shared_ptr<host::host_requests> requests;
std::mutex surface_mutex;
ANativeWindow *window = nullptr;
std::atomic<uint32_t> surface_width{ 0 }, surface_height{ 0 };
std::atomic<double> refresh_rate{ 60.0 };
std::mutex power_mutex;
power_state power{};

// Direct pads are keyed by device id; keep Omnidroid's ports clear of Android ids.
constexpr int pad_device_base = 0x4f00;

/* The display handle carries the host's ANativeWindow (see the Vulkan surface patch). */
class frame_host final : public renderer::FrameHost {
public:
    renderer::DisplayHandle handle() const override {
        std::lock_guard lock(surface_mutex);
        return renderer::AndroidDisplayHandle{ reinterpret_cast<SDL_Window *>(window) };
    }
    int drawable_width() const override {
        std::lock_guard lock(surface_mutex);
        return window ? static_cast<int>(surface_width.load()) : 0;
    }
    int drawable_height() const override {
        std::lock_guard lock(surface_mutex);
        return window ? static_cast<int>(surface_height.load()) : 0;
    }
    std::vector<std::string> font_dirs() const override { return { "/system/fonts/" }; }
};
frame_host frame;

/* Runs launch, LoadExec relaunches and the per-session bookkeeping that the
 * upstream SDL loop performed, without an event loop. */
class session_runner {
public:
    omni_host_result start(AppLaunchRequest request) {
        stop();
        if (!launch(request))
            return OMNI_HOST_FAILED;
        running_ = true;
        thread_ = std::thread([this, request]() mutable { monitor(std::move(request)); });
        return OMNI_HOST_OK;
    }

    void stop() {
        {
            std::lock_guard lock(mutex_);
            running_ = false;
        }
        changed_.notify_all();
        if (thread_.joinable() && thread_.get_id() != std::this_thread::get_id())
            thread_.join();
        shutdown(app::AppSessionStopReason::UserRequest);
    }

private:
    bool launch(const AppLaunchRequest &request) {
        auto &state = engine();
        if (!state.session->begin_launch(request, request.reason != AppLaunchReason::LoadExec)) {
            log(1, "Could not find Vita app '" + request.app_path + "'. Install it first.");
            return false;
        }
        if (!state.session->initialize_renderer(frame) || !state.session->initialize_runtime()
            || !state.session->load_and_run()) {
            log(1, "The Vita app could not start.");
            shutdown(app::AppSessionStopReason::LaunchFailure);
            return false;
        }
        LOG_INFO("Game started: {} ({})", state.emuenv->current_app_title, request.app_path);
        return true;
    }

    void shutdown(app::AppSessionStopReason reason) {
        auto &state = engine();
        if (!state.session || !state.session->has_active_session())
            return;
        if (auto host = dialogs())
            host->close(-1);
        ctrl_remove_direct_pad(*state.emuenv, -1);
        state.session->stop(reason);
        // The audio adapter is bound to the session; a new one is created on the next boot.
        if (state.emuenv->audio.adapter) {
            state.emuenv->audio.adapter.reset();
            state.emuenv->audio.audio_backend.clear();
        }
    }

    void monitor(AppLaunchRequest request) {
        auto &state = engine();
        app::LaunchRuntimeMetrics metrics{};
        std::unique_lock lock(mutex_);
        while (running_) {
            changed_.wait_for(lock, std::chrono::milliseconds(16));
            if (!running_)
                break;
            lock.unlock();
            std::optional<AppLaunchRequest> next = state.emuenv->take_app_launch_request();
            if (next) {
                // LoadExec: the game replaced itself with another executable.
                std::lock_guard engine_lock(lifecycle);
                LOG_INFO("Relaunching in-process with self '{}'", next->self_path);
                shutdown(app::AppSessionStopReason::Relaunch);
                if (!launch(*next)) {
                    std::lock_guard guard(mutex_);
                    running_ = false;
                }
                request = std::move(*next);
            } else if (!state.session->is_running()) {
                std::lock_guard engine_lock(lifecycle);
                shutdown(app::AppSessionStopReason::UserRequest);
                std::lock_guard guard(mutex_);
                running_ = false;
            } else {
                app::update_runtime_metrics(*state.emuenv, metrics);
            }
            lock.lock();
        }
    }

    std::mutex mutex_;
    std::condition_variable changed_;
    std::thread thread_;
    bool running_ = false;
};
session_runner &runner() {
    static auto *value = new session_runner;
    return *value;
}

/* Keyboard requests from SceIme and the IME common dialog become one host KEYBOARD dialog. */
std::mutex keyboard_mutex;
uint64_t keyboard_token = 0;

bool ime_dialog_active(const EmuEnvState &emuenv) {
    return emuenv.common_dialog.type == IME_DIALOG
        && emuenv.common_dialog.status == SCE_COMMON_DIALOG_STATUS_RUNNING;
}

bool any_ime_active(const EmuEnvState &emuenv) {
    return emuenv.ime.state || ime_dialog_active(emuenv);
}

void finish_ime_dialog(EmuEnvState &emuenv) {
    auto &dialog = emuenv.common_dialog;
    auto &ime = emuenv.ime;
    std::lock_guard<std::recursive_mutex> dialog_lock(dialog.mutex);
    std::lock_guard<std::mutex> ime_lock(ime.mutex);
    const size_t length = std::min(static_cast<size_t>(ime.str.length()), static_cast<size_t>(dialog.ime.max_length));
    if (dialog.ime.result) {
        std::memcpy(dialog.ime.result, ime.str.c_str(), length * sizeof(uint16_t));
        dialog.ime.result[length] = 0;
    }
    const std::string text = string_utils::utf16_to_utf8(ime.str);
    std::snprintf(dialog.ime.text, sizeof(dialog.ime.text), "%s", text.c_str());
    dialog.ime.status = SCE_IME_DIALOG_BUTTON_ENTER;
    dialog.status = SCE_COMMON_DIALOG_STATUS_FINISHED;
    dialog.result = SCE_COMMON_DIALOG_RESULT_OK;
}

void cancel_ime(EmuEnvState &emuenv) {
    if (ime_dialog_active(emuenv)) {
        auto &dialog = emuenv.common_dialog;
        if (!dialog.ime.cancelable)
            return;
        std::lock_guard<std::recursive_mutex> dialog_lock(dialog.mutex);
        dialog.ime.status = SCE_IME_DIALOG_BUTTON_CLOSE;
        dialog.status = SCE_COMMON_DIALOG_STATUS_FINISHED;
        dialog.result = SCE_COMMON_DIALOG_RESULT_USER_CANCELED;
    } else if (emuenv.ime.state) {
        std::lock_guard<std::mutex> lock(emuenv.ime.mutex);
        emuenv.ime.push_event(SCE_IME_EVENT_PRESS_CLOSE);
    }
}

void submit_ime(EmuEnvState &emuenv, const std::string &text) {
    std::string filtered;
    for (const char c : text) {
        if (c != '\r')
            filtered.push_back(c);
    }
    {
        std::lock_guard<std::mutex> lock(emuenv.ime.mutex);
        emuenv.ime.str.clear();
        emuenv.ime.edit_text.caretIndex = 0;
        emuenv.ime.edit_text.preeditIndex = 0;
        emuenv.ime.edit_text.preeditLength = 0;
        if (!filtered.empty())
            ime_commit_text(emuenv.ime, string_utils::utf8_to_utf16(filtered));
    }
    if (ime_dialog_active(emuenv)) {
        finish_ime_dialog(emuenv);
    } else if (emuenv.ime.state) {
        std::lock_guard<std::mutex> lock(emuenv.ime.mutex);
        emuenv.ime.push_event(SCE_IME_EVENT_PRESS_ENTER);
    }
}

void open_keyboard() {
    auto *emuenv = engine().emuenv.get();
    auto host = dialogs();
    if (!emuenv || !host || !any_ime_active(*emuenv))
        return;
    std::lock_guard lock(keyboard_mutex);
    if (keyboard_token)
        return;
    std::string text, title;
    bool multiline = false;
    uint32_t max_length = 0;
    {
        std::lock_guard<std::recursive_mutex> dialog_lock(emuenv->common_dialog.mutex);
        std::lock_guard<std::mutex> ime_lock(emuenv->ime.mutex);
        text = string_utils::utf16_to_utf8(emuenv->ime.str);
        if (ime_dialog_active(*emuenv)) {
            multiline = emuenv->common_dialog.ime.multiline;
            max_length = emuenv->common_dialog.ime.max_length;
            title = emuenv->common_dialog.ime.title;
        } else {
            multiline = (emuenv->ime.param.option & SCE_IME_OPTION_MULTILINE) != 0;
            max_length = emuenv->ime.param.maxTextLength;
        }
    }
    // Same request shape as every engine's keyboard dialog: prohibitFlags bit 2 is single-line.
    const std::string json = "{\"initial\":" + json_quote(text) + ",\"title\":" + json_quote(title)
        + ",\"prohibitFlags\":" + (multiline ? "0" : "2")
        + ",\"maxLength\":" + std::to_string(max_length ? max_length : 511) + "}";
    keyboard_token = host->open(OMNI_HOST_KEYBOARD, json, [](int32_t status, const std::string &reply) {
        {
            std::lock_guard lock(keyboard_mutex);
            keyboard_token = 0;
        }
        auto *env = engine().emuenv.get();
        if (!env || !any_ime_active(*env))
            return;
        if (status == 0)
            submit_ime(*env, reply);
        else
            cancel_ime(*env);
    });
}

void close_keyboard() {
    uint64_t token;
    {
        std::lock_guard lock(keyboard_mutex);
        token = keyboard_token;
        keyboard_token = 0;
    }
    if (token)
        if (auto host = dialogs())
            host->dismiss(token);
}

} // namespace

engine_state &engine() {
    static auto *state = new engine_state;
    return *state;
}

std::shared_ptr<host::host_requests> dialogs() {
    return std::atomic_load(&requests);
}

void log(int severity, const std::string &message) {
    if (severity <= 1)
        LOG_ERROR("{}", message);
    else
        LOG_INFO("{}", message);
    if (callbacks.log)
        callbacks.log(callbacks.userdata, severity, message.c_str());
}

power_state current_power() {
    std::lock_guard lock(power_mutex);
    return power;
}

void set_power(const power_state &state) {
    std::lock_guard lock(power_mutex);
    power = state;
}

bool session_active() {
    auto &state = engine();
    return state.session && state.session->has_active_session();
}

omni_host_result initialize(const char *data, const char *cache, const omni_host_callbacks *host) {
    if (!data || !cache || !host || host->size < sizeof(omni_host_callbacks))
        return OMNI_HOST_INVALID_ARGUMENT;
    std::lock_guard lock(lifecycle);
    auto &state = engine();
    if (state.initialized)
        return OMNI_HOST_OK;
    callbacks = *host;
    host::boundary_callbacks() = callbacks;
    std::atomic_store(&requests, std::make_shared<host::host_requests>(callbacks));

    const fs::path storage = fs::path(data) / "";
    state.data_path = storage;
    const fs::path assets = prepare_static_assets(storage);
    Root &root = state.root_paths;
    root.set_static_assets_path(assets / "");
    root.set_vita_fs_path(storage / "vita" / "");
    root.set_log_path(storage);
    root.set_config_path(storage);
    root.set_shared_path(storage);
    root.set_cache_path(fs::path(cache) / "");
    root.set_patch_path(storage / "patch" / "");
    root.set_cheat_path(storage / "cheats" / "");
    for (const auto &directory : { root.get_vita_fs_path(), root.get_cache_path(), root.get_log_path() / "shaderlog",
             root.get_log_path() / "texturelog", root.get_patch_path(), root.get_cheat_path(), root.get_shared_path() / "textures" })
        fs::create_directories(directory);

    if (logging::init(root, true) != Success)
        return OMNI_HOST_FAILED;
    LOG_INFO("Omnidroid Vita engine starting (host ABI {})", OMNI_HOST_ABI_VERSION);

    auto emuenv = std::make_unique<EmuEnvState>();
    Config cfg{};
    char arg0[] = "vita3k";
    char *argv[] = { arg0, nullptr };
    if (config::init_config(cfg, 1, argv, root) != Success) {
        log(1, "Failed to initialise the Vita3K configuration.");
        return OMNI_HOST_FAILED;
    }
    // Omnidroid owns the frontend: no welcome, updater, GUI overlays or SDL audio.
    cfg.audio_backend = "Cubeb";
    cfg.backend_renderer = "Vulkan";
    cfg.show_welcome = false;
    cfg.check_for_updates = false;
    cfg.discord_rich_presence = false;
    cfg.performance_overlay = false;
    cfg.show_live_area_screen = false;
    cfg.boot_apps_full_screen = true;
    cfg.warn_missing_firmware = false;
    // Omnidroid draws its own overlays; Vita3K's shader-compile notice covers the game.
    cfg.show_compile_shaders = false;
    fs::create_directories(cfg.get_vita_fs_path());

    android_driver::log_device_identity();
    // Adreno 6xx Turnip: LRZ fast clear leaves stale early-depth data after a depth clear.
    std::string tu_debug = cfg.tu_debug;
    if (android_driver::is_adreno_6xx() && tu_debug.find("nolrz") == std::string::npos)
        tu_debug += tu_debug.empty() ? "nolrzfc" : ",nolrzfc";
    if (!tu_debug.empty())
        setenv("TU_DEBUG", tu_debug.c_str(), 1);

    if (!app::init(*emuenv, cfg, root)) {
        log(1, "Failed to initialise the emulated Vita environment.");
        return OMNI_HOST_FAILED;
    }
    emuenv->vulkan_device_info = std::make_unique<renderer::VulkanDeviceInfo>(renderer::enumerate_vulkan_devices());
    if (emuenv->cfg.controller_binds.size() != 15 || emuenv->cfg.controller_axis_binds.size() != 6)
        app::reset_controller_binding(*emuenv);
    emuenv->motion.host_sensors = true;
    init_libraries(*emuenv);
    if (!app::init_apps_list(*emuenv))
        LOG_ERROR("Failed to initialise apps list.");
    app::load_users(*emuenv);
    if (!app::ensure_current_user(*emuenv)) {
        log(1, "Failed to initialise the Vita user profile.");
        return OMNI_HOST_FAILED;
    }
    compat::load_from_disk(emuenv->compat, std::filesystem::path(emuenv->cache_path.string()));
    config::serialize_config(emuenv->cfg, emuenv->cfg.config_path);

    state.emuenv = std::move(emuenv);
    state.session = std::make_unique<app::AppSessionController>(*state.emuenv);
    state.initialized = true;
    return OMNI_HOST_OK;
}

omni_host_result boot(const char *title_id) {
    if (!title_id || !*title_id)
        return OMNI_HOST_INVALID_ARGUMENT;
    std::lock_guard lock(lifecycle);
    auto &state = engine();
    if (!state.initialized)
        return OMNI_HOST_BUSY;
    if (session_active())
        return OMNI_HOST_BUSY;
    std::atomic_store(&requests, std::make_shared<host::host_requests>(callbacks));
    app::scan_apps(*state.emuenv);
    AppLaunchRequest request{ .app_path = title_id };
    return runner().start(std::move(request));
}

int32_t state() {
    auto &current = engine();
    if (!current.initialized || !current.session || !current.session->has_active_session())
        return OMNI_HOST_STOPPED;
    if (!current.session->is_running())
        return OMNI_HOST_STARTING;
    return current.session->is_paused() ? OMNI_HOST_PAUSED : OMNI_HOST_RUNNING;
}

omni_host_result pause() {
    auto &current = engine();
    if (!current.initialized)
        return OMNI_HOST_BUSY;
    current.session->set_pause_reason(app::AppSessionPauseReason::User, true);
    return OMNI_HOST_OK;
}

omni_host_result resume() {
    auto &current = engine();
    if (!current.initialized)
        return OMNI_HOST_BUSY;
    current.session->set_pause_reason(app::AppSessionPauseReason::User, false);
    current.session->set_pause_reason(app::AppSessionPauseReason::Background, false);
    return OMNI_HOST_OK;
}

omni_host_result stop() {
    std::lock_guard lock(lifecycle);
    if (!engine().initialized)
        return OMNI_HOST_OK;
    close_keyboard();
    runner().stop();
    return OMNI_HOST_OK;
}

void surface(void *native, uint32_t width, uint32_t height) {
    auto *replacement = static_cast<ANativeWindow *>(native);
    {
        std::lock_guard lock(surface_mutex);
        if (replacement)
            ANativeWindow_acquire(replacement);
        if (window)
            ANativeWindow_release(window);
        window = replacement;
        if (replacement && (!width || !height)) {
            width = ANativeWindow_getWidth(replacement);
            height = ANativeWindow_getHeight(replacement);
        }
        surface_width = width;
        surface_height = height;
    }
    omnidroid_vita_set_surface_status(replacement != nullptr);
    auto &current = engine();
    if (current.initialized && current.session)
        current.session->set_pause_reason(app::AppSessionPauseReason::Background, replacement == nullptr);
}

void display_rate(double hz) {
    if (std::isfinite(hz) && hz >= 24.0 && hz <= 360.0)
        refresh_rate = hz;
}

void input(uint32_t port, const omni_host_pad *pad) {
    auto &current = engine();
    if (!current.initialized || !pad || port > 3)
        return;
    // Bits follow SDL_GamepadButton, which Vita3K's controller bindings map to the Vita.
    // Face buttons: A right (circle), B bottom (cross), X top (triangle), Y left (square).
    static constexpr std::pair<uint32_t, int> buttons[] = {
        { OMNI_HOST_BUTTON_A, SDL_GAMEPAD_BUTTON_EAST },
        { OMNI_HOST_BUTTON_B, SDL_GAMEPAD_BUTTON_SOUTH },
        { OMNI_HOST_BUTTON_X, SDL_GAMEPAD_BUTTON_NORTH },
        { OMNI_HOST_BUTTON_Y, SDL_GAMEPAD_BUTTON_WEST },
        { OMNI_HOST_BUTTON_L1, SDL_GAMEPAD_BUTTON_LEFT_SHOULDER },
        { OMNI_HOST_BUTTON_R1, SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER },
        { OMNI_HOST_BUTTON_START, SDL_GAMEPAD_BUTTON_START },
        { OMNI_HOST_BUTTON_SELECT, SDL_GAMEPAD_BUTTON_BACK },
        { OMNI_HOST_BUTTON_L3, SDL_GAMEPAD_BUTTON_LEFT_STICK },
        { OMNI_HOST_BUTTON_R3, SDL_GAMEPAD_BUTTON_RIGHT_STICK },
        { OMNI_HOST_BUTTON_UP, SDL_GAMEPAD_BUTTON_DPAD_UP },
        { OMNI_HOST_BUTTON_DOWN, SDL_GAMEPAD_BUTTON_DPAD_DOWN },
        { OMNI_HOST_BUTTON_LEFT, SDL_GAMEPAD_BUTTON_DPAD_LEFT },
        { OMNI_HOST_BUTTON_RIGHT, SDL_GAMEPAD_BUTTON_DPAD_RIGHT },
    };
    uint32_t pressed = 0;
    for (const auto &[bit, button] : buttons) {
        if (pad->buttons & bit)
            pressed |= 1u << button;
    }
    // L2/R2 reach the Vita through the analog trigger axes (PS TV / extended pads).
    const auto axis = [](int16_t value) { return std::clamp(value / 32767.0f, -1.0f, 1.0f); };
    const float l2 = (pad->buttons & OMNI_HOST_BUTTON_L2) ? 1.0f : pad->l2 / 255.0f;
    const float r2 = (pad->buttons & OMNI_HOST_BUTTON_R2) ? 1.0f : pad->r2 / 255.0f;
    // Axis order follows SDL_GamepadAxis: LX, LY, RX, RY, left trigger, right trigger.
    const float axes[6] = { axis(pad->lx), axis(pad->ly), axis(pad->rx), axis(pad->ry), l2, r2 };
    ctrl_set_direct_pad(*current.emuenv, pad_device_base + static_cast<int>(port), "Omnidroid", 0, 0, 0, pressed, axes);
}

void touch(uint32_t panel, uint32_t pointer, omni_host_touch_action action, float x, float y) {
    auto &current = engine();
    if (!current.initialized || panel != 0)
        return;
    SDL_TouchFingerEvent finger{};
    switch (action) {
    case OMNI_HOST_TOUCH_DOWN: finger.type = SDL_EVENT_FINGER_DOWN; break;
    case OMNI_HOST_TOUCH_MOVE: finger.type = SDL_EVENT_FINGER_MOTION; break;
    case OMNI_HOST_TOUCH_UP: finger.type = SDL_EVENT_FINGER_UP; break;
    default: finger.type = SDL_EVENT_FINGER_CANCELED; break;
    }
    finger.timestamp = static_cast<Uint64>(std::chrono::duration_cast<std::chrono::nanoseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count());
    finger.touchID = 1;
    finger.fingerID = pointer + 1;
    finger.x = std::clamp(x, 0.0f, 1.0f);
    finger.y = std::clamp(y, 0.0f, 1.0f);
    finger.pressure = action == OMNI_HOST_TOUCH_UP || action == OMNI_HOST_TOUCH_CANCEL ? 0.0f : 1.0f;
    handle_touch_event(current.emuenv->touch, finger);
    // Vita3K's in-frame dialogs (save data, messages) read the overlay pointer.
    auto &mouse = current.emuenv->ctrl.overlay_mouse;
    mouse.x.store(finger.x * 960.f, std::memory_order_relaxed);
    mouse.y.store(finger.y * 544.f, std::memory_order_relaxed);
    mouse.pressed.store(action == OMNI_HOST_TOUCH_DOWN || action == OMNI_HOST_TOUCH_MOVE, std::memory_order_relaxed);
}

void sensor(omni_host_sensor_kind kind, float x, float y, float z, uint64_t timestamp_ns) {
    auto &current = engine();
    if (!current.initialized)
        return;
    SDL_SensorEvent event{};
    event.type = SDL_EVENT_SENSOR_UPDATE;
    event.which = kind == OMNI_HOST_ACCELEROMETER ? 1 : 2;
    event.data[0] = x;
    event.data[1] = y;
    event.data[2] = z;
    event.sensor_timestamp = timestamp_ns;
    handle_motion_event(*current.emuenv, kind == OMNI_HOST_ACCELEROMETER ? SDL_SENSOR_ACCEL : SDL_SENSOR_GYRO, event);
}

omni_host_result dialog_result(uint64_t token, int32_t status, const char *text) {
    auto host = dialogs();
    return host && host->reply(token, status, text ? text : "") ? OMNI_HOST_OK : OMNI_HOST_NOT_FOUND;
}

} // namespace omnidroid::vita

/* Host services declared by the engine patches (util/omnidroid_platform.h, ime/keyboard.h). */
namespace omnidroid_platform {
SDL_PowerState power_info(int *seconds, int *percent) {
    const auto state = omnidroid::vita::current_power();
    if (seconds)
        *seconds = state.seconds;
    if (percent)
        *percent = state.percent;
    if (!state.present)
        return SDL_POWERSTATE_NO_BATTERY;
    if (state.percent < 0)
        return SDL_POWERSTATE_UNKNOWN;
    if (state.charging)
        return state.percent >= 100 ? SDL_POWERSTATE_CHARGED : SDL_POWERSTATE_CHARGING;
    return SDL_POWERSTATE_ON_BATTERY;
}
} // namespace omnidroid_platform

namespace ime {
void set_sdl_window(SDL_Window *) {}

void set_keyboard_active(bool active) {
    if (active)
        omnidroid::vita::open_keyboard();
    else
        omnidroid::vita::close_keyboard();
}

void notify_ime_state_changed() {
    auto *emuenv = omnidroid::vita::engine().emuenv.get();
    if (emuenv && !omnidroid::vita::any_ime_active(*emuenv))
        omnidroid::vita::close_keyboard();
}
} // namespace ime
