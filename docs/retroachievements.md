# RetroAchievements Integration Architecture

## Overview

Omnidroid integrates **RetroAchievements (RA)** using `RetroAchievements/rcheevos` (`v12.5.0`) isolated inside a standalone, pure-C shared library (`libomnidroid_ra.so`) hosted in **`omnidroid-cores`**. The main Android application loads and communicates with `libomnidroid_ra.so` dynamically at runtime via a thin JNI bridge (`:omnidroid-ra`), following the exact same distribution layout as emulation cores.

## Repository Boundaries

| Component | Repository | Role |
|---|---|---|
| `modules/omni_ra` | `omnidroid-cores` | Compiles `rcheevos` `v12.5.0` as `libomnidroid_ra.so` exporting pure-C ABI `1.0` (`omni_ra_*`), staged under `modules/omni_ra/src/main/jniLibs/<abi>/`. |
| Native lifecycle hooks | `omni-libretrodroid` | Captures `RETRO_ENVIRONMENT_SET_MEMORY_MAPS` and invokes optional C function pointers (`on_after_frame`, `on_after_reset`, `on_memory_map_changed`, `on_before_unload`). |
| `:omnidroid-chd` | `Omnidroid` | Exports C symbols (`omnichd_cd_open_track_fd`, `omnichd_cd_open_track_path`, `omnichd_cd_read_sector`, `omnichd_cd_close_track`, `omnichd_cd_first_track_sector`) for direct `.chd` hashing without copying. |
| `:omnidroid-ra` | `Omnidroid` | App-owned JNI bridge (`ra_native_bridge.cpp` + `NativeRetroAchievementsEngine`) performing `dlopen`/`dlsym`, `RTLD_NOLOAD` resolution of LibretroDroid and `omnichd`, zero-JNI per-frame ticking on the emulation thread, and OkHttp/SAF bridges. |
| `retrograde-app-shared` | `Omnidroid` | Platform-independent models, `HardcorePolicy`, `RaCoreCatalog`, `RaModuleManager`, `RaModuleStore`, `RaCredentialStore`, `RaSaveStateProgressCodec`, `RaGameCache` / `RaGameLink` / `RaUnlock` (Room v24), `RaUnlockLedger` and `RaUnlockMerge`. |
| `omnidroid-app` | `Omnidroid` | Hilt wiring, `RetroAchievementsCoordinator`, `RaModuleUpdateWork` (unmetered background fetch), Settings -> RetroAchievements, in-game overlays (`RaOverlayHost`), `GameMenuAchievementsScreen`, `GameDetailsScreen` tab, and Hardcore enforcement. |

## Distribution (`free`, `play`, `bundle`)

- **GitHub (`freeDynamic`, `BuildConfig.GITHUB_UPDATES = true`)**:
  - `RaModuleManager` downloads `libomnidroid_ra.so` directly from `https://raw.githubusercontent.com/Ahmed-Abousaif/OmnidroidCores/<CORES_VERSION>/modules/omni_ra/src/main/jniLibs/<abi>/libomnidroid_ra.so`, matching `GithubCoreDownloader` used by normal console cores.
  - `RaModuleStore` validates non-empty ELF magic (`\x7fELF`), stages atomically into `files/modules/omni_ra/<CORES_VERSION>/libomnidroid_ra.so`, and prunes old versions when `GameProcessLock.isHeldByAnotherProcess(context)` is false.
- **Bundled / Google Play (`freeBundle`, `playBundle`, `playDynamic`)**:
  - `:bundled-cores` includes `modules/omni_ra/src/main/jniLibs` for `bundle` variants, and `play` includes `modules/omni_ra/src/main/jniLibs` directly in `sourceSets.getByName("play").jniLibs`.
  - Remote GitHub binary downloads remain disabled on `play` (`BuildConfig.GITHUB_UPDATES = false`).
- **Unavailable Fallback**:
  - When `libomnidroid_ra.so` is absent or fails to load, `RetroAchievementsEngine` stays unloaded cleanly without failing game launches, and `HardcorePolicy.isHardcoreActive` remains `false`.

## Multi-Process Architecture & Credential Storage

Omnidroid runs `GameActivity`, `GameService`, and `GameMenuActivity` in `android:process=":game"`, separate from the main UI process:
- **Credentials (`RaCredentialStore`)**: Passwords are used once via `loginWithPassword` and **never persisted**. Resulting `{username, token}` pairs are encrypted via Android Keystore **AES-256-GCM** (`omnidroid_ra_token_aes_v1`) and stored in Harmony multi-process `SharedPreferences` so both processes share session state safely.
- **Game Cache and unlocks (Room v24)**: see [Achievement Cache and Offline Unlocks](#achievement-cache-and-offline-unlocks). Written from `:game`, read by `GameDetailsScreen` and the Profile tab in the main process, so RA data shows offline.

## Hardcore Mode Rules

Hardcore Mode defaults to **`true`** (`pref_key_ra_hardcore`) when RetroAchievements is enabled:
- **Auto-Save on Launch**: Skipped with a user toast notice when Hardcore is active (`HardcoreBlockReason.LOAD_AUTO_SAVE_ON_LAUNCH`), while battery/SRAM saves (`saveRAMState`) still load normally.
- **Save States**: Saving states remains allowed; **loading** save states (manual slots, quick-load hotkeys, autosave manual load, `GameMenuStatesScreen` load mode, `LibretroBackendSession.loadState`) is blocked.
- **Rewind / Slow-Motion / Cheats / Disallowed Core Options**: Blocked via `HardcorePolicy` across `BaseGameScreenViewModel`, `GameViewModelRetroGameView`, `GameViewModelSaves`, `LibretroBackendSession`, and `GameMenuCoreOptionsScreen`. Fast-Forward (`>= 1x`) remains allowed.
- **Pause Cooldown**: User-initiated pause/menu requests consult `rc_client_can_pause` (`HardcorePolicy.canPauseGame()`) and defer menu opening with a countdown notice during cooldowns. Android OS lifecycle `onPause`/`onStop` is never blocked.
- **Softcore State Progress**: In Softcore Mode (`!hardcorePolicy.isHardcoreActive`), `RaSaveStateProgressCodec` appends a versioned `"OMRA"` progress trailer after the serialized libretro state blob and strips it before `retro_unserialize` so cores checking exact state sizes remain compatible.
- **Excluded Backends**: Non-Libretro backends (`Switch` / `Eden`, `PS3` / `ARMSX3`) are excluded via `RaCoreCatalog`.

## Content Hashing & Optical Discs

`RaContentResolverDelegate` supports:
- Standard extracted/local files (`RomFiles.Standard`, including `.7z` and `.zip` cache extractions).
- Scoped Storage / SAF virtual FDs (`RomFiles.Virtual`, opening independent `ParcelFileDescriptor`s via `ContentResolver` without consuming LibretroDroid's own FDs).
- `.chd` disc images streamed sector-by-sector directly through `omnichd_cd_*`.
- `.cue`/`.bin`/`.iso`/`.m3u` multi-file and multi-disc games resolved against `DataFileDao` entries and `.m3u` playlists, triggering `identifyAndChangeMedia` on disc swaps.

`RaGameLoader` loads the achievements after the first frame, because rcheevos turns off achievements whose memory it can't read while loading. Network failures are retried on a delay, then each time the connection returns. The result is shown on the in-game Achievements page.

## Achievement Cache and Offline Unlocks

Unlocks used to be forgotten in four ways: the cache had `ON DELETE CASCADE` to `games` (rescans with an unreachable folder, deleting a system and re-matching all deleted it), the database fell back to destructive migration on any missing migration, every write replaced the cached row with whatever the engine had (an offline or partial load wrote zeros), and unlocks earned while disconnected only lived in rcheevos' in-memory retry queue. Since Room v24:

- **`ra_game_cache`** is keyed by `(username, raGameId)` with no foreign key. `username` is the lower-case RA account; rows migrated from v23 have `''` and count for every account until that account writes its own row. Data is kept on logout.
- **`ra_game_links`** maps a library file (`gameFileUri`, plus the last `gameId` as a fallback) to its RA game, so a game row that is deleted and re-added finds its achievements again.
- **`ra_unlocks`** holds one row per `(username, achievementId, hardcore)`: `raGameId`, `gameHash`, `unlockedAt` (Unix seconds), `submitted`, `savedAsCasual`, `casualNoticeShown`, `attempts`, `lastError`.
- **Migration 23 -> 24** (`Migrations.VERSION_23_24`) copies existing cache rows and their links. The app uses `fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)`: only a downgrade may rebuild the database; a missing upgrade migration fails instead of wiping the library. `RetrogradeDatabase.MIGRATIONS` lists every migration, and `RetrogradeDatabaseMigrationTest` upgrades a database created from schema 8 through all of them. Room schemas are exported to `retrograde-app-shared/schemas/` again (KSP `room.schemaLocation`).

`RetroAchievementsCoordinator` owns a `RaUnlockLedger` that:

1. **Records** every `AchievementTriggered` (core achievements only, not in spectator mode) as a pending `ra_unlocks` row before rcheevos submits it.
2. **Marks it submitted** when the server accepts it. The host HTTP bridge (`NativeRetroAchievementsBridge.onNativeHttpRequest`) recognises `r=awardachievement` requests and their answers (`RaAwardRequests`; `Success: true` or "User already has ..." count as accepted) and publishes them on `RetroAchievementsEngine.awardResults`. A fresh game load whose server state already shows the unlock also settles the row.
3. **Merges** instead of replacing (`RaUnlockMerge`): unlocked flags are OR-ed and never cleared, the earliest unlock time wins, and an empty achievement list or missing summary is "no new information".
4. **Resubmits** pending rows from earlier sessions on login and game load (rows from the current process are left to rcheevos' own retry). Delayed unlocks are **never submitted as Hardcore**: they go through `RetroAchievementsEngine.submitDelayedUnlock`, which always sends Casual. A Hardcore unlock settled that way is flagged `savedAsCasual`, and the next game load shows "Earned offline, saved as Casual" once. After `RaUnlockDao.MAX_ATTEMPTS` definite rejections a row stays local only; network failures don't count.

Game Details, the in-game Achievements list and the Profile tab lay `ra_unlocks` over the cache and mark unsubmitted ones "Waiting to sync".

**Native requirement.** Resubmission needs ABI 1.1's optional `omni_ra_begin_award_achievement` (declared in `omni_ra_abi.h`, resolved with `dlsym`), which builds rcheevos' award request with `seconds_since_unlock` and sends it through `host.http_request`. OmnidroidCores' `libomnidroid_ra.so` 1.1.0 exports it. Older modules keep unlocks pending and visible locally; nothing is lost, and they are sent once a 1.1 module is installed (Settings > RetroAchievements > check for module updates on existing installs).

## Remaining Production TODO

- **RetroAchievements User-Agent Whitelisting**: Production User-Agent strings follow `Omnidroid/<appVersion> (Android) omnidroid_ra/<moduleVersion> rcheevos/<rcheevosVersion>` (with `; <core>` inside the platform clause during gameplay). Coordinate official client identification/User-Agent approval with RetroAchievements before public release.
