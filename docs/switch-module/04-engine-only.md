# Switch on the shared engine-only host (PR 2)

Eden now runs like PS3 and PS Vita: one library (`libomnidroid-eden.so`) holds
Eden's emulation libraries, Omnidroid's native host and its JNI adapter, on the
shared contract in `modules/host`. The Kotlin `org.yuzu.yuzu_emu` stubs, the SDL
Java bridge and Eden's Android application host (`src/android/app/src/main/jni`)
are no longer part of Omnidroid.

## What Eden's Android build needed from Java

Besides its app layer, four files in Eden's core libraries call Java:

| Eden source | Java use | Engine-only replacement |
| --- | --- | --- |
| `common/android/id_cache.cpp` | `JNI_OnLoad`; looks up ~80 `org/yuzu/...` classes and methods | Generated at build time from `id_cache.h`: every getter returns null; `GetEnvForThread` attaches to the host's JavaVM |
| `common/fs/fs_android.cpp` | `content://` access through `NativeLibrary` static methods | Host storage callbacks (`open_file`, `stat_file`); parent/filename computed from the document URI |
| `input_common/drivers/android.cpp` | Physical controllers as `YuzuInputDevice` objects; vibration | Same class without Java: button/axis/motion logic kept, vibration sent to the host `rumble` callback (player 1 always has `engine:android` as its output device) |
| `frontend_common/firmware_manager.cpp` | Java copy in `InstallKeys` | Not called: Omnidroid imports keys itself. Links against the generated `id_cache` stubs |

`common/android/android_common.cpp` (JNI string helpers) and Eden's
`android_config`/`android_settings` (plain C++) are compiled unchanged.

No Eden file is patched. `modules/switch/engine/stage_project.py` links the
pinned tree into a build directory, drops `add_subdirectory(android/...)` from
`src/CMakeLists.txt`, and adds `omnidroid-engine`, whose CMake removes the four
sources above from Eden's targets and adds the replacements.

## Host (`modules/switch/engine`)

Modeled on Eden's `EmulationSession` (`native.cpp`):

- `initialize`: Eden paths under `files/switch`, logging, `Core::System`, input
  subsystem, `AndroidConfig`, FFmpeg's JavaVM for MediaCodec, cubeb audio.
- `boot(path)`: GPU driver through AdrenoTools (hook libraries ship next to the
  engine, as today), `EmuWindow` over the `ANativeWindow`, software keyboard
  applet, manual content provider for updates/DLC, `System::Load`, run loop on a
  host thread, sub-program relaunch, disk shader cache loading.
- `input`: the normalized pad drives `VirtualGamepad` (the overlay path Eden
  already uses); `touch` drives the touch screen; `sensor` drives motion.
- `setting(key, value)`: Eden's `Settings::values.linkage.by_key` with
  `LoadString`, plus `host.*` keys (docked mode, controller style, GPU driver,
  content files).
- `probe(path, icon)`: title, program ID, version and icon (library scan).
- `install`: firmware NCA archives and `prod.keys`/`title.keys` reload.
- Keyboard: `SoftwareKeyboardApplet` on the shared `KEYBOARD` guest dialog.

## Kotlin

`EdenNative` (JNI adapter) and `SwitchHostCallbacks` replace `NativeLibrary`,
`NativeInput`, `NativeConfig`, `GameMetadata`, `FileUtil` and `SoftwareKeyboard`.
`EdenBridge` keeps its public functions so `SwitchBackendSession`, the overlay,
icon extraction and save sync are unchanged apart from their calls.
