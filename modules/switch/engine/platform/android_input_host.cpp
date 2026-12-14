// Omnidroid replacement for Eden's input_common/drivers/android.cpp.
// Omnidroid maps physical controllers itself and feeds Eden's virtual gamepad, so this
// engine has no Java controller objects. It keeps the input-engine plumbing and sends
// vibration (player 1 always uses engine:android as an output device) to the host.

#include "input_common/drivers/android.h"

#include "../session.h"

#include "common/thread.h"

#include <algorithm>

namespace InputCommon {

Android::Android(std::string input_engine_) : InputEngine(std::move(input_engine_)) {
    vibration_thread = std::jthread([this](std::stop_token token) {
        Common::SetCurrentThreadName("Android_Vibration");
        while (!token.stop_requested())
            SendVibrations(nullptr, token);
    });
}

Android::~Android() = default;

void Android::RegisterController(jobject) {}

void Android::SetButtonState(std::string guid, size_t port, int button_id, bool value) {
    SetButton(GetIdentifier(guid, port), button_id, value);
}

void Android::SetAxisPosition(std::string guid, size_t port, int axis_id, float value) {
    SetAxis(GetIdentifier(guid, port), axis_id, value);
}

void Android::SetMotionState(std::string guid, size_t port, u64 delta_timestamp, float gyro_x, float gyro_y,
    float gyro_z, float accel_x, float accel_y, float accel_z) {
    const BasicMotion motion{
        .gyro_x = gyro_x,
        .gyro_y = gyro_y,
        .gyro_z = gyro_z,
        .accel_x = accel_x,
        .accel_y = accel_y,
        .accel_z = accel_z,
        .delta_timestamp = delta_timestamp,
    };
    SetMotion(GetIdentifier(guid, port), 0, motion);
}

Common::Input::DriverResult Android::SetVibration(const PadIdentifier &identifier,
    const Common::Input::VibrationStatus &vibration) {
    vibration_queue.Push(VibrationRequest{ .identifier = identifier, .vibration = vibration });
    return Common::Input::DriverResult::Success;
}

bool Android::IsVibrationEnabled(const PadIdentifier &) {
    return omnidroid::eden::callbacks.rumble != nullptr;
}

std::vector<Common::ParamPackage> Android::GetInputDevices() const {
    return {};
}

std::set<s32> Android::GetDeviceAxes(JNIEnv *, jobject &) const {
    return {};
}

Common::ParamPackage Android::BuildParamPackageForAnalog(PadIdentifier identifier, int axis_x, int axis_y) const {
    Common::ParamPackage params;
    params.Set("engine", GetEngineName());
    params.Set("port", static_cast<int>(identifier.port));
    params.Set("guid", identifier.guid.RawString());
    params.Set("axis_x", axis_x);
    params.Set("axis_y", axis_y);
    return params;
}

Common::ParamPackage Android::BuildAnalogParamPackageForButton(PadIdentifier identifier, s32 axis, bool invert) const {
    Common::ParamPackage params;
    params.Set("engine", GetEngineName());
    params.Set("port", static_cast<int>(identifier.port));
    params.Set("guid", identifier.guid.RawString());
    params.Set("axis", axis);
    params.Set("threshold", "0.5");
    params.Set("invert", invert ? "-" : "+");
    return params;
}

Common::ParamPackage Android::BuildButtonParamPackageForButton(PadIdentifier identifier, s32 button) const {
    Common::ParamPackage params;
    params.Set("engine", GetEngineName());
    params.Set("port", static_cast<int>(identifier.port));
    params.Set("guid", identifier.guid.RawString());
    params.Set("button", button);
    return params;
}

bool Android::MatchVID(Common::UUID device, const std::vector<std::string> &vids) const {
    const auto guid = device.RawString();
    return std::any_of(vids.begin(), vids.end(), [&](const std::string &vid) { return guid.find(vid) != std::string::npos; });
}

AnalogMapping Android::GetAnalogMappingForDevice(const Common::ParamPackage &) {
    return {};
}

ButtonMapping Android::GetButtonMappingForDevice(const Common::ParamPackage &) {
    return {};
}

Common::Input::ButtonNames Android::GetUIName(const Common::ParamPackage &) const {
    return Common::Input::ButtonNames::Value;
}

PadIdentifier Android::GetIdentifier(const std::string &guid, size_t port) const {
    return { .guid = Common::UUID{guid}, .port = port, .pad = 0 };
}

void Android::SendVibrations(JNIEnv *, std::stop_token token) {
    const VibrationRequest request = vibration_queue.PopWait(token);
    if (token.stop_requested())
        return;
    const auto &host = omnidroid::eden::callbacks;
    if (!host.rumble)
        return;
    const auto level = [](f32 amplitude) { return static_cast<uint8_t>(std::clamp(amplitude, 0.0f, 1.0f) * 255.0f); };
    host.rumble(host.userdata, 0, level(request.vibration.low_amplitude), level(request.vibration.high_amplitude));
}

} // namespace InputCommon
