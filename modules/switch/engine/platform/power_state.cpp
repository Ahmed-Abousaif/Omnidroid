// Battery state read by common/device_power_state.cpp. Eden's Java frontend updates
// these from Android's battery broadcasts; the engine reports a charged battery.
#include <atomic>

std::atomic<int> g_battery_percentage = {100};
std::atomic<bool> g_is_charging = {false};
std::atomic<bool> g_has_battery = {true};
