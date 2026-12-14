// Host-side tests for the shared native host contract: the exception boundary,
// string copying and the guest-dialog request queue. Build with any C++20 compiler
// (see .github/workflows/vita-native.yml for the command line).
#include "api_boundary.h"
#include "host_requests.h"

#include <cassert>
#include <cstdio>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
std::vector<std::string> logged;
struct dialog_event {
    uint64_t token;
    omni_host_dialog_kind kind;
    std::string json;
};
std::vector<dialog_event> dialogs;

omni_host_callbacks test_callbacks() {
    omni_host_callbacks callbacks{};
    callbacks.size = sizeof(callbacks);
    callbacks.log = [](void *, int32_t, const char *message) { logged.emplace_back(message); };
    callbacks.dialog = [](void *, uint64_t token, omni_host_dialog_kind kind, const char *json) {
        dialogs.push_back({ token, kind, json });
    };
    return callbacks;
}

omni_host_result throws_runtime() { throw std::runtime_error("engine failed"); }
int32_t throws_unknown() { throw 42; }
size_t returns_size() { return 7; }

void boundary_turns_exceptions_into_results() {
    omnidroid::host::boundary_callbacks() = test_callbacks();
    logged.clear();
    assert(omnidroid::host::boundary<throws_runtime>::invoke() == OMNI_HOST_FAILED);
    assert(omnidroid::host::boundary<throws_unknown>::invoke() == -1);
    assert(omnidroid::host::boundary<returns_size>::invoke() == 7);
    assert(logged.size() == 2 && logged[0] == "engine failed" && logged[1] == "Unhandled engine exception");
}

void copy_string_reports_required_size() {
    char small[4];
    assert(omnidroid::host::copy_string("hello", small, sizeof(small)) == 6);
    assert(std::string(small) == "hel");
    assert(omnidroid::host::copy_string("hello", nullptr, 0) == 6);
}

void requests_complete_once_and_close_cancels() {
    dialogs.clear();
    omnidroid::host::host_requests requests(test_callbacks());
    int completions = 0;
    std::string reply;
    const auto token = requests.open(OMNI_HOST_KEYBOARD, "{}", [&](int32_t status, const std::string &text) {
        ++completions;
        assert(status == 0);
        reply = text;
    });
    assert(token && dialogs.size() == 1 && dialogs[0].kind == OMNI_HOST_KEYBOARD);
    assert(requests.reply(token, 0, "typed"));
    assert(!requests.reply(token, 0, "again"));
    assert(completions == 1 && reply == "typed");

    int cancelled = 0;
    requests.open(OMNI_HOST_MESSAGE, "{}", [&](int32_t status, const std::string &) {
        assert(status == -7);
        ++cancelled;
    });
    requests.close(-7);
    assert(cancelled == 1 && dialogs.back().kind == OMNI_HOST_DIALOG_CLOSE);
    assert(requests.open(OMNI_HOST_MESSAGE, "{}", nullptr) == 0);
}

void dismiss_does_not_complete() {
    dialogs.clear();
    omnidroid::host::host_requests requests(test_callbacks());
    bool completed = false;
    const auto token = requests.open(OMNI_HOST_MESSAGE, "{}", [&](int32_t, const std::string &) { completed = true; });
    requests.dismiss(token);
    assert(!completed && dialogs.back().kind == OMNI_HOST_DIALOG_CLOSE);
    assert(!requests.reply(token, 0, ""));
}
} // namespace

int main() {
    boundary_turns_exceptions_into_results();
    copy_string_reports_required_size();
    requests_complete_once_and_close_cancels();
    dismiss_does_not_complete();
    std::puts("host contract: all tests passed");
    return 0;
}
