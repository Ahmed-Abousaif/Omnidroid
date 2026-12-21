#include "session.h"

#include "api_boundary.h"
#include "jni_adapter.h"

namespace {
using namespace omnidroid::eden;
using omnidroid::host::boundary;

omni_host_result eden_pause() { return omnidroid::eden::pause(); }
omni_host_result eden_resume() { return omnidroid::eden::resume(); }
omni_host_result eden_stop() { return omnidroid::eden::stop(); }
}

extern "C" const omni_host_api *omni_eden_get_api(uint32_t version) {
    static const omni_host_api api = {
        sizeof(omni_host_api),
        OMNI_HOST_ABI_VERSION,
        OMNI_HOST_PROFILE,
        "eden",
        boundary<initialize>::invoke,
        boundary<boot>::invoke,
        boundary<state>::invoke,
        boundary<eden_pause>::invoke,
        boundary<eden_resume>::invoke,
        boundary<eden_stop>::invoke,
        boundary<surface>::invoke,
        boundary<display_rate>::invoke,
        boundary<input>::invoke,
        boundary<touch>::invoke,
        boundary<sensor>::invoke,
        boundary<setting>::invoke,
        boundary<settings>::invoke,
        boundary<probe>::invoke,
        boundary<install>::invoke,
        boundary<dialog_result>::invoke,
        nullptr, // Eden has no save states.
        nullptr,
        nullptr,
    };
    return version == OMNI_HOST_ABI_VERSION ? &api : nullptr;
}

OMNI_HOST_JNI_ADAPTER(Java_com_omnidroid_app_shared_switch_1emu_EdenNative_, omni_eden_get_api, "Omnidroid-Switch")
