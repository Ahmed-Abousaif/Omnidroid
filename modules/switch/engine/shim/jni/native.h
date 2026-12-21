#pragma once

// Omnidroid replacement for Eden's src/android/app/src/main/jni/native.h.
// Eden's emu_window.cpp is compiled unchanged; it only needs this small slice of
// the upstream Android host's EmulationSession, which Omnidroid's host implements.

#include "core/core.h"
#include "core/perf_stats.h"
#include "input_common/main.h"

class EmulationSession {
public:
    static EmulationSession& GetInstance();
    Core::System& System();
    const Core::System& System() const;
    InputCommon::InputSubsystem& GetInputSubsystem();
    bool IsRunning() const;
    static void OnEmulationStarted();
};
