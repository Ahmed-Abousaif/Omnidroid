# Issue #191: remaining bugs and features

Task list for 13 open items from [#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191) in [ROADMAP.md](../ROADMAP.md), written 2026-12-22. Each section starts with what the code does today, then lists the work in order. Tick a box when it lands.

**Confirmed** means the fault is visible in the code. **Suspected** means it still needs a reproduction, and the first task is to get one.

## Status on 2026-12-22

The code for all 13 items is merged. This table is the current status; the unticked boxes below are the original plan and were not updated one by one.

| Item | PR | Checked on an Android 16 emulator | Still to check or do |
|---|---|---|---|
| 1 | [#215](https://github.com/Ahmed-Abousaif/Omnidroid/pull/215) | Yes | Favorites changed by hand during a real scan |
| 2 | [#213](https://github.com/Ahmed-Abousaif/Omnidroid/pull/213) | Yes | Real phones |
| 3 | [#214](https://github.com/Ahmed-Abousaif/Omnidroid/pull/214) | Yes | Real phones |
| 4 | - | Repeated frames only | Whether the trails are gone on a phone. The code is in [omni-libretrodroid#15](https://github.com/Ahmed-Abousaif/omni-libretrodroid/pull/15) |
| 5 | [#222](https://github.com/Ahmed-Abousaif/Omnidroid/pull/222) | Yes | A large real library |
| 6 | [#222](https://github.com/Ahmed-Abousaif/Omnidroid/pull/222) | Yes, with the app closed | Phones that restrict background work |
| 7 | [#216](https://github.com/Ahmed-Abousaif/Omnidroid/pull/216) | NES and PlayStation | Sega CD, FinalBurn Neo and slow phones. Nintendo 64 stays off; DS, PSP and Dreamcast were not investigated |
| 8 | [#216](https://github.com/Ahmed-Abousaif/Omnidroid/pull/216) | No | Both button positions on a screen |
| 9 | [#219](https://github.com/Ahmed-Abousaif/Omnidroid/pull/219) | Signed out only | The named games with a signed-in account. Needs the ROM hashes from the reporter |
| 10 | [#217](https://github.com/Ahmed-Abousaif/Omnidroid/pull/217) | 3 minutes of rapid presses | The cause of the reboot, and longer runs on a phone |
| 11 | [#220](https://github.com/Ahmed-Abousaif/Omnidroid/pull/220) | Yes | SD cards, USB drives, and a warning before deleting an arcade parent set that clones need. Missing tracks were fixed in [#224](https://github.com/Ahmed-Abousaif/Omnidroid/pull/224) |
| 12 | [#221](https://github.com/Ahmed-Abousaif/Omnidroid/pull/221) | Pictures of the styles | The settings screen |
| 13 | [#218](https://github.com/Ahmed-Abousaif/Omnidroid/pull/218) | Yes, with test pictures | Real DS, 3DS and Wii U games, and filters or the blurred background with a gap |

## Original plan

| Order | Item | Cause | Size |
|---|---|---|---|
| 1 | [Favorites not saved](#1-favorites-are-not-always-saved) | Confirmed | Small |
| 2 | [Cropped save state screenshots](#2-save-state-screenshots-are-cropped) | Confirmed | Small |
| 3 | [1.5x speed](#3-15x-game-speed) | - | Small |
| 4 | [Ghost trails at 0.5x](#4-ghost-trails-at-05x) | Suspected, probably fixed for 0.5x | Small |
| 5 | [Shared or missing covers](#5-different-games-share-a-cover-or-have-none) | Confirmed | Medium |
| 6 | [Resume background tasks](#6-resume-background-tasks-when-the-internet-returns) | Confirmed gaps | Small |
| 7 | [Rewind unavailable](#7-rewind-is-unavailable-in-many-games) | Confirmed | Medium |
| 8 | [Rewind button position](#8-rewind-button-at-the-top-or-bottom) | - | Small |
| 9 | [Achievements don't load](#9-achievements-dont-load-in-some-games) | Suspected | Medium |
| 10 | [Freeze and reboot](#10-rapid-presses-freeze-and-reboot-the-phone) | Suspected | Medium |
| 11 | [Delete ROM file](#11-delete-a-games-rom-file) | - | Medium |
| 12 | [Button styles and shapes](#12-more-touch-button-styles-and-shapes) | - | Medium |
| 13 | [Dual screen position and gap](#13-dual-screen-position-and-gap) | - | Large |

Each item gets its own branch and PR (no Claude attribution lines). Items 5 and 6 touch the same worker, and 7 and 8 the same button, so do each pair back to back. When an item lands, tick it in ROADMAP.md and add a line under **Completed**.

**Every item is done when:** its tests pass, ktlint passes, new strings exist in English plus the six translations (ar, es, fr, in, pt-BR, ru), and its on-device check is done.

---

# Bugs

## 1. Favorites are not always saved

**Today (confirmed).** `GameInteractor.onFavoriteToggle` reads the whole game row, changes `isFavorite`, and writes the whole row back. Other code does the same with rows it read earlier, so a late write puts the old favorite back. The clearest case is `SwitchIconExtractionWork`: it loads all games first, then writes each old copy after a slow icon extraction. Two quick taps can also finish in the wrong order. Library scans are safe, because `GameDao.updateFromScan` re-reads the row in a transaction.

- [ ] Add `GameDao.setFavorite(id, favorite)` as a single-column `UPDATE`, and use it in `onFavoriteToggle`.
- [ ] Run toggles for favorites in order, so the last tap wins.
- [ ] Add single-column updates for custom cover, custom name and developer. Replace the whole-row `update(copy(...))` calls in `GameInteractor`, `SwitchIconExtractionWork`, `CoverManagerScreen`, `CoverImageSearchActivity` and `MetadataRepository`.
- [ ] Make the match write in `MetadataRepository.applyManualMatch` and `LibraryBackup.apply` re-read and write in one transaction.
- [ ] `OmnidroidLibrary.mergeDiscSets` deletes later discs that were never played, even if favorited. Carry the favorite over to disc 1.
- [ ] Check whether moving a file to another games folder, or removing and re-adding a folder, creates a new row and loses the favorite.
- [ ] Tests: favorite during an icon extraction, favorite during a cover change, quick double toggle, disc merge.
- [ ] Verify on device: favorite games during a full rescan, force-stop the app, reopen.

## 2. Save state screenshots are cropped

**Today (confirmed).** The in-game **Screenshot** action crops to where the picture is (`captureGameScreen` in `MobileGameScreen.kt`). Save state previews don't: `GameViewModelSaves.takeScreenshotPreview` and `saveNativeSlot` copy the whole surface, including black areas. `StatesPreviewManager.getPreviewForSlot` then center-crops that to a square, and `GameMenuStatesScreen` crops again. A picture that isn't centered gets cut, and so do wide or tall games at the normal position.

- [ ] Move `captureGameScreen` and the picture bounds behind something both callers can use, so previews and screenshots share one path. Fall back to the full surface when bounds are unknown.
- [ ] Use it in `takeScreenshotPreview` and `saveNativeSlot`.
- [ ] Replace the square center-crop in `getPreviewForSlot` with a scale that keeps the whole picture, and show it with `ContentScale.Fit`.
- [ ] Check every user of `getPreviewForSlot`, including the TV menu.
- [ ] Old previews stay as they are. They are replaced the next time that slot is saved.
- [ ] Tests: crop bounds for top, bottom, centered and stretched pictures; preview scaling for 4:3, 3:2, 16:9 and tall DS frames.
- [ ] Verify on device: GBA, SNES, PSP and DS, portrait and landscape, with the screen at the top, middle and bottom, on OpenGL and Vulkan.

## 4. Ghost trails at 0.5x

**Today (suspected).** Before [#193](https://github.com/Ahmed-Abousaif/Omnidroid/pull/193), skipped refreshes drew nothing while Android still swapped buffers, so an older frame could show between new ones. That would look like both flicker and ghost trails, so the same fix probably resolved this. No frame-blending option is set in the app's core settings.

One similar gap remains: when the core runs but repeats its last frame, `Video::renderFrame` returns early if `skipDuplicateFrames` is on, and the buffers are still swapped. This can affect any speed.

- [ ] Reproduce on a build from before #193, then compare with master at 0.5x. Use slow-motion video or frame captures, not only the eye.
- [ ] Test a scrolling 2D game on OpenGL, one on Vulkan, and a 30 fps 3D game, with the default filter and with none.
- [ ] In `LibretroDroid::step`, also redraw the last frame when the core ran but sent no new picture.
- [ ] If trails remain, check each core's own frame-blending option and the LCD filters, then the phone's display response (compare with a 60 Hz test pattern).
- [ ] If #193 fixed it, tick the roadmap item and credit that PR.

## 5. Different games share a cover, or have none

**Today (confirmed).** The local title matcher accepts sequels as the same game:

- `TokenMatcher.tokenSetScore` divides by the shorter title, so "Mega Man" against "Mega Man 2" scores 100.
- `LibretroDBMetadataProvider.pickBestPrefixMatch` looks for anything starting with the title plus a space, and breaks ties by taking the alphabetically last name.

Both games then get the same title and lookup key, and so the same cover. The wrong match is stored in `GameIdentity` and reused.

Missing covers have a second cause: when a cover download fails, `MetadataRepository.apply` returns without asking for a retry, so `ArtworkEnrichmentWork` reports success and that cover waits for the next scan or until it is scrolled into view.

- [ ] Collect real examples from the reporter: file names, consoles, and the cover shown. Turn them into test cases first.
- [ ] Reject a match when numbers, Roman numerals or sequel markers (`II`, `X`, `Zero`, `DX`) differ, and when one title has extra meaningful words.
- [ ] Limit the prefix lookup to region and language tags, not extra title words.
- [ ] When two candidates tie, keep the file name's own title instead of guessing.
- [ ] Prefer CRC and serial matches, and check they're used for zipped games.
- [ ] Re-check saved matches once after the update: only `matchMethod = local_title` rows, never manual matches or custom covers.
- [ ] Make `apply` report a temporary download failure, so the worker retries. A cover that doesn't exist (404) is not retried.
- [ ] Check what the catalog service returns for these titles. If the wrong match comes from the server, fix it there as a separate change.
- [ ] Tests: Mega Man 1-7 and X-X3, Castlevania, Mario, Final Fantasy, Pokemon versions, regional names, hacks. Keep `TokenMatcherTest.subsetMatchScoresHigh` passing: an extra region word such as "usa" must still match.
- [ ] Measure before and after on the full title database: how many different games share one lookup key, and how many lose a correct match.
- [ ] Verify on device: rescan a mixed library, and confirm custom covers are untouched.

## 7. Rewind is unavailable in many games

**Today (confirmed).** The setting is global, but `GameRewindController.SYSTEMS` allows only 23 systems. N64, PlayStation, Sega CD, DS, arcade, PSP, Dreamcast, GameCube, Wii and others are left out, and nothing tells the player. On supported systems, one failed capture turns rewind off until the game is resumed again, and Hardcore mode blocks it.

- [ ] Measure state size and the time to save and load a state per core, on a low-end and a mid-range phone.
- [ ] Add systems that fit the budget. Likely first: Sega CD, PlayStation, FBNeo arcade, N64. Then test DS, PSP and Dreamcast. Expect GameCube, Wii, PS2 and 3DS to stay unsupported because of state size.
- [ ] Replace the fixed list with a per-core setting in `SystemCoreConfig` (supported, interval, memory limit).
- [ ] Compress snapshots, or store only the difference from the previous one. At about 4 MB per PlayStation state, the 48 MB limit holds only about 12 seconds. Scale the limit to the phone's memory.
- [ ] Retry a failed capture a few times before giving up.
- [ ] Say why rewind is off: not supported on this console, Hardcore mode, still recording, or not enough memory. Show it in the game menu and on the disabled button.
- [ ] List the supported consoles in the setting's description and the README.
- [ ] Tests: `RewindHistoryTest` for compression and limits, the retry, and each reason. Extend `NativeRewindTest` to one new core.
- [ ] Verify on device: 10 minutes of play with rewind on for each new system, with no stutter from captures and correct sound after rewinding.

## 9. Achievements don't load in some games

**Today (suspected).** No single cause is proven. A failed load is only written to the log, so the player and we see nothing. Three candidates:

1. **Loading order.** `attachRetroAchievementsIfReady` maps the game's memory and loads the achievements before the first frame, then refreshes the memory map after it. If the RetroAchievements library checks addresses while loading, achievements that use memory not mapped yet would be turned off. *Super Mario RPG* has an extra chip (SA-1) with its own memory, so it fits.
2. **Unknown ROM.** Translations, hacks and some regional versions have hashes RetroAchievements doesn't know.
3. **Network.** A failed load is never retried.

- [ ] Record the result of each load: hash, console ID, error code, memory regions, achievement count, and how many are unsupported. Show it on the in-game Achievements page, next to the existing memory diagnostics.
- [ ] Get the exact ROM hashes from the reporter for Mega Man X, Mario RPG and the Castlevania games, and check them against RetroAchievements' supported hashes.
- [ ] Reproduce with a supported ROM of each. Compare the hash with RetroArch or RAHasher, including zipped, 7z and headered (`.smc`) files.
- [ ] Load achievements only after the core has run its first frame and its memory is mapped. Check this can't miss an early unlock or weaken Hardcore mode.
- [ ] Retry network failures with a delay, and again when the connection returns.
- [ ] Show a clear message for each case: this ROM version isn't recognized (with its hash), the game has no achievements yet, can't reach the server, or signed out.
- [ ] If the fault is inside the separate `libomnidroid_ra` module, fix it there and release a new module version.
- [ ] Tests: load order, retry, and message for each failure.
- [ ] Verify on device: all named games show their list and unlock one achievement.

## 10. Rapid presses freeze and reboot the phone

**Today (suspected).** A normal app can't reboot Android, so the final failure is in the phone's system, driver or hardware. The app may trigger it. The strongest lead is vibration: every press starts a new 30 ms vibration, with no limit on how often (`AndroidHapticGenerator`), and game rumble cancels and restarts a one-second vibration on every change (`RumbleManager`). Lemuroid shares some of this code. The graphics driver, heat and memory are the other candidates.

- [ ] Ask the reporter for: touch vibration on or off, game and core, and a bug report taken right after the reboot (it includes the last reboot reason).
- [ ] Ask them to repeat the test with touch vibration and rumble off. This is the quickest way to confirm or rule out the lead.
- [ ] Write a stress test that sends 15-20 presses per second for 10 minutes. Track memory, threads, open files, binder calls and temperature.
- [ ] Run it four ways: vibration on or off, OpenGL or Vulkan.
- [ ] Limit touch vibration to about one every 40-50 ms, skip one that is still playing, and send it off the main thread. PadKit is a submodule, so this is a PR there plus an update here.
- [ ] In `RumbleManager`, ignore repeats of the same strength and limit how often it restarts.
- [ ] Fix any leak the stress test finds.
- [ ] Tests: the limits, and that single presses still vibrate at once.
- [ ] Only tick the roadmap item once the reporter confirms, ideally on the Realme C53. Until then, describe it as reduced, not fixed.

---

# Features

## 3. 1.5x game speed

**Today.** Speeds are `GameSpeed.PRESETS` = 0.5, 1, 2, 4, 8. The engine already handles fractions: at 1.5x it alternates between one and two frames per refresh.

- [ ] Add `1.5f` to `PRESETS`. Keep the tap cycle at 1x, 2x, 4x; 1.5x is picked from the long-press list, the game menu or the library menu.
- [ ] Add its name to `GameSpeedButton`, whose names follow the preset order, and check the popup still fits a small landscape screen.
- [ ] `SwitchBackendSession.frameSpeed` only stores the value, but Switch isn't marked `fastForwardSupport = false`. Connect it to the engine or hide the speed controls there.
- [ ] Check sound at 1.5x, and that Hardcore mode allows it.
- [ ] Tests: update `GameSpeedTest` for the preset, saved value and "1.5" label.
- [ ] Verify on device: smooth scrolling and clean sound on 60 Hz and 120 Hz screens.

## 6. Resume background tasks when the internet returns

**Today.** Much of this exists. `ArtworkEnrichmentWork` and the deferred core download already wait for a network through WorkManager, which works with the app closed. Local library scans don't need the internet. The gaps:

- A failed cover download doesn't ask for a retry (see item 5).
- After failures, WorkManager waits longer each time, up to 5 hours, and the `KEEP` policy means a new request doesn't shorten that.
- `CoreUpdateWork` downloads title data (`ensureSlices`) without a network condition when no core is missing, and gives up after a few tries.
- By default these downloads wait for Wi-Fi, so mobile data alone doesn't resume them.

- [ ] Finish the retry task in item 5 first.
- [ ] Move title data downloads into network-conditioned work, like the deferred core download.
- [ ] When a download fails because the connection dropped, queue fresh work that waits for a network instead of using the growing delay. Keep the delay for server errors.
- [ ] Keep progress, so a resumed job continues where it stopped.
- [ ] Do the same for the RetroAchievements module update and pending unlocks.
- [ ] Show "Waiting for Wi-Fi" or "Waiting for internet" in the library, with a link to the setting.
- [ ] Note in the help text that a force-stopped app can't resume until it is opened, and that some phones need battery limits turned off. Android doesn't let us change either.
- [ ] Tests with WorkManager's test driver: network lost midway, network back, Wi-Fi only on mobile data, app process gone.
- [ ] Verify on device: start a large cover download, turn on airplane mode, swipe the app away, reconnect, and confirm it finishes without opening the app.

## 8. Rewind button at the top or bottom

**Today.** Rewind is part of `GameShortcutBar`, which is fixed to the top right corner with Quick Save, Quick Load and Speed.

- [ ] Add a **Rewind button position** setting: Top (default) or Bottom. Show it in the game menu under **On-screen shortcuts** when Rewind is pinned.
- [ ] Move the Rewind button into its own composable, so the bar can leave it out and the screen can place it at the bottom.
- [ ] In portrait, put it between the game and the touch controls. In landscape, use the bottom center, clear of the buttons and the menu button.
- [ ] Respect the gesture bar and cutouts, and stay visible when the touch controls are hidden.
- [ ] Add the setting to `SettingsBackup`.
- [ ] Tests: the setting, and which place draws the button.
- [ ] Verify on device: all pad layouts in both orientations, a DS game (touch still works), and Arabic.

## 11. Delete a game's ROM file

**Today.** **Hide** removes a game from the library and leaves the file. The folder picker already asks for write access, and `DocumentsContract.deleteDocument` is used elsewhere.

- [ ] Add **Delete file from device** to the library game menu and game details, in the destructive style from [DIALOG_DESIGN.md](DIALOG_DESIGN.md), separate from **Hide**.
- [ ] Find everything that belongs to the game: main file, disc tracks, all discs and the `.m3u`. Never include a file that another game also uses, such as a shared archive or BIOS.
- [ ] The confirmation lists the file names and total size, and says it can't be undone. The Delete button is not focused by default.
- [ ] Keep saves, states and play time by default, with an unticked **Also delete saves** option.
- [ ] Block it while the game is running or a scan or sync is using it.
- [ ] Delete the files first, then the library entry. If some files fail, keep the entry and list what is left.
- [ ] If the folder is read-only, explain it and offer to pick the folder again. Hide the action for games opened from another app.
- [ ] Clean up the cover, extracted cache and home screen shortcut.
- [ ] Decide per console for installed games (PS3, Vita, Switch), where the game isn't one file. First version: leave the action out for these.
- [ ] Tests: file collection for single, cue/bin, multi-disc and shared archive; partial failure; read-only folder.
- [ ] Verify on device with throwaway copies: internal storage, SD card, and a folder with its permission removed.

## 12. More touch button styles and shapes

**Today.** There are three color styles (Gray, Accent, Black) in `GamepadColor` and `OmnidroidPadTheme`. Button shape is fixed in the drawing code (`OmnidroidButtonForeground`, `GlassSurface`). The D-pad can be a cross or an analog pad.

- [ ] Add a **Button shape** setting, separate from color: Round (default), Rounded square, Squircle.
- [ ] Add styles: **Outline** (border only), **Solid** (stronger fill for bright games), and **Classic colors** (each console's own button colors).
- [ ] Add a second D-pad look: separate arrows.
- [ ] Put shape and style in `OmnidroidPadTheme`, so all layouts pick them up without separate edits. Rename the setting from **Gamepad color** to **Gamepad style**, but keep its saved key.
- [ ] Show a live preview in Settings, and make both choices reachable from the in-game control editor.
- [ ] Draw the shortcut and Speed buttons in the same shape.
- [ ] Keep touch areas unchanged. Only the drawing changes.
- [ ] Add the new settings to `SettingsBackup`.
- [ ] Tests: `GamepadColorTest` for the new styles, and screenshots of each shape and style on a few layouts.
- [ ] Verify on device: readable over bright and dark games, and no frame drops from drawing.

Moving, resizing and recoloring single buttons is a separate roadmap item (**Individual touch button customization**) and isn't part of this.

## 13. Dual screen position and gap

**Today.** `GameScreenSettings` moves and resizes the whole picture, so both screens move together. The two screens come from the core as one frame. melonDS has a gap option (`melonds_screen_gap`), but the Azahar core has none, so a core setting can't cover both consoles. The renderer can already show two parts of one frame separately (`setDualScreenOutputs`), but the second part goes to a second display.

**Approach.** Extend the renderer to draw both parts on the same screen, each at its own place. This works the same for DS, 3DS and Wii U, and needs no core changes.

- [ ] Prototype in `omni-libretrodroid`: draw two parts of the frame at two positions in one pass, on OpenGL and Vulkan. Check filters and the blurred background still work, then decide whether to continue with this approach.
- [ ] Add settings per console and orientation: vertical position of the pair, and the gap between the screens. Store them next to `GameScreenSettings`, and keep reading the old saved format.
- [ ] Shrink both screens equally when the gap doesn't fit, so neither is cut off.
- [ ] Extend the game screen editor with a **Gap** slider and drag to move, with a reset. Show it only when both screens are visible.
- [ ] Map touches through the new position of the touch screen. Touches in the gap do nothing.
- [ ] Update screenshots and save state previews (item 2) to cover both screens.
- [ ] Turn it off when a second display is connected or only the top screen is shown, and keep the values for later.
- [ ] Tests: placement at each limit, touch mapping at the edges and in the gap, old settings still load, rotation.
- [ ] Verify on device: DS and 3DS in both orientations, OpenGL and Vulkan, stylus accuracy at all four corners, and a second display connected and removed mid-game.

---

## Defaults chosen here

Change any of these before the item starts:

- **1.5x** is in the speed list but not in the tap cycle.
- **Rewind position** moves only the Rewind button. The other shortcuts stay at the top.
- **Deleting a ROM** keeps saves unless the player ticks the extra option.
- **Background downloads** still follow the Wi-Fi only setting.
- **Rewind** won't cover every console. Very large save states stay unsupported, with a reason shown.

## Needed from the reporter

- Item 5: file names of games that share or lack a cover.
- Item 9: ROM hashes for the games without achievements.
- Item 10: a bug report after a reboot, and whether it still happens with vibration off.
