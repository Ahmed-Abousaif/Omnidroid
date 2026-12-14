// Omnidroid's Eden host session. Modeled on Eden's Android EmulationSession
// (src/android/app/src/main/jni/native.cpp, GPL-3.0-or-later), without JNI.

#include "session.h"

#include "api_boundary.h"
#include "jni_host.h"
#include "keyboard.h"

#include "jni/emu_window/emu_window.h"
#include "jni/native.h"

#include "common/dynamic_library.h"
#include "common/fs/path_util.h"
#include "common/logging.h"
#include "common/settings.h"
#include "core/core.h"
#include "core/cpu_manager.h"
#include "core/crypto/key_manager.h"
#include "core/file_sys/common_funcs.h"
#include "core/file_sys/content_archive.h"
#include "core/file_sys/registered_cache.h"
#include "core/frontend/applets/cabinet.h"
#include "core/frontend/applets/controller.h"
#include "core/frontend/applets/error.h"
#include "core/frontend/applets/general.h"
#include "core/frontend/applets/mii_edit.h"
#include "core/frontend/applets/profile_select.h"
#include "core/frontend/applets/software_keyboard.h"
#include "core/frontend/applets/web_browser.h"
#include "core/file_sys/vfs/vfs_real.h"
#include "core/hle/service/am/applet_manager.h"
#include "core/hle/service/am/frontend/applets.h"
#include "core/hle/service/filesystem/filesystem.h"
#include "core/loader/loader.h"
#include "core/perf_stats.h"
#include "hid_core/frontend/emulated_controller.h"
#include "hid_core/hid_core.h"
#include "hid_core/hid_types.h"
#include "input_common/drivers/touch_screen.h"
#include "input_common/drivers/virtual_gamepad.h"
#include "input_common/main.h"
#include "video_core/gpu.h"
#include "video_core/rasterizer_interface.h"
#include "video_core/renderer_base.h"

#include <adrenotools/driver.h>
#include <android/native_window.h>
#include <dlfcn.h>

extern "C" {
#include <libavcodec/jni.h>
}

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <optional>
#include <thread>

namespace omnidroid::eden {

omni_host_callbacks callbacks{};
std::recursive_mutex lifecycle;

namespace {

std::shared_ptr<host::host_requests> requests;

struct gpu_driver {
    std::string hook_dir, driver_dir, driver_name, redirect_dir;
};

class session {
public:
    session() : vfs{std::make_shared<FileSys::RealVfsFilesystem>()} {}

    Core::System system;
    InputCommon::InputSubsystem input;
    std::shared_ptr<FileSys::VfsFilesystem> vfs;
    std::unique_ptr<FileSys::ManualContentProvider> manual_provider;
    std::unique_ptr<EmuWindow_Android> window;
    std::shared_ptr<Common::DynamicLibrary> vulkan_library;
    ANativeWindow *native_window = nullptr;
    std::mutex window_mutex;
    std::atomic<bool> is_running{false}, is_paused{false}, started{false};
    std::mutex mutex;
    std::condition_variable_any cv;
    std::optional<u64> pending_shader_cache_title;
    std::atomic<s32> next_program_index{-1};
    std::atomic<u64> next_program_id{0};
    Core::SystemResultStatus load_result{Core::SystemResultStatus::ErrorNotInitialized};
    std::thread thread;
    gpu_driver driver;
    bool docked = false;
    std::vector<std::string> content_files;
    bool initialized = false;

    void configure_content(const std::string &path) {
        const auto file = system.GetFilesystem()->OpenFile(path, FileSys::OpenMode::Read);
        if (!file || manual_provider->AddEntriesFromContainer(file))
            return;
        auto loader = Loader::GetLoader(system, file);
        if (!loader)
            return;
        const auto type = loader->GetFileType();
        u64 program_id = 0;
        if (type == Loader::FileType::NCA && loader->ReadProgramId(program_id) == Loader::ResultStatus::Success) {
            manual_provider->AddEntry(FileSys::TitleType::Application,
                FileSys::GetCRTypeFromNCAType(FileSys::NCA{file}.GetType()), program_id, file);
        }
    }

    void reset_filesystem() {
        system.SetFilesystem(vfs);
        system.GetUserChannel().clear();
        manual_provider = std::make_unique<FileSys::ManualContentProvider>();
        system.SetContentProvider(std::make_unique<FileSys::ContentProviderUnion>());
        system.RegisterContentProvider(FileSys::ContentProviderUnionSlot::FrontendManual, manual_provider.get());
        system.GetFileSystemController().CreateFactories(*vfs);
    }

    void load_gpu_driver() {
        void *handle = nullptr;
        const char *redirect = nullptr;
        int flags = 0;
        if (Settings::values.renderer_debug && !driver.redirect_dir.empty()) {
            flags |= ADRENOTOOLS_DRIVER_FILE_REDIRECT;
            redirect = driver.redirect_dir.c_str();
        }
        if (!driver.driver_name.empty()) {
            handle = adrenotools_open_libvulkan(RTLD_NOW, flags | ADRENOTOOLS_DRIVER_CUSTOM, nullptr,
                driver.hook_dir.c_str(), driver.driver_dir.c_str(), driver.driver_name.c_str(), redirect, nullptr);
            if (!handle)
                log(2, "Custom GPU driver failed to load; using the system driver.");
        }
        if (!handle && !driver.hook_dir.empty())
            handle = adrenotools_open_libvulkan(RTLD_NOW, flags, nullptr, driver.hook_dir.c_str(), nullptr, nullptr, redirect, nullptr);
        if (!handle)
            handle = dlopen("libvulkan.so", RTLD_NOW);
        vulkan_library = std::make_shared<Common::DynamicLibrary>(handle);
    }

    void apply_controllers() {
        auto &hid = system.HIDCore();
        auto *handheld = hid.GetEmulatedController(Core::HID::NpadIdType::Handheld);
        auto *player_one = hid.GetEmulatedController(Core::HID::NpadIdType::Player1);
        const auto style = docked ? Core::HID::NpadStyleIndex::Fullkey : Core::HID::NpadStyleIndex::Handheld;
        for (auto *controller : { handheld, player_one }) {
            controller->EnableConfiguration();
            controller->SetNpadStyleIndex(style);
        }
        if (docked) {
            player_one->Connect();
            handheld->Disconnect();
        } else {
            handheld->Connect();
            player_one->Disconnect();
        }
        for (auto *controller : { handheld, player_one }) {
            controller->DisableConfiguration();
            controller->SaveCurrentConfig();
        }
    }

    /* The virtual gamepad port Eden binds to the active controller (8 is handheld). */
    size_t active_port() const { return docked ? 0 : 8; }

    Core::SystemResultStatus start(const std::string &path, size_t program_index, bool frontend_initiated) {
        std::scoped_lock lock(mutex);
        {
            std::lock_guard window_lock(window_mutex);
            window = std::make_unique<EmuWindow_Android>(native_window, vulkan_library);
        }
        system.SetShuttingDown(false);
        system.ApplySettings();
        Settings::LogSettings();
        system.HIDCore().ReloadInputDevices();
        system.SetFrontendAppletSet({
            nullptr, // Amiibo settings
            nullptr, // Controller selector
            nullptr, // Error display
            nullptr, // Mii editor
            nullptr, // Parental controls
            nullptr, // Photo viewer
            nullptr, // Profile selector
            std::make_unique<HostKeyboard>(), // Software keyboard
            nullptr, // Web browser
            nullptr, // Net connect
        });
        configure_content(path);
        for (const auto &file : content_files)
            configure_content(file);

        const u64 previous_program_id = program_index != 0
                && next_program_id.load() > static_cast<u64>(Service::AM::AppletProgramId::MaxProgramId)
            ? next_program_id.load()
            : 0;
        Service::AM::FrontendAppletParameters params{
            .program_id = previous_program_id,
            .applet_id = Service::AM::AppletId::Application,
            .launch_type = frontend_initiated ? Service::AM::LaunchType::FrontendInitiated
                                              : Service::AM::LaunchType::ApplicationInitiated,
            .program_index = static_cast<s32>(program_index),
            .previous_program_index = previous_program_id != 0
                ? static_cast<s32>(previous_program_id - FileSys::GetBaseTitleID(previous_program_id))
                : -1,
        };
        load_result = system.Load(*window, path, params);
        if (load_result != Core::SystemResultStatus::Success)
            return load_result;
        apply_controllers();
        system.GPU().Start();
        system.GetCpuManager().OnGpuReady();
        system.RegisterExitCallback([this] { halt(); });
        system.RegisterApplicationChangedCallback([this](u64 id) { request_shader_reload(id); });
        system.RegisterExecuteProgramCallback([this](std::size_t index) {
            next_program_id = system.GetApplicationProcessProgramID();
            next_program_index = static_cast<s32>(index);
            halt();
        });
        return Core::SystemResultStatus::Success;
    }

    void load_disk_cache(u64 program_id) {
        if (!Settings::values.use_disk_shader_cache.GetValue())
            return;
        system.Renderer().ReadRasterizer()->LoadDiskResources(program_id, std::stop_token{},
            [](VideoCore::LoadCallbackStage, int value, int maximum) {
                if (callbacks.progress)
                    callbacks.progress(callbacks.userdata, 0, value, maximum, "Loading shaders");
            });
    }

    void run() {
        is_running = true;
        load_disk_cache(system.GetApplicationProcessProgramID());
        void(system.Run());
        while (true) {
            std::optional<u64> reload;
            {
                std::unique_lock lock(mutex);
                if (cv.wait_for(lock, std::chrono::milliseconds(800),
                        [&] { return !is_running || pending_shader_cache_title.has_value(); })) {
                    if (!is_running)
                        break;
                    reload = std::exchange(pending_shader_cache_title, std::nullopt);
                }
            }
            if (reload) {
                const bool was_paused = is_paused;
                system.Pause();
                system.GPU().WaitForIdle();
                system.GPU().ObtainContext();
                load_disk_cache(*reload);
                system.GPU().ReleaseContext();
                if (!was_paused)
                    system.Run();
            }
        }
    }

    void shutdown() {
        std::scoped_lock lock(mutex);
        is_running = false;
        system.HIDCore().UnloadInputDevices();
        system.HIDCore().SetSupportedStyleTag({ Core::HID::NpadStyleSet::All });
        if (load_result == Core::SystemResultStatus::Success) {
            system.DetachDebugger();
            system.ShutdownMainProcess();
            load_result = Core::SystemResultStatus::ErrorNotInitialized;
        }
        std::lock_guard window_lock(window_mutex);
        window.reset();
    }

    void halt() {
        std::scoped_lock lock(mutex);
        is_running = false;
        cv.notify_one();
    }

    void request_shader_reload(u64 program_id) {
        {
            std::scoped_lock lock(mutex);
            pending_shader_cache_title = program_id;
        }
        cv.notify_one();
    }

    /* One boot, including sub-programs the game launches (ExecuteProgram). */
    void session_thread(std::string path) {
        size_t program_index = 0;
        bool frontend = true;
        while (true) {
            const auto result = start(path, program_index, frontend);
            if (result != Core::SystemResultStatus::Success) {
                log(1, "The Switch game could not start (Eden error " + std::to_string(static_cast<int>(result)) + ").");
                shutdown();
                break;
            }
            run();
            const s32 next = next_program_index.exchange(-1);
            shutdown();
            if (next < 0)
                break;
            program_index = static_cast<size_t>(next);
            frontend = false;
        }
        started = false;
    }
};

session &instance() {
    static auto *value = new session;
    return *value;
}

} // namespace

std::shared_ptr<host::host_requests> dialogs() {
    return std::atomic_load(&requests);
}

void log(int severity, const std::string &message) {
    if (severity <= 1)
        LOG_ERROR(Frontend, "{}", message);
    else
        LOG_INFO(Frontend, "{}", message);
    if (callbacks.log)
        callbacks.log(callbacks.userdata, severity, message.c_str());
}

bool initialized() { return instance().initialized; }

bool running() { return instance().started; }

void set_docked(bool docked) {
    instance().docked = docked;
    Settings::values.use_docked_mode.SetValue(docked ? Settings::ConsoleMode::Docked : Settings::ConsoleMode::Handheld);
    if (instance().is_running) {
        instance().apply_controllers();
        instance().system.ApplySettings();
    }
}

void set_gpu_driver(const std::string &hook_dir, const std::string &driver_dir, const std::string &driver_name,
    const std::string &redirect_dir) {
    instance().driver = { hook_dir, driver_dir, driver_name, redirect_dir };
}

void set_content_files(std::vector<std::string> files) {
    instance().content_files = std::move(files);
}

omni_host_result initialize(const char *data, const char *cache, const omni_host_callbacks *host) {
    if (!data || !cache || !host || host->size < sizeof(omni_host_callbacks))
        return OMNI_HOST_INVALID_ARGUMENT;
    std::lock_guard lock(lifecycle);
    auto &state = instance();
    if (state.initialized)
        return OMNI_HOST_OK;
    callbacks = *host;
    host::boundary_callbacks() = callbacks;
    std::atomic_store(&requests, std::make_shared<host::host_requests>(callbacks));

    if (auto *vm = host::jni::java_vm())
        av_jni_set_java_vm(vm, nullptr); // MediaCodec video decoding
    Common::FS::SetAppDirectory(data);
    Common::Log::Initialize();
    Common::Log::Start();
    state.system.Initialize();
    state.input.Initialize();
    load_global_config();
    // Omnidroid owns the frontend: cubeb audio, no update checks, no web or multiplayer UI.
    Settings::values.sink_id.SetValue(Settings::AudioEngine::Cubeb);
    state.reset_filesystem();
    Core::Crypto::KeyManager::Instance().ReloadKeys();
    state.initialized = true;
    LOG_INFO(Frontend, "Omnidroid Eden engine initialized (host ABI {})", OMNI_HOST_ABI_VERSION);
    return OMNI_HOST_OK;
}

omni_host_result boot(const char *path) {
    if (!path || !*path)
        return OMNI_HOST_INVALID_ARGUMENT;
    std::lock_guard lock(lifecycle);
    auto &state = instance();
    if (!state.initialized)
        return OMNI_HOST_BUSY;
    if (state.started)
        return OMNI_HOST_BUSY;
    std::atomic_store(&requests, std::make_shared<host::host_requests>(callbacks));
    if (state.thread.joinable())
        state.thread.join();
    state.load_gpu_driver();
    state.reset_filesystem();
    state.started = true;
    state.is_paused = false;
    state.thread = std::thread([&state, target = std::string(path)] { state.session_thread(target); });
    return OMNI_HOST_OK;
}

int32_t state() {
    auto &current = instance();
    if (!current.initialized || !current.started)
        return OMNI_HOST_STOPPED;
    if (!current.is_running)
        return OMNI_HOST_STARTING;
    return current.is_paused ? OMNI_HOST_PAUSED : OMNI_HOST_RUNNING;
}

omni_host_result pause() {
    auto &current = instance();
    if (!current.is_running)
        return OMNI_HOST_BUSY;
    std::scoped_lock lock(current.mutex);
    current.system.Pause();
    current.is_paused = true;
    return OMNI_HOST_OK;
}

omni_host_result resume() {
    auto &current = instance();
    if (!current.is_running)
        return OMNI_HOST_BUSY;
    std::scoped_lock lock(current.mutex);
    current.system.Run();
    current.is_paused = false;
    return OMNI_HOST_OK;
}

omni_host_result stop() {
    std::lock_guard lock(lifecycle);
    auto &current = instance();
    if (!current.initialized)
        return OMNI_HOST_OK;
    if (auto host = dialogs())
        host->close(-1);
    current.next_program_index = -1;
    current.halt();
    if (current.thread.joinable())
        current.thread.join();
    return OMNI_HOST_OK;
}

void surface(void *native, uint32_t, uint32_t) {
    auto &current = instance();
    auto *replacement = static_cast<ANativeWindow *>(native);
    std::lock_guard lock(current.window_mutex);
    if (replacement)
        ANativeWindow_acquire(replacement);
    if (current.native_window)
        ANativeWindow_release(current.native_window);
    current.native_window = replacement;
    if (current.window)
        current.window->OnSurfaceChanged(replacement);
}

void display_rate(double) {
    // EmuWindow sets ANativeWindow frame-rate hints from the game's own frame pacing.
}

void input(uint32_t port, const omni_host_pad *pad) {
    auto &current = instance();
    if (!current.is_running || !pad || port > 7)
        return;
    using Button = InputCommon::VirtualGamepad::VirtualButton;
    // Switch face buttons sit where the RetroPad names put them: A right, B bottom, X top, Y left.
    static constexpr std::pair<uint32_t, Button> buttons[] = {
        { OMNI_HOST_BUTTON_A, Button::ButtonA }, { OMNI_HOST_BUTTON_B, Button::ButtonB },
        { OMNI_HOST_BUTTON_X, Button::ButtonX }, { OMNI_HOST_BUTTON_Y, Button::ButtonY },
        { OMNI_HOST_BUTTON_L1, Button::TriggerL }, { OMNI_HOST_BUTTON_R1, Button::TriggerR },
        { OMNI_HOST_BUTTON_L2, Button::TriggerZL }, { OMNI_HOST_BUTTON_R2, Button::TriggerZR },
        { OMNI_HOST_BUTTON_START, Button::ButtonPlus }, { OMNI_HOST_BUTTON_SELECT, Button::ButtonMinus },
        { OMNI_HOST_BUTTON_L3, Button::StickL }, { OMNI_HOST_BUTTON_R3, Button::StickR },
        { OMNI_HOST_BUTTON_UP, Button::ButtonUp }, { OMNI_HOST_BUTTON_DOWN, Button::ButtonDown },
        { OMNI_HOST_BUTTON_LEFT, Button::ButtonLeft }, { OMNI_HOST_BUTTON_RIGHT, Button::ButtonRight },
        { OMNI_HOST_BUTTON_HOME, Button::ButtonHome }, { OMNI_HOST_BUTTON_CAPTURE, Button::ButtonCapture },
    };
    auto *gamepad = current.input.GetVirtualGamepad();
    // Player 1 is the handheld console or the docked Pro Controller; other ports map directly.
    const size_t target = port == 0 ? current.active_port() : port;
    for (const auto &[bit, button] : buttons)
        gamepad->SetButtonState(target, button, (pad->buttons & bit) != 0);
    const auto axis = [](int16_t value) { return std::clamp(value / 32767.0f, -1.0f, 1.0f); };
    // Eden's stick Y axis points up.
    gamepad->SetStickPosition(target, InputCommon::VirtualGamepad::VirtualStick::Left, axis(pad->lx), -axis(pad->ly));
    gamepad->SetStickPosition(target, InputCommon::VirtualGamepad::VirtualStick::Right, axis(pad->rx), -axis(pad->ry));
}

void touch(uint32_t panel, uint32_t pointer, omni_host_touch_action action, float x, float y) {
    auto &current = instance();
    if (panel != 0 || !current.is_running)
        return;
    std::lock_guard lock(current.window_mutex);
    if (!current.window)
        return;
    const auto &layout = current.window->GetFramebufferLayout();
    const float px = x * static_cast<float>(layout.width);
    const float py = y * static_cast<float>(layout.height);
    switch (action) {
    case OMNI_HOST_TOUCH_DOWN: current.window->OnTouchPressed(static_cast<int>(pointer), px, py); break;
    case OMNI_HOST_TOUCH_MOVE: current.window->OnTouchMoved(static_cast<int>(pointer), px, py); break;
    default: current.window->OnTouchReleased(static_cast<int>(pointer)); break;
    }
}

void sensor(omni_host_sensor_kind kind, float x, float y, float z, uint64_t timestamp_ns) {
    auto &current = instance();
    if (!current.is_running)
        return;
    static float gyro[3] = {}, accel[3] = {};
    static uint64_t last = 0;
    if (kind == OMNI_HOST_GYROSCOPE) {
        gyro[0] = x; gyro[1] = y; gyro[2] = z;
    } else {
        // Eden expects acceleration in g.
        accel[0] = x / 9.80665f; accel[1] = y / 9.80665f; accel[2] = z / 9.80665f;
    }
    const uint64_t delta_us = last && timestamp_ns > last ? (timestamp_ns - last) / 1000 : 0;
    last = timestamp_ns;
    current.input.GetVirtualGamepad()->SetMotionState(current.active_port(), delta_us,
        gyro[0], gyro[1], gyro[2], accel[0], accel[1], accel[2]);
}

omni_host_result dialog_result(uint64_t token, int32_t status, const char *text) {
    auto host = dialogs();
    return host && host->reply(token, status, text ? text : "") ? OMNI_HOST_OK : OMNI_HOST_NOT_FOUND;
}

Core::System &core_system() { return instance().system; }

} // namespace omnidroid::eden

/* The slice of Eden's EmulationSession that its emu_window.cpp uses. */
EmulationSession &EmulationSession::GetInstance() {
    static EmulationSession session;
    return session;
}
Core::System &EmulationSession::System() { return omnidroid::eden::instance().system; }
const Core::System &EmulationSession::System() const { return omnidroid::eden::instance().system; }
InputCommon::InputSubsystem &EmulationSession::GetInputSubsystem() { return omnidroid::eden::instance().input; }
bool EmulationSession::IsRunning() const { return omnidroid::eden::instance().is_running; }
void EmulationSession::OnEmulationStarted() {
    if (omnidroid::eden::callbacks.property)
        omnidroid::eden::callbacks.property(omnidroid::eden::callbacks.userdata, "first_frame", "true");
}
