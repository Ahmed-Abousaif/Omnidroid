# PS Vita module and shared native host design

**Status:** In progress on `feat/vita-engine-host` (PR 1: shared contract + Vita).
PR 2 moves Switch, then PS3, onto the same contract.

## 1. Goal

Add PlayStation Vita emulation with Vita3K-Plus, built the way PS3 is built:
the emulator engine only, driven by an Omnidroid-owned native host, with no
upstream Android application, SDL activity, Java callback package or frontend UI.
The same host contract is then used for Switch (Eden) and PS3 (ARMSX3), so every
standalone console backend has one shape on both sides of JNI.

## 2. Source and updates

| Item | Value |
| --- | --- |
| Submodule | `modules/vita/upstream/vita3k-plus` |
| Remote (`origin`) | `https://github.com/Ahmed-Abousaif/Vita3K-Plus` (fork) |
| Upstream remote | `https://github.com/nckstwrt/Vita3K-Plus`, branch `all-enhancements` |
| Initial pin | `5581fb1151451fbedc64265d01742483908b87b4` (2026-11-06) |
| Update | `scripts/vita-update-upstream.{ps1,sh}` fast-forwards the fork's `all-enhancements` to upstream, pushes it and moves the pin |

The checkout stays pristine. Changes the engine needs are applied to a staged
copy at build time (section 5), never to the submodule.

## 3. Shared native host contract

`modules/host/include/omnidroid_host.h` defines the C contract every engine
implements. Nothing from the JVM, the C++ standard library or any upstream UI
crosses it. Strings are UTF-8, callbacks copy their arguments, file descriptors
stay owned by the caller.

- **Results:** `OMNI_HOST_OK`, `INVALID_ARGUMENT`, `BUSY`, `NOT_FOUND`,
  `INCOMPATIBLE`, `FAILED` (identical values to PS3's current enum).
- **Callbacks (`omni_host_callbacks`):** `log`, `progress`, `installation_finished`,
  `property` (key/value facts such as firmware version), `dialog` (guest-system
  dialogs as JSON: message, keyboard, save data, update, close), `rumble`, and the
  optional virtual-storage provider (`stat_file`, `list_directory`, `open_file`,
  `create_directory`, `remove_file`, `rename_file`) used for SAF trees.
- **API (`omni_host_api`):** `initialize`, `boot`, `state`, `pause`, `resume`,
  `stop`, `surface`, `display_rate`, `input` (normalized pad), `touch`, `sensor`,
  `setting`, `settings`, `probe`, `install`, `dialog_result`, plus optional
  `save_slot` / `load_slot` (null when the engine has no snapshots) and an
  `extension` pointer for engine-specific calls (PS3 performance stats).
- **Input is normalized once.** `omni_host_pad` carries a button bitmask in
  `NormalizedKey` order, two sticks and two analog triggers. Each engine maps it
  to its console; the Kotlin side no longer packs console-specific bytes.
- **ABI check:** `omni_<engine>_get_api(version)` returns null on mismatch; the
  JNI adapter checks `size`, `version` and `profile == "omnidroid-engine-only"`.

Shared C++ pieces in `modules/host/common/`:

- `api_boundary.h`: the `noexcept` wrapper that turns exceptions into
  `OMNI_HOST_FAILED` and a log line (today in `modules/ps3/engine/api.cpp`).
- `host_requests.h`: guest-dialog token queue (today PS3-only).
- `jni_host.{h,cpp}`: JVM attach, UTF-8/UTF-16 conversion, callback method lookup
  against one Kotlin `NativeHostCallbacks` class, storage class lookup.

Shared Kotlin pieces in `com.omnidroid.app.shared.nativehost` (PR 1):

- `NativeHostEvents`: receives one engine's callbacks (installs, properties,
  dialogs, rumble). Each engine keeps a tiny `@Keep` object with the static JNI
  entry points that forwards to it (`VitaHostCallbacks`).
- `GuestDialogs` / `GuestDialogHost`: the guest dialog UI moved out of
  `Ps3GuestDialogs`, which is now a thin wrapper with the same API.
- `NativePad`: normalized key/axis state in `omni_host_pad` form.

PR 2 adds `NativeSurfaceSession`, a base `BackendSession` owning the
`SurfaceView`, display-rate listener, pause/resume and PixelCopy screenshots,
once Switch and PS3 sessions move onto it.

Each engine ships one library that holds the engine, its host and its JNI adapter,
and exports only `Java_com_omnidroid_app_shared_<engine>_*Native_*`.

## 4. Vita engine host

Vita3K already separates the session from its frontend:
`app::AppSessionController` (begin launch, renderer, runtime, run, pause, stop)
and `renderer::FrameHost` (display handle, drawable size). The Omnidroid host
(`modules/vita/engine/`) replaces `vita3k/android/jni/*` and `main_android.cpp`:

| Concern | Upstream Android | Omnidroid host |
| --- | --- | --- |
| Init | `NativeLib.init` + SDL | `initialize(data, cache)`: `Root` paths under `files/vita`, `config::init_config`, `app::init`, `init_libraries`, apps list, users |
| Window | `SDL_Window` + `SDL_Vulkan_CreateSurface` | `ANativeWindow` from the `SurfaceView`; `vkCreateAndroidSurfaceKHR` |
| Main loop | `SDL_main` event loop | Host session thread; no event loop. Input arrives through the API |
| Pads | SDL gamepads + virtual joystick | `input()` writes host pad state read by `ctrl` |
| Touch | SDL finger events | `touch()`: front and rear panels, normalized coordinates |
| Motion | SDL sensors | `sensor()`: accelerometer and gyroscope from Android sensors |
| Audio out | SDL3 or cubeb | cubeb (AAudio) only |
| Microphone, camera | SDL | Silent input and no camera (first version) |
| Power | `SDL_GetPowerInfo` | Battery level/charging via a host property |
| Threads | `SDL_CreateThread` | `std::thread` |
| Keyboard | Java `VitaTextEdit` | Host `KEYBOARD` dialog, reply fed to the IME as committed text |
| Guest dialogs | Vita3K overlay (in-frame) | Unchanged: Vita3K draws them in the game frame |
| Pause menu | Vita3K pause overlay + Java menu | Omnidroid menu only; Vita3K pause overlay disabled |
| GPU drivers | `libadrenotools` via SDL JNI env | `libadrenotools` with paths passed from the host (driver picker later) |

### Content

Vita games are installed, not booted from a disc image. The library treats these
as Vita entries:

- `.vpk` and `.zip` archives (homebrew, NoNpDrm dumps), installed with
  `install_archive` on first launch.
- Dumped folders containing `sce_sys/param.sfo` (`install_contents`).
- `.pkg` packages need a zRIF or `work.bin`; installed from the Vita settings
  page, after which they appear as installed titles.

`probe` reads `param.sfo` (title, title ID, icon) from any of these without
installing. Installed titles live in `files/vita/vita/ux0/app/<TITLEID>`;
launch boots by title ID. Native saves (`ux0/user/00/savedata/<TITLEID>`) use the
same archive/cloud path as PS3 saves (`vita-<TITLEID>.srm`).

### System files

`PSVUPDAT.PUP` (required) and `PSP2UPDAT.PUP` font package (recommended) via
the requirement screen, using `install_firmware` with progress callbacks.

### Settings

Curated in Omnidroid's settings screens: resolution scale, anisotropic filtering,
texture filter, shader cache, accurate thread scheduling (Vita3K-Plus default on),
memory mapping mode, V-Sync, FPS hack. Settings are written through
`setting("section.key", json)` into Vita3K's `Config` before boot.

### Snapshots

Vita3K has no save states. `save_slot`/`load_slot` are null, and the descriptor
reports `supportsSaveStates = false`.

## 5. Build

- `modules/vita/engine/stage_project.py` copies the pinned tree into the build
  directory, applies `modules/vita/patches/*.patch` (each small, named for what it
  replaces: SDL threads, Vulkan surface, host pad source, power, toast, driver JNI,
  pause overlay), and adds `modules/vita/engine` as the `vita3k/omnidroid-engine`
  target in place of the upstream `vita3k` Android library.
- `omnidroid-cores/build_vita3k.py` configures with NDK 29 / API 33 / arm64-v8a,
  builds `libomnidroid-vita3k.so`, runs the shared `modules/host/tools/verify_boundary.py` (no
  `android/jni` sources, no `Java_org_vita3k_*` symbols, no `SDL_main`, only
  Omnidroid exports), strips and stages it into `omnidroid_core_vita3k` with a
  provenance file `vita3k-build.json`.
- Local builds use the shared engine builder in `modules/host/docker` with the
  persistent `omnidroid-engine-build` volume, like PS3 and Switch. CI uses
  `.github/workflows/vita-native.yml`.

## 6. App integration

New identifiers: `SystemID.PSVITA`, `MetaSystemID.PSVITA`, `CoreID.VITA3K`,
`BackendID.VITA`. Registration mirrors PS3 at each point it is wired today:
`GameSystem`, `DetectionRules`, `FolderHints`, `SystemDetector`, `SliceCatalog`,
`OmnidroidApplication`, `RequirementImporter`, `SaveConsoleFolders`,
`SavesManager`, `GameCloudSyncPreferences`, touch layout, core download/checksums,
`settings.gradle.kts`, `omnidroid-app/build.gradle.kts` and the cores updater.
The touch controller is a Vita layout (PS face buttons, two sticks, L/R, Start,
Select) with the screen itself as the front touch panel.

## 7. Switch migration (PR 2)

Replace Eden's Android JNI host (`src/android/app/src/main/jni`) and the Kotlin
`org.yuzu.yuzu_emu` stubs with `modules/switch/engine`, an Eden host on the shared
contract: `Core::System` lifecycle, an `EmuWindow` over `ANativeWindow`,
`InputCommon` fed from `input()`/`touch()`/`sensor()`, software keyboard through
the `KEYBOARD` host dialog, firmware/keys through `install`, and the existing
AdrenoTools hooks. `EdenBridge`, `SwitchBackendSession` and the overlay keep their
public behaviour. PS3 then adopts the shared header and Kotlin pieces; its C ABI
values do not change.

## 8. Validation

- Python: stage/patch application, boundary audit, build provenance.
- Native: host API boundary and dialog-queue tests (as PS3).
- Android unit: Vita content detection, pad mapping, settings mapping, save archive.
- Device (Galaxy S24 Ultra or the user's phone): firmware install, `.vpk`
  install, boot to gameplay, touch/rear touch, keyboard dialog, pause/resume,
  native save backup/restore, clean shutdown.
