#include "runtime.h"

#include "api_boundary.h"
#include "jni_adapter.h"

#include <util/omnidroid_platform.h>

namespace {
using namespace omnidroid::vita;
using omnidroid::host::boundary;

omni_host_result vita_pause() { return omnidroid::vita::pause(); }
omni_host_result vita_resume() { return omnidroid::vita::resume(); }
omni_host_result vita_stop() { return omnidroid::vita::stop(); }
}

extern "C" const omni_host_api *omni_vita_get_api(uint32_t version) {
    static const omni_host_api api = {
        sizeof(omni_host_api),
        OMNI_HOST_ABI_VERSION,
        OMNI_HOST_PROFILE,
        "vita3k",
        boundary<initialize>::invoke,
        boundary<boot>::invoke,
        boundary<state>::invoke,
        boundary<vita_pause>::invoke,
        boundary<vita_resume>::invoke,
        boundary<vita_stop>::invoke,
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
        nullptr, // Vita3K has no save states.
        nullptr,
        nullptr,
    };
    return version == OMNI_HOST_ABI_VERSION ? &api : nullptr;
}

namespace omnidroid_platform {
void *jni_env() {
    return omnidroid::host::jni::current_env();
}
} // namespace omnidroid_platform

OMNI_HOST_JNI_ADAPTER(Java_com_omnidroid_app_shared_vita_Vita3kNative_, omni_vita_get_api, "Omnidroid-Vita")
