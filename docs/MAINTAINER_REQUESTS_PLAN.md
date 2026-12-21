# Maintainer requests: implementation plan

Task list for the six items added to **Up next** in [ROADMAP.md](../ROADMAP.md) on 2026-12-21. Each section starts with what the code does today, then lists the work in order. Tick a box when it lands.

Suggested order, smallest and most certain first: 1, 5, 6, 2, 4, 3. Each item gets its own branch and PR (no Claude attribution lines in commits or PRs). When an item lands, tick it in ROADMAP.md and add a line under **Completed > v4.0.0**.

---

## 1. DS/3DS layout switcher: both screens <-> top only

**Today.** `ScreenLayoutCycle` cycles through four states: dual -> dual swapped -> top only -> bottom only -> dual. It's used by the on-screen layout button and the gamepad shortcut through `TouchScreenLayoutController.cycle()`. melonDS DS stores one value (`melonds_screen_layout1`). Citra/Azahar store a layout plus a swap value (`citra_layout_option`, `citra_swap_screen`). Bottom-only is Citra `Single Screen Only` + swap `Bottom`.

- [ ] `ScreenLayoutCycle.nextMelonDsDs`: `top` -> unswapped dual for the current orientation, anything else -> `top`.
- [ ] `ScreenLayoutCycle.nextCitra`: `Single Screen Only` -> dual + swap `Top`, anything else -> `Single Screen Only` + swap `Top`.
- [ ] Migrate states the cycle no longer produces. On game start and in `onOrientationChangedMelonDsDs`/the Citra equivalent, change `bottom`, `bottom-top`, `right-left` and Citra single + swap `Bottom` to unswapped dual. First check that the orientation hook runs at game start; if it doesn't, call it from wherever the layout variables are first applied.
- [ ] Leave the raw core options (in-game core settings) alone, so anyone who wants bottom-only or swapped can still pick it there. Only the switcher is simplified.
- [ ] Check `getAspectRatio`, `isSingleScreen` and `getTouchScreenRegion` still give dual -> full touch region and top only -> no touch region. Then remove the now-unused swapped/bottom branches only where they can't be reached from core options.
- [ ] Check the second-display path (`ConsoleScreenLayout`, `SecondaryDisplayGame`) still forces top-only on the main display and isn't affected by the cycle.
- [ ] Update the KDoc on `ScreenLayoutCycle` and `TouchScreenLayoutController.cycle`, and any shortcut/help strings that describe four layouts.
- [ ] Tests: rewrite `ScreenLayoutCycleTest` for the two-state cycle in both orientations, plus migration of each legacy value.
- [ ] Verify on device: melonDS DS and Azahar, portrait and landscape, on-screen button and gamepad shortcut, rotating while in each state.

---

## 2. FPS and CPU temperature overlay (top left)

**Today.** On-screen shortcuts are the `OnScreenShortcut` enum in `GameShortcutBar.kt`, one boolean pref each (`pref_key_pin_*`), toggled from `GameMenuHomeScreen` and drawn at `Alignment.TopEnd` in `MobileGameScreen`. FPS already exists for the second-screen **Metrics** view: `SecondaryDisplayGame.collectMetrics` turns on LibretroDroid profiling and reads `LibretroDroid.getProfilingStats()` once a second (index 4 = fps), but only for GL/Vulkan libretro views. The PS3 backend has its own `Ps3PerformanceStats`. Nothing in the app reads temperature. The bundled ARMSX3 UI (`modules/ps3/.../Thermals.kt`) shows one approach: scan `/sys/class/thermal/thermal_zone*`.

- [ ] Add a `PerformanceCounter` enum (`FPS`, `CPU_TEMP`) with prefs `pref_key_show_fps` and `pref_key_show_cpu_temp` (off by default), modelled on `OnScreenShortcut`.
- [ ] Add a **Performance overlay** group to the game menu next to **On-screen shortcuts**, with the same switch style. Disable the CPU temperature switch, with a short reason, when the device has no readable sensor.
- [ ] Move the sampling out of `SecondaryDisplayGame.collectMetrics` into a shared `GameMetricsSampler`. It should reference-count turning profiling on and off, so the overlay and the Metrics screen can both use it without stepping on each other's `profilingWasEnabled`.
- [ ] Add an FPS source for non-libretro backends through the backend session (for example `fun currentFps(): Double?`). PS3 reads it from `Ps3PerformanceStats`; check what Vita, Switch, Cemu and ARMSX2 can report. Hide the counter when a backend returns `null`.
- [ ] Measure what LibretroDroid profiling costs (frame time with it on vs off on a heavy core). If it matters, add a cheap present-count path for FPS only.
- [ ] Add `CpuTemperatureReader`. Read each zone's `type` once and pick CPU-like zones (`cpu*`, `cpuss*`, `tsens*`, `mtktscpu`, `soc_thermal`, `cpu-*-*`). Read `temp`, convert millidegrees, use the hottest, and poll every 2 s on IO only while the counter is on. If SELinux or missing zones leave nothing readable, fall back to battery temperature (`ACTION_BATTERY_CHANGED`, tenths of a degree), labelled clearly as battery (e.g. `BAT 38 °C`) so it isn't mistaken for CPU. The menu says which one the device shows. Hide the counter only if neither can be read.
- [ ] Add a `PerformanceOverlay` composable: a small translucent pill like the shortcut bar showing e.g. `60 FPS · 52 °C`. Pin it with `AbsoluteAlignment.TopLeft` so it stays left in Arabic/Hebrew, since the game screen keeps its sides. Use the same cutout insets as the shortcut bar. It takes no pointer input and shows even when touch controls are hidden.
- [ ] Check it doesn't collide with `LegacyInputPanel` (TopCenter), `RaOverlayHost` banners or the game screen editor.
- [ ] Strings in English plus the six translations (ar, es, fr, in, pt-BR, ru).
- [ ] Tests: pref/enum mapping, thermal zone selection and unit conversion against fake sysfs trees, sampler reference counting.
- [ ] Verify on device: a libretro GL game, a Vulkan game, PS3, overlay plus pinned shortcuts together, landscape and portrait, RTL.

---

## 3. Nintendo 3DS `.cia` support

**Today.** `.cia` is listed in the 3DS `supportedExtensions` but not in `uniqueExtensions`, and `DetectionRules` has no case for it, so CIA files never get into the library. The bundled Azahar libretro core only accepts `3ds|3dsx|app|axf|bcci|bcxi|cci|cxi|elf|z3dsx|zcci|zcxi`. The binary contains `InstallCIA`, but libretro doesn't expose it. It also blocks encrypted CIA installs.

Approach: treat a CIA as a container. The game's main content (content index 0) is an NCCH/CXI, which the core can already boot. Updates and DLC are installed into the core's emulated SD card.

- [ ] Check the Citra core's accepted extensions too, and decide whether CIA is Azahar-only.
- [ ] Add a CIA parser in `retrograde-app-shared`: header (0x2020), certificate chain, ticket, TMD and content offsets with 64-byte alignment. Read the title ID, content chunks (id, index, type, size) and the content-0 NCCH header (product code for the serial and title metadata).
- [ ] Detect encrypted CIAs (TMD content type flag `0x1`) and reject them with a clear message, such as "This CIA is encrypted. Decrypt it first.", instead of failing at boot.
- [ ] Detection: add `cia` to `DetectionRules` and `archiveExtensions`, and to `uniqueExtensions`. Titles with high ID `00040000` become library games, with the serial taken from the NCCH so covers and metadata match. `0004000E` (update) and `0004008C` (DLC) are not shown as games and are listed as installable add-ons.
- [ ] Launch: give the core content 0 without copying it. The Azahar config has `supportsLibretroVFS = true`, so add a VFS/`RomFiles` view of a byte range of the CIA. Fall back to extracting into the existing archive extraction cache, with a free-space check.
- [ ] Updates/DLC: confirm from the Azahar source the SD title layout the core reads (`sdmc/Nintendo 3DS/<id0>/<id1>/title/<high>/<low>/content/` with the `.tmd` and `.app` files, plus any `.cmd`/ticket it needs). Then write a Kotlin installer in the app that copies the decrypted contents there (decided: app-side install, no custom core). Show installed updates/DLC on the game's details page. Only if the core can't load them without its own install step, come back with findings before considering a custom core build.
- [ ] RetroAchievements: check whether rcheevos' 3DS hash and `RaContentResolverDelegate` handle a CIA, or need to be pointed at the content-0 range.
- [ ] Saves: confirm they're keyed by title ID, so a game played as `.cci` and later as `.cia` shares saves.
- [ ] Tests: parser fixtures (synthetic CIA headers for game, update, DLC and encrypted), detection rules, range VFS reads.
- [ ] Update the README console table and the 3DS file types it lists.
- [ ] Verify on device: boot a decrypted game CIA, install an update CIA and confirm the version changes in game, confirm DLC is picked up, confirm an encrypted CIA gets the clear message.

---

## 4. Game Boy Color tilt games (Kirby Tilt 'n' Tumble, Command Master, ...)

**Today.** GBC has only one core, Gambatte, which as far as I know doesn't emulate the MBC7 tilt cartridge (confirm this). The bundled mGBA core accepts `gba|gb|gbc|sgb` and contains MBC7 code. `GameViewModelRetroGameView` only turns on `LibretroDroidBridge.enableMotionSensors` when `coreID == CoreID.MGBA`, which is how GBA motion works. Core choice is per system (`CoresSelection.getCoreConfigForSystem`, called from `GameLauncher`); there is no per-game override.

- [ ] Confirm two things: Gambatte has no MBC7 support, and mGBA's libretro build reads `RETRO_SENSOR_ACCELEROMETER_*` for GB MBC7 carts (not just GBA). Check the axes and neutral position against `motionsensors.cpp`.
- [ ] Add an mGBA `SystemCoreConfig` to `SystemID.GBC`, after Gambatte so Gambatte stays the default.
- [ ] Add a per-game core override. Add `CoreOverrides.forGame(game, system)` and call it in `GameLauncher` before `getCoreConfigForSystem`. Use it to send MBC7 cartridges (header byte `0x147 == 0x22`) to mGBA. Read the header through the existing ROM access (including zip/7z), and cache the result per game so it isn't read on every launch. A known-serial list for the handful of MBC7 games can back it up.
- [ ] Make sure mGBA is installed or downloaded when GBC is set up, not only GBA (`ConsoleManager` installs the selected core only), and that the core download check covers the override.
- [ ] Show the motion controls note or tilt calibration (the same one GBA uses) in the game menu for these games. Add a **Recenter tilt** action if GBA doesn't already have one.
- [ ] Controller users and devices without an accelerometer: optionally feed the right stick into the sensor values in `motionsensors.cpp` when no sensor is present.
- [ ] Saves: check the MBC7 EEPROM save is written and loaded by mGBA under the same `.srm` name the library expects.
- [ ] Tests: header detection, override selection, launcher picks mGBA for MBC7 and Gambatte otherwise.
- [ ] Verify on device: Kirby Tilt 'n' Tumble and Command Master both respond to tilt, in portrait and landscape. A normal GBC game still uses Gambatte.

---

## 5. RetroAchievements unlocks are forgotten

**Today.** Unlocks shown outside a running game come from the `ra_game_cache` Room table (`RaGameCache`). It's written whole by `RetroAchievementsCoordinator.persistGameCache` on game load, disc change and each unlock event. Likely ways it loses data:

1. `ra_game_cache.gameId` has a **foreign key to `games` with `onDelete = CASCADE`**. Every path that deletes game rows wipes the achievements: `deleteUnavailable` after a rescan where files were briefly unreachable (SD card, lost folder permission), `deleteBySystemIds`, `deleteAutomaticMatch` and re-matching. The game then comes back with a new id.
2. The database uses **`fallbackToDestructiveMigration()`**, so a missing migration on an app update wipes everything, library included.
3. `persistGameCache` **replaces** the row with whatever the engine has now. A load with partial or empty data (offline, server error, `activeSummary == null` -> zeros) overwrites good data.
4. **Unlocks earned offline aren't saved.** The native engine only retries in memory. If the game process ends before the server accepts an unlock, it's lost on the server too.

- [ ] Reproduce first. Test each cause on a debug build (rescan with the folder unmounted, re-match, offline play then restart, app update across a schema bump) and confirm which actually lose data. Ask the maintainer which situation they saw.
- [ ] Keep the cache independent of the game rows. Key RA data by RA game id/hash (or drop the FK and look up games by hash), so deleting and re-adding a game keeps its achievements. Room migration 23 -> 24 with an explicit `Migration` that copies existing rows.
- [ ] Add an `ra_unlocks` table: `(username, achievementId, hardcore)` -> `raGameId`, `unlockedAt`, `submitted`. Record every `AchievementTriggered` before submitting it, and mark it `submitted` when the server accepts it.
- [ ] Merge instead of replacing. When persisting or loading, combine server state with local unlocks: never un-unlock, and keep the earliest unlock time. Treat an empty or failed summary as "no new information", not zero.
- [ ] Resubmit pending unlocks: on login and game load, send unsubmitted unlocks through `omni_ra`, exposing rcheevos' award request with its seconds-since-unlock field if the bridge doesn't already. Delayed unlocks are never submitted as Hardcore (decided). A Hardcore unlock that missed the server is sent as Casual. Tell the player once ("Earned offline, saved as Casual") so the change isn't silent.
- [ ] Show local and pending unlocks in Game Details, the in-game Achievements list and the Profile tab, with a small "waiting to sync" mark.
- [ ] Replace `fallbackToDestructiveMigration()` with `fallbackToDestructiveMigrationOnDowngrade()` and add a migration test that runs every version up to 24, so an update can never wipe the library or achievements.
- [ ] Scope by account: keep data per RA username, and don't delete it on logout.
- [ ] Look at the existing "Achievements don't load in some games" bug at the same time, in case they share a cause, but track it separately.
- [ ] Tests: DAO merge rules, cascade removal (achievements survive deleting and recreating a game), migration test, pending-queue resubmit with a fake engine.
- [ ] Update `docs/retroachievements.md` (cache section).

---

## 6. PS3 required files: how they're presented and added

**Today.** `Ps3BackendDescriptor.requirementsFor` lists three items:
- **PS3 System Firmware (.PUP)**: required, imported through `Armsx3Bridge.install` (kind 0), and checked by `dev_flash/vsh/module/vsh.self`.
- **Install Game, Update or DLC (.PKG)**: marked optional, `isFulfilled = { true }`, status "Select a .PKG file". Installed games are scanned from `ps3/config/dev_hdd0/game`.
- **Import Game License or Disc Key (.RAP/.KEY/.DKEY)**: marked optional, `isFulfilled = { true }`. It combines two different things: `.rap` licenses for digital PSN games, copied to `dev_hdd0/home/00000001/exdata`, and `.dkey`/`.key` disc keys for encrypted ISOs, copied to `config/data/redump`.

Problems: the optional items always look done. Nothing says where firmware comes from, when a license or disc key is needed, or which one has been imported. Boot errors like `ps3_error_disc` ("Check its files and disc key") don't offer a way to add the key.

- [ ] Audit every place PS3 files come up and screenshot each one: the Add console flow, `MissingRequirementsDialog`, Settings > Emulation > BIOS & system files, the PS3 console page, the game error screen and the README. Write down what a first-time user sees and where they get stuck.
- [ ] Rewrite the requirement items and strings:
  - Firmware (required): say it's the official PS3 system update file `PS3UPDAT.PUP` from PlayStation's website. Show the installed version.
  - "Only if a game needs it" group, three separate items:
    - Game, update or DLC (`.pkg`): installed games appear in the library on their own.
    - Digital game license (`.rap`): needed for PSN games installed from a `.pkg`. Show how many are imported.
    - Disc key (`.dkey`/`.key`): needed for encrypted ISO disc images. Show how many are imported.
  - Drop the fake "fulfilled" state and use a neutral "Not needed for most games".
- [ ] Check on import:
  - `.rap` files must be named `<CONTENT_ID>.rap`. Warn if the name doesn't look like a content ID, since the emulator finds licenses by file name.
  - Check the disc key's size and format, and confirm how ARMSX3 matches a key to an ISO, so the import can rename it or tell the user how.
- [ ] Allow several files at once and ZIP import, like **Add BIOS files**.
- [ ] Ask for the missing file at launch:
  - An encrypted ISO with no matching key: "This disc image is encrypted. Add its disc key", with an **Add disc key** button on the error screen.
  - A PKG game whose license is missing: name the content ID it needs and offer **Add license**.
  - Map the native boot codes in `Armsx3Bridge.bootError` to these actions.
- [ ] Add a list of imported licenses and keys, with remove, under BIOS & system files.
- [ ] Add a "Setting up PS3" section to the README: requirements (Android 13+, ARM64 with the listed CPU features, Vulkan), firmware, the three game formats (folder, ISO, PKG) and what each needs.
- [ ] Check `requirement_install_content_title` isn't shared with Switch/Vita before changing it; if it is, give PS3 its own string.
- [ ] Strings in English plus the six translations.
- [ ] Verify on device: a fresh install goes from an empty PS3 console to a running game for a folder game, an ISO game and a PKG game with a RAP.

---

## Decisions (2026-12-21)

- Item 2: when CPU temperature can't be read, show battery temperature, clearly labelled.
- Item 3: install updates and DLC from the app, not through a custom Azahar core build.
- Item 5: delayed unlocks are never submitted as Hardcore.
