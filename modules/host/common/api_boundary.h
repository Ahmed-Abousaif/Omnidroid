#pragma once

#include "omnidroid_host.h"
#include <algorithm>
#include <cstring>
#include <exception>
#include <string>
#include <type_traits>

namespace omnidroid::host {

/* Set by each engine during initialize so boundary failures reach the host log. */
inline omni_host_callbacks& boundary_callbacks() {
    static omni_host_callbacks callbacks{};
    return callbacks;
}

inline size_t copy_string(const std::string& value, char* buffer, size_t capacity) {
    if (buffer && capacity) {
        const auto copied = std::min(value.size(), capacity - 1);
        std::memcpy(buffer, value.data(), copied);
        buffer[copied] = 0;
    }
    return value.size() + 1;
}

/* The public ABI must never unwind through a host compiled with another STL. */
template<auto Function> struct boundary;
template<class R, class... A, R (*Function)(A...)> struct boundary<Function> {
    static R invoke(A... args) noexcept {
        try { return Function(args...); }
        catch (const std::exception& error) { report(error.what()); }
        catch (...) { report("Unhandled engine exception"); }
        if constexpr (std::is_same_v<R, omni_host_result>) return OMNI_HOST_FAILED;
        else if constexpr (std::is_same_v<R, int32_t>) return -1;
        else if constexpr (!std::is_void_v<R>) return R{};
    }
    static void report(const char* message) noexcept {
        try {
            const auto& host = boundary_callbacks();
            if (host.log) host.log(host.userdata, 1, message);
        } catch (...) {}
    }
};

} // namespace omnidroid::host
