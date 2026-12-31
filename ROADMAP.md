# Omnidroid: Community Feedback & Roadmap

Community requests, feature milestones, and bug reports from the community, organized by status. Usernames credit the community members who raised each item.

---

## Completed

### v4.0.0 (not released yet)

- Nintendo Switch updates and DLC now apply in game, and no longer appear as separate games in the library. A library scan sorts every NSP, NSZ, and XCI into a base game, update, or DLC by its title ID, read from the file's tickets, its `.cnmt.xml`, or a `[TitleID]` tag in the file name, so no keys are needed. When a game starts, its enabled updates and DLC are handed to Eden, which uses the newest update. Duplicate entries from earlier scans are removed on the next rescan. Cartridge dumps (`.xci`) whose file names don't include a title ID are matched after the game has been started once.
- Cover art now comes from IGDB through the shared Omnidroid catalog, because libretro's thumbnail servers are permanently offline. Games are still identified offline from the local game databases. Existing automatic libretro covers are cleared on update and replaced with IGDB art in the background; covers you chose yourself are kept. The app uses a smaller, faster catalog API (up to 50 games per request, details fetched by catalog ID), and reports each matched game once per install, anonymously, so the catalog can count unique players without any identifier.
- Rebuilt every bundled game catalog without libretro thumbnail paths. The catalog builder no longer matches games against libretro's thumbnail repositories, and the 44 catalogs keep the same games while the bundled set shrinks from 9.8 MB to 9.0 MB. Catalogs are refreshed automatically on update.
- Added a **DLC & Updates** tab to Nintendo Switch game details. It lists each update and DLC found for the game, with its version and title ID, and a switch to turn it on or off.
- Added parent/child CHD support for every console that plays CHD discs. A child CHD, such as a translation that holds only its changes, no longer shows up as an unrecognized file: it appears in a **Child CHDs** tab on its parent's game, with a switch to play it in place of the original disc. ([#249](https://github.com/Ahmed-Abousaif/Omnidroid/issues/249), [@xronin01](https://github.com/xronin01))
- Added `.nsz` (compressed NSP) support for Nintendo Switch. Eden plays block-compressed NSZ files; solid-compressed ones are listed but not loaded.
- Updated Nintendo Switch emulation to Eden's latest `master` ([`66dd750`](https://git.eden-emu.dev/eden-emu/eden/commit/66dd75087d4d148507c84179130379a35e0884e7), 15 December 2026), which includes 74 upstream changes since the previous update.
- Fixed swapped Dreamcast face buttons on the on-screen pad. B, A, X, and Y now sit where they are on a real controller, and cores that change their frame rate or sample rate mid-game, such as in some cutscenes, now run at the new timing. ([#163](https://github.com/Ahmed-Abousaif/Omnidroid/issues/163), [#164](https://github.com/Ahmed-Abousaif/Omnidroid/pull/164), [@Reinschwert](https://github.com/Reinschwert))
- Added **Match button labels**, a per-controller option in Settings > Input devices and the in-game menu. When it's on, the button labelled A presses A on Nintendo systems, which fixes swapped A/B and X/Y on 3DS with a physical controller. It's off by default; PlayStation and Sega systems always map by position. Controller input is also handled faster, buttons no longer stay stuck after a remap or when a controller disconnects, and battery or LED changes no longer restart the controller setup. ([#165](https://github.com/Ahmed-Abousaif/Omnidroid/pull/165))
- Reduced on-screen pad overhead: pressing a button only redraws it, the pad's shadow cache no longer grows while editing touch controls, and touch and stylus routing no longer allocate on every event. ([#166](https://github.com/Ahmed-Abousaif/Omnidroid/pull/166))
- Fixed periodic audio dropouts in Game Boy, Game Boy Color, and Game Boy Advance games on 60 Hz screens, where the audio played 0.9% too slowly and cut out every few seconds. The native frontend also reads input without locking, uploads software-rendered frames without converting them in place, and locks the shared Vulkan queue when presenting. ([#167](https://github.com/Ahmed-Abousaif/Omnidroid/pull/167))
- Disc games open in place where Android allows it. Elsewhere, the last game played stays cached instead of being copied again on every launch, interrupted copies are replaced, and running out of space shows a clear message.
- The loading screen shows real progress for emulator downloads, copying, and unpacking.
- Emulators that didn't change in a release are kept instead of downloaded again, and the previous version keeps working until its replacement is installed, including offline. Background downloads wait for Wi-Fi by default. Every download is checked against a list shipped with the app, and the ten cores that came from libretro's nightly builds now come from the pinned OmnidroidCores release.
- Games start even when notifications are declined, and the app asks only once.
- Connecting a cloud account turns on save syncing, unless it was already switched off. Manual Sync says when nothing is selected.
- Backup export and import report their result, and backups include saves kept in a custom save folder.
- Quick Save is kept after the game closes.
- Back and Quit ask for confirmation when progress would be lost, such as on consoles without save states.
- Fixed the PlayStation 3 firmware prompt, whose button said "Import prod.keys", and the PlayStation 3 console page, which showed a missing database although none is needed.
- Removed the 30-second benchmark and its welcome prompt, so the first screen asks for the games folder. Device profile collects its details only when opened, which also removes work from the first launch.
- The on-screen menu button now explains itself. Games show "Hold the ☰ button to open the game menu" until you have used it once, and letting go too early shows a reminder.
- Help text no longer tells you to unzip games. ZIP, 7z, and RAR files work as they are.
- When a game fails, a new screen says what happened in plain words and offers **Try again**, **Start without autosave** (a damaged autosave can crash a game on every launch), and **Back to library**. It works with a controller, also appears for games started from another app, and no longer suggests a factory reset.
- Emulator crashes, freezes, and running out of memory are now detected even when the whole game process dies. The crash screen opens instead of dropping you back in the library without a word, and the session still counts toward play time.
- Files the scanner can’t place can now be added to the right console. Choose the file under **Settings > Library > Unrecognized files**, then its console; only consoles that can open it are listed, and later scans keep your choice. Quick scans also no longer empty this list.
- Missing BIOS files can be added on the spot. The error screen has an **Add BIOS files** button that opens a file picker and then starts the game, and **Settings > Emulation > BIOS & system files** has the same button. Files are recognized by their contents, several can be added at once or in a ZIP, and library scans no longer remove them.
- The README explains how to add BIOS files from the app instead of pointing to a private folder.
- `prod.keys` is checked before it is imported. Choosing the wrong file, such as `title.keys`, explains the problem and keeps the keys already installed.
- HD mode, the CRT, LCD, and Sharp filters, and Dynamic background now work in games that use Vulkan, including 3DS and Wii U, with the same look as in OpenGL.
- OpenGL games now ask the screen for a refresh rate that fits them, as Vulkan games already did, so motion is even on 90 Hz screens. Both follow the screen when its rate changes during a game.
- When Vulkan fails to start, the game restarts with OpenGL by itself and that console keeps using it. Consoles that only support Vulkan explain the problem instead of showing a black screen.
- Messages from emulators, such as a missing file, now appear on screen.
- Rumble works in games that use Vulkan and in Nintendo Switch games. Turn it on under **Settings > Controls > Rumble**. It is also no longer started for consoles without rumble support.
- Starting a game no longer flashes the launcher colors.
- HD mode no longer turns itself off below 15% battery.
- Tapping the on-screen **Speed** button goes through 1x, 2x, and 4x, like the controller shortcut. The controller shortcut now also follows the Hardcore rules and is remembered per game.
- Rewind jumps a full second at a time instead of half a second. It keeps the same 30 seconds of history in half the memory, and interrupts the game half as often to record it.
- Nintendo DS games that use the microphone now work without a trip to Android settings. Omnidroid asks once, the first time you play a DS game, and the game starts whatever you answer.
- Games can live in several folders, such as internal storage and an SD card. Add or remove them under **Settings > Library**. Folders inside one another are not scanned twice, and taking out an SD card only grays out the games on it.
- Fixed disc games being copied again and again on launch, and asking for far more free space than they need, after many library scans. Cue sheets in different folders no longer mix up files with the same name.
- Multi-disc games appear as one game without needing an `.m3u` file. Discs are matched by name, such as "(Disc 1)" and "(Disc 2)", and the game menu changes between them. Discs you already played separately stay as they are.
- After you pick a games folder, Omnidroid offers once to keep your saves in a folder that survives uninstalling the app. It is optional, also offered once to existing users, and moves nothing without your choice.
- Backups include favorites, custom names and covers, play time, and settings, not only saves. On a new device, they return as soon as your games are scanned. Logins are never included, and importing doesn’t replace anything you already changed.
- You can hide a game from the library and bring it back later under Settings > Library. Your file isn’t touched. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- You can sort the library by most played or recently added. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- You can delete a save state from the Load menu.
- You can report a problem from Settings > About or after a game stops. You see everything that is sent before sending it, and reports are deleted after 90 days.
- You can add a game to your home screen from its menu.
- You can take a screenshot from the game menu. It is saved in Pictures/Omnidroid and ready to share.
- You can choose which controller is player 1 when two or more are connected.
- Consoles shows how large an emulator’s download is before you install it. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- The store description lists every supported system and current feature.
- The omni-libretrodroid engine is now correctly labeled as GPLv3 open source, the license of the LibretroDroid project it is based on.
- Rumble works in PlayStation 3 games. Turn it on under **Settings > Controls > Rumble**.
- Updated PlayStation 3 emulation to [ARMSX3 1.8.2](https://github.com/ARMSX2/ARMSX3/commit/6e2d86b9efcfe60fbea345ced7c42441883f01c8), with three weeks of upstream fixes. Only the PlayStation 3 emulator downloads again.
- Emulator downloads after a library scan show their size and real progress, in the notification and in the library, such as "Dolphin: 37% of 24 MB".
- **Download on Wi-Fi only** now also covers an emulator a game needs to start. On mobile data, the game explains what it needs, with its size, instead of downloading it.
- Updated 25 emulators to Libretro's latest builds, including Azahar for Nintendo 3DS and ARMSX2 for PlayStation 2. Citra, Azahar, and ARMSX2 now get the same weekly updates as the other Libretro emulators.
- You can change Omnidroid's language in the app, under **Settings > Display > Language**, on every supported Android version. It starts in your phone's language, or in English if that language isn't available. ([#195](https://github.com/Ahmed-Abousaif/Omnidroid/pull/195))
- Omnidroid is now fully translated into Arabic, Spanish, Brazilian Portuguese, French, Russian, and Indonesian, which is a new language. Setup and error messages for PlayStation 3, PS Vita, and Nintendo Switch can now be translated too. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#195](https://github.com/Ahmed-Abousaif/Omnidroid/pull/195), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Arabic and Hebrew now use a right-to-left layout in the library, menus, sliders, and controller navigation. Touch controls and the game screen keep their usual sides. ([#195](https://github.com/Ahmed-Abousaif/Omnidroid/pull/195))
- Removed bundled library translations for languages Omnidroid doesn't offer, which makes up for most of the space the new translations take. ([#195](https://github.com/Ahmed-Abousaif/Omnidroid/pull/195))
- Added Famicom Disk System support. `.fds` games appear with your NES games, the BIOS is installed automatically, and you can switch disk sides from the game menu. ([#189](https://github.com/Ahmed-Abousaif/Omnidroid/issues/189), [#194](https://github.com/Ahmed-Abousaif/Omnidroid/pull/194), [@xronin01](https://github.com/xronin01))
- Fixed the screen flickering in every game at 0.5x speed. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#192](https://github.com/Ahmed-Abousaif/Omnidroid/issues/192), [#193](https://github.com/Ahmed-Abousaif/Omnidroid/pull/193), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- In portrait, DS and 3DS layout switching now goes between both screens and the top screen only. The on-screen button and the gamepad shortcut no longer cycle through swapped and bottom-only layouts; a saved bottom-only or swapped layout changes to both screens once per console, and both can still be picked in the emulator settings. ([#198](https://github.com/Ahmed-Abousaif/Omnidroid/pull/198))
- Added an optional **Performance overlay** in the game menu: frame rate and CPU temperature, each with its own switch, in a small read-only pill at the top-left of the game screen. Devices that don't let apps read the CPU temperature show the battery temperature, labelled `BAT`. PS3 reports its frame rate too; PS Vita and Switch don't, so the counter is hidden there. Hardware validation is pending. ([#199](https://github.com/Ahmed-Abousaif/Omnidroid/pull/199))
- Nintendo 3DS `.cia` files are now supported. Decrypted game CIAs appear in the library under the same serial as other dumps and start without being copied. Update and DLC CIAs are installed from the game's **DLC & Updates** tab, and encrypted CIAs are rejected with a clear message. Hardware validation is pending. ([#202](https://github.com/Ahmed-Abousaif/Omnidroid/pull/202))
- Game Boy Color tilt games (MBC7 cartridges such as *Kirby Tilt 'n' Tumble* and *Command Master*) now run on mGBA with the device's motion sensor; other GBC games stay on Gambatte. For mGBA games the game menu adds **Recenter tilt**, to play while holding the device at an angle, and **Tilt with right stick**; without a motion sensor, a controller's right stick is used automatically. Hardware validation is pending. ([#200](https://github.com/Ahmed-Abousaif/Omnidroid/pull/200), [#210](https://github.com/Ahmed-Abousaif/Omnidroid/pull/210))
- RetroAchievements unlocks are now kept permanently. They survive rescans, re-matching and app updates, a failed or offline load can no longer erase them, and unlocks earned offline are saved and sent later (always as Casual, with a one-time notice for Hardcore ones). Unsent unlocks are marked "Waiting to sync". The database update no longer wipes data when a migration is missing. ([#203](https://github.com/Ahmed-Abousaif/Omnidroid/pull/203), [#210](https://github.com/Ahmed-Abousaif/Omnidroid/pull/210))
- The PlayStation 3 system files are explained properly. The firmware item names the official `PS3UPDAT.PUP` and shows its version, and packages, `.rap` licenses and disc keys are separate optional items that say when they're needed. Imports are checked and saved under the names the emulator looks for, several files or a ZIP can be added at once, and a game that fails for a missing disc key or license offers to add it. The README has a new **Setting up PS3** section. ([#201](https://github.com/Ahmed-Abousaif/Omnidroid/pull/201))
- Favorites are no longer lost when a scan or a cover download saves the same game at the same moment. A favorite also stays when its file moves to another games folder, and when its discs are joined into one game. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#215](https://github.com/Ahmed-Abousaif/Omnidroid/pull/215), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Save state previews show the whole picture, wherever the game screen is placed. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#213](https://github.com/Ahmed-Abousaif/Omnidroid/pull/213), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Fewer games get another game's title or cover: numbered sequels are no longer mixed up, and wrong titles that were already saved are corrected. A cover that fails to download is tried again. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#222](https://github.com/Ahmed-Abousaif/Omnidroid/pull/222), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Games you number yourself now get their title and cover, such as "093 Duck Tales", "22 - Pokemon Emerald", or "336. Wario Land 4". Games whose real name starts with a number, such as "1942", keep it. "Final Fantasy 10" also finds "Final Fantasy X", and "Duck Tales" finds "Disney's DuckTales". ([#244](https://github.com/Ahmed-Abousaif/Omnidroid/pull/244))
- Downloads of covers, title data, and emulators continue when the internet returns, without opening the app. While they wait, the library says whether they need Wi-Fi or an internet connection. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#222](https://github.com/Ahmed-Abousaif/Omnidroid/pull/222), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Added 1.5x game speed to the Speed menu and the on-screen Speed button. Nintendo Switch games no longer show speed controls, because that emulator can't change its speed. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#214](https://github.com/Ahmed-Abousaif/Omnidroid/pull/214), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Rewind now also works in PlayStation, Sega CD, and FinalBurn Neo arcade games. Its history is compressed and fits the phone's memory. When rewind isn't available, the menu and the button say why. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#216](https://github.com/Ahmed-Abousaif/Omnidroid/pull/216), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- The on-screen Rewind button can sit at the top or bottom of the screen. At the bottom, it stays when the touch controls are hidden. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#216](https://github.com/Ahmed-Abousaif/Omnidroid/pull/216), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- When a game's achievements don't load, the game menu says why, and loading is tried again when the connection returns. **Achievement diagnostics** shows the ROM hash for reports. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#219](https://github.com/Ahmed-Abousaif/Omnidroid/pull/219), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Touch vibration and rumble start at most once every 50 milliseconds each, so rapid presses put less load on the phone. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#217](https://github.com/Ahmed-Abousaif/Omnidroid/pull/217), [PadKit#7](https://github.com/Ahmed-Abousaif/Omnidroid-padkit/pull/7), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- On OpenGL, the last picture is drawn again when an emulator repeats a frame, so an older one can't show through. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [omni-libretrodroid#15](https://github.com/Ahmed-Abousaif/omni-libretrodroid/pull/15), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- You can delete a game's files from the device in its library menu. Omnidroid lists the files and asks first, keeps files that another game or a console needs, and deletes saves only if you choose to. Disc games with a missing track can be deleted too. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#220](https://github.com/Ahmed-Abousaif/Omnidroid/pull/220), [#224](https://github.com/Ahmed-Abousaif/Omnidroid/pull/224), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Added more touch button styles, three button shapes, and a D-pad with separate arrows, under **Settings > Controls**. The default look is unchanged. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#221](https://github.com/Ahmed-Abousaif/Omnidroid/pull/221), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- DS, 3DS, and Wii U games can have a gap between their two screens, and dragging in the **Game screen** editor moves the picture. Each orientation has its own setting. ([#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [#218](https://github.com/Ahmed-Abousaif/Omnidroid/pull/218), [omni-libretrodroid#16](https://github.com/Ahmed-Abousaif/omni-libretrodroid/pull/16), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- In landscape, DS and 3DS games show one big screen with the other one small beside it, instead of two equal screens that were hard to read on a phone. The layout button goes from a big top screen to a big bottom screen to the top screen only. **Small screen size** in the **Game screen** editor sets the small one, up to both at the same size. ([#239](https://github.com/Ahmed-Abousaif/Omnidroid/pull/239), [@mlnchlc](https://github.com/mlnchlc))
- Dual-screen devices have a new second screen. In the library, it shows the details of the selected game. During a game, it shows a dashboard with the clock, connection, battery, frame rate, and four dials (temperature, CPU, power, and memory), plus buttons to save, load, take a screenshot, open the game menu, quit, and switch speed, sound, and rewind. DS, 3DS, and Wii U games still show their touch screen, with a button to the dashboard. Everywhere else, it shows the Omnidroid logo and "Look up". ([#245](https://github.com/Ahmed-Abousaif/Omnidroid/pull/245))
- On dual-screen devices, the app's settings, a game's settings, and the in-game menu open on the second screen, so the main one stays as it is. This needs Android 10 or later and two built-in touchscreens. ([#245](https://github.com/Ahmed-Abousaif/Omnidroid/pull/245))
- PC Engine CD games on Geargrafx have a CD-ROM model setting: Auto, Standard, Super CD-ROM, or Arcade CD-ROM. ([#161](https://github.com/Ahmed-Abousaif/Omnidroid/issues/161), [#238](https://github.com/Ahmed-Abousaif/Omnidroid/pull/238), [@xronin01](https://github.com/xronin01))
- FBNeo games find arcade BIOS files, such as `neogeo.zip`, in their own folder even when Android makes Omnidroid copy the game first. Omnidroid installs `neogeo.zip` automatically with FBNeo, and a library scan or **Add BIOS files** also installs your `neogeo.zip` for every Neo Geo game. ([#230](https://github.com/Ahmed-Abousaif/Omnidroid/issues/230), [#241](https://github.com/Ahmed-Abousaif/Omnidroid/pull/241), [OmnidroidCores#18](https://github.com/Ahmed-Abousaif/OmnidroidCores/pull/18), [@xronin01](https://github.com/xronin01))
- Arcade and Neo Geo Pocket games use the picture shape the emulator reports, so vertical games are no longer small. ([#232](https://github.com/Ahmed-Abousaif/Omnidroid/issues/232), [#243](https://github.com/Ahmed-Abousaif/Omnidroid/pull/243), [@xronin01](https://github.com/xronin01))
- Emulator settings that did nothing now work or have been removed, for FCEUmm, Snes9x, Flycast, PCSX ReARMed, FBNeo, Mupen64Plus, ARMSX2, and Azahar. Saved choices carry over. ([#233](https://github.com/Ahmed-Abousaif/Omnidroid/issues/233), [#242](https://github.com/Ahmed-Abousaif/Omnidroid/pull/242), [@xronin01](https://github.com/xronin01))
- You can add cheats from a libretro `.cht` file on your device with **Import file** on the Cheats screen. Like cheats found online, they start switched off, and codes you already have stay as they are. ([#247](https://github.com/Ahmed-Abousaif/Omnidroid/pull/247))
- **Restart** in a game's library menu now asks "Restart the game?" first, on phones and TVs, as the in-game menu already did, because progress since your last save is lost. **Confirm before losing progress** in Settings turns both off. ([#247](https://github.com/Ahmed-Abousaif/Omnidroid/pull/247))
- Opening Omnidroid from its icon no longer ends a running game. After you leave a game with Home, tapping the icon brings the game back instead of showing the crash screen. ([#209](https://github.com/Ahmed-Abousaif/Omnidroid/pull/209), [@zirus23](https://github.com/zirus23))
- Fixed a crash when opening Consoles after a console's game database was installed. ([#228](https://github.com/Ahmed-Abousaif/Omnidroid/pull/228), [@zirus23](https://github.com/zirus23))
- Game database installs that run at the same time no longer wipe the whole database, and the "Installing database" message no longer stays after an install fails. ([#229](https://github.com/Ahmed-Abousaif/Omnidroid/pull/229), [@zirus23](https://github.com/zirus23))
- Play time counts only while the game is on screen. Time in the background or with the screen off is left out, also when Android closes the game. ([#234](https://github.com/Ahmed-Abousaif/Omnidroid/pull/234), [@zirus23](https://github.com/zirus23))
- Returning to a paused game shows its last picture behind the menu instead of a black screen, and it stays until the game draws again. ([#177](https://github.com/Ahmed-Abousaif/Omnidroid/pull/177), [@zirus23](https://github.com/zirus23))
- With a controller, the library returns to the game you were on after zooming, opening its page or menu, or playing it, even when the game has moved in the list. ([#237](https://github.com/Ahmed-Abousaif/Omnidroid/pull/237), [@zirus23](https://github.com/zirus23))
- In landscape, the console rail scrolls to the console you choose with L1 or R1, so it is always visible. ([#240](https://github.com/Ahmed-Abousaif/Omnidroid/pull/240), [@zirus23](https://github.com/zirus23))
- **Match button labels** now also works for GameCube. ([#204](https://github.com/Ahmed-Abousaif/Omnidroid/pull/204), [@zirus23](https://github.com/zirus23))
- In the Console view, the background blends from one game to the next instead of turning black in between. ([#235](https://github.com/Ahmed-Abousaif/Omnidroid/pull/235), [@zirus23](https://github.com/zirus23))
- The Console view carousel moves evenly when you step through games quickly with a controller. ([#236](https://github.com/Ahmed-Abousaif/Omnidroid/pull/236), [@zirus23](https://github.com/zirus23))
- An interrupted cloud download no longer damages a save. The save is replaced only once the whole file has arrived. ([#206](https://github.com/Ahmed-Abousaif/Omnidroid/pull/206), [@zirus23](https://github.com/zirus23))
- One file that can't sync no longer stops the others or causes false conflicts. A lost connection ends the sync early instead of trying every file. ([#207](https://github.com/Ahmed-Abousaif/Omnidroid/pull/207), [@zirus23](https://github.com/zirus23))
- **Play anyway** and **Cancel** now stop the sync before a game starts, so it can't change a save the game is using. ([#208](https://github.com/Ahmed-Abousaif/Omnidroid/pull/208), [@zirus23](https://github.com/zirus23))

### v3.6.5

- Fixed stuttering, freezing, and audio dropouts in Game Boy, Game Boy Color, and Game Boy Advance games introduced in 3.6.0. On screens that refresh at about 60 Hz, Gambatte and mGBA again run one frame per screen refresh. Faster screens use the native 59.73 Hz timing and catch up at most two frames per refresh. After a brief audio underrun, sound now resumes after half the usual refill time instead of staying silent until the buffer is full. The 3.6.0 audio quality improvements, including **Smooth sound**, are unchanged.
- Fixed play sessions being lost when Omnidroid is swiped away from recents while a game is running. The session now counts toward play time, session count, and the daily streak, and the game moves up in recently played. Time spent in the background before closing is not counted, and the library refreshes right away when a game is closed from the launcher. ([#154](https://github.com/Ahmed-Abousaif/Omnidroid/pull/154), [@zirus23](https://github.com/zirus23))
- Fixed DS and 3DS games showing both screens stacked on the main display when the touch screen is shown on a second display, such as the AYN Thor's bottom screen. The main display now shows only the top screen (or the Wii U TV picture) at its native aspect ratio, and the renderer draws the touch screen straight onto the second display with OpenGL and Vulkan cores. This replaces the previous screen copy, so the second screen is no longer limited to about 30 fps. Touch on the second display goes directly to the game. Switching it to **Metrics** restores your own screen layout. Hardware validation is pending. ([#159](https://github.com/Ahmed-Abousaif/Omnidroid/issues/159), [#160](https://github.com/Ahmed-Abousaif/Omnidroid/pull/160), [@raycke1234-spec](https://github.com/raycke1234-spec))
- Renamed **Fast-Forward** in the pause menu to **Game Speed**. The row shows the current speed at its end, and its dialog is now a slider with 0.5x, 1x, 2x, 4x, and 8x presets. 16x was removed, and games saved at 16x now start at 8x.
- Added 0.5x slow motion for supported consoles. The game advances one frame every other screen refresh, and the sound plays at half speed. Slow motion is unavailable in RetroAchievements Hardcore mode.
- Hold the on-screen **Speed** shortcut to expand it into Slow (0.5x), Normal (1x), Fast (2x), Faster (4x), and Fastest (8x). Slide to a speed and let go to pick it, or let go on the button to keep the current speed. A tap still switches between 1x and 2x. The button is slightly larger and as wide as its longest speed.
- Added `.rar` archive support (RAR4 and RAR5) for library scanning, ROM identification, external launches, and game loading, as with ZIP and 7z. Extraction uses a vendored, read-only build of libarchive 3.8.11. Encrypted entries, multi-volume sets, and files after the first in RAR4 solid archives are reported as unsupported. The 7z code now shares a format-neutral archive layer with RAR. ([#144](https://github.com/Ahmed-Abousaif/Omnidroid/issues/144), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))

### v3.6.0

- Replaced the extra-display placeholder with a live **Metrics** dashboard (presentation rate with a frame-rate graph, frame interval, battery level, and memory use) and an interactive second-screen mode for Nintendo DS, 3DS, and Wii U that mirrors the touch screen onto the secondary display with touch input and a toggle to switch to Metrics (while keeping Samsung DeX desktop sessions on the main screen). ([538c2f7](https://github.com/Ahmed-Abousaif/Omnidroid/commit/538c2f76f3fddcae6c81ed6b5248201548de0a65))
- Added GBA motion controls for cartridges supported by mGBA. Rotate the device to play *WarioWare: Twisted!* or tilt it in *Yoshi Topsy-Turvy* and *Koro Koro Puzzle Happy Panechu!* on devices with the required sensors. Hardware validation is pending.
- Added **Game screen** under **Display** in the pause menu with Default, Full Screen, 4:3, and 16:9 presets. Adjust the size, horizontal and vertical position, and each margin with touch or a physical controller, including when the on-screen controls are hidden. Layouts are saved per console and orientation. DS and 3DS touch input uses the resized viewport. Hardware validation is pending. ([#140](https://github.com/Ahmed-Abousaif/Omnidroid/issues/140), [#144](https://github.com/Ahmed-Abousaif/Omnidroid/issues/144), [#155](https://github.com/Ahmed-Abousaif/Omnidroid/pull/155), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm), _u/GhiStale_)
- Added optional **On-screen shortcuts** under **Controls** in the pause menu. Pin Quick Save, Quick Load, Rewind, or Speed on supported consoles. Quick Load requires a long press to guard against accidental loads. ([#144](https://github.com/Ahmed-Abousaif/Omnidroid/issues/144), [#153](https://github.com/Ahmed-Abousaif/Omnidroid/pull/153), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- Added Geargrafx as a selectable core alongside Beetle PCE Fast for PC Engine and PC Engine CD. PC Engine CD supports CUE and CHD images, and either core can install the bundled System Card 3.0 BIOS (`syscard3.pce`) offline. ([#133](https://github.com/Ahmed-Abousaif/Omnidroid/issues/133), [@xronin01](https://github.com/xronin01))
- Added a configurable **Hold to Rewind** shortcut for physical controllers. Bind one button or a two-button combo such as Select + L2 to rewind with the touch overlay hidden. ([#142](https://github.com/Ahmed-Abousaif/Omnidroid/issues/142), [#149](https://github.com/Ahmed-Abousaif/Omnidroid/pull/149), [@mkeningersoms](https://github.com/mkeningersoms))
- Fixed imported Philips CD-i BIOS files disappearing after a partial library scan. **Rescan** in Library settings now checks the full folder and can restore missing imports when the source files are still available. ([#143](https://github.com/Ahmed-Abousaif/Omnidroid/issues/143), [#148](https://github.com/Ahmed-Abousaif/Omnidroid/pull/148), [@Yanderelink](https://github.com/Yanderelink))
- Fixed the in-game keyboard for Nintendo Switch text prompts and made Switch saves sync with the configured custom save folder. ([#145](https://github.com/Ahmed-Abousaif/Omnidroid/pull/145))
- Added mountain cover art for games with missing or unreadable artwork. Each game gets a consistent variation of the sky gradient, sun or moon, and layered mountain silhouette, with its title across up to two lines at the top. The library shares seven cached backgrounds.
- Added a **Carousel style** choice under Display settings that applies in portrait and landscape. **Scroll**, the default, uses upright covers and game actions, with the selected game centered in portrait. **Flip** centers the selected cover among angled neighbors, with larger covers, on-card titles and stats, and action buttons underneath in portrait.
- Fixed library scanning for compressed PSP and PS2 `.cso` disc images by decoding raw DEFLATE blocks correctly. A rescan can now find games that were previously skipped. ([#137](https://github.com/Ahmed-Abousaif/Omnidroid/issues/137), [#138](https://github.com/Ahmed-Abousaif/Omnidroid/pull/138), [@zirus23](https://github.com/zirus23))
- Improved Game Boy, Game Boy Color, and Game Boy Advance audio in Gambatte and mGBA with native 59.73 Hz game timing, continuous sinc resampling, and short fades when the audio buffer runs low. **Smooth sound**, enabled by default in Emulator settings, reduces low-frequency pops on Game Boy and Game Boy Color and softens harsh high frequencies on Game Boy Advance.
- Reduced resampling work and handheld audio memory use. Libretro cores can now submit individual stereo samples, and audio recovers more safely when an output device disconnects. RetroAchievements chimes reuse generated audio.

### v3.5.5

- Moved fast-forward off every on-screen gamepad into a translucent **Speed** pill in the top corner. On supported consoles, the pill shows the current speed and switches between 1× and 2× with one tap ([#136](https://github.com/Ahmed-Abousaif/Omnidroid/pull/136)).
- Added **Portrait-style carousel in landscape** under Display settings. It centers the selected game cover, spreads out and brightens neighboring covers, and hides the game action buttons ([b0c80c9](https://github.com/Ahmed-Abousaif/Omnidroid/commit/b0c80c95f6b4aef1cf6564f1e07f06f729f57fd5)).
- Fixed RetroAchievements unlocks in Casual mode and restored Casual unlock totals when loading a game. When the server blocks Hardcore, the game switches to Casual for the session and shows a warning. Achievement and warning banners now queue and dismiss reliably ([1aa8010](https://github.com/Ahmed-Abousaif/Omnidroid/commit/1aa80106941efa7b67648a779efd7ef54eb93af5)).
- Reduced exported save ZIP sizes by excluding generated shader caches from Azahar, Cemu, Citra, Dolphin, and PSP save folders ([8517d18](https://github.com/Ahmed-Abousaif/Omnidroid/commit/8517d18c8829dc158c0354a725e9e41ac09a9a29)).
- Kept the phone screen available for the Samsung DeX touchpad when Omnidroid is running on an external display ([#135](https://github.com/Ahmed-Abousaif/Omnidroid/pull/135)).

### v3.5.0

- Added RetroAchievements integration via a dedicated pure-C `rcheevos` engine (`omni_ra` / `omnidroid-ra`) with token-based login, Hardcore Mode enforcement, Encore/Spectator/Unofficial modes, leaderboards, Rich Presence, customizable unlock overlays with synthesized chimes, offline achievement caching, compact **Game Details -> Achievements** and in-game **Achievements** views, and a dedicated **Retro Achievements** tab in Profile ([#98](https://github.com/Ahmed-Abousaif/Omnidroid/pull/98), [#21](https://github.com/Ahmed-Abousaif/Omnidroid/issues/21)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif), [@Deus0](https://github.com/Deus0))
- Added Sega Saturn emulation via YabaSanshiro, 3DO via Opera, and Atari Jaguar cartridge emulation via Virtual Jaguar.
- Added Philips CD-i (Beta) via OpenCDi on ARM64/ARMv7, with Green Book disc detection, CD-i touch controls, imported Mono-I BIOS/DVC support, metadata and per-game saves ([#127](https://github.com/Ahmed-Abousaif/Omnidroid/issues/127)).
- Added Sega SG-1000 emulation via Gearsystem, also selectable for Master System and Game Gear ([#109](https://github.com/Ahmed-Abousaif/Omnidroid/issues/109)).
- Added ColecoVision via Gearcoleco, Commodore 64 via VICE x64, Apple II via AppleWin, and separate MSX and MSX2 systems via fMSX, completing ten additional systems using nine new cores.
- Added Atari 5200 emulation via a5200 and Atari 8-bit (400/800/XL/XE) emulation via Atari800.
- Downloads and verifies Saturn, ColecoVision, and MSX/MSX2 firmware from versioned OmnidroidCores assets and repairs missing or corrupt files from the local cache.
- Added opt-in rewind on supported classic Libretro systems, bounded to 48 MiB and up to 30 seconds of history, with a compact hold-to-rewind touch control and Hardcore restrictions (_u/bboy_3431_).
- Added a 1×/2× speed toggle and moved fast-forward and rewind onto the touch pads, resolving the 3DS R-button overlap. Both controls follow the selected Gray, Accent, or Black pad design and opacity ([#131](https://github.com/Ahmed-Abousaif/Omnidroid/pull/131)) ([@mlnchlc](https://github.com/mlnchlc)).
- Added Libretro cheat downloads and manual code management on verified cores, with full-name search followed by a retry without parenthesized text, region/version selection when needed, compact enabled/available totals and rows, filtering, editing, disable-all, red delete controls, and Hardcore enforcement (_u/madzleng_).
- Fixed missing save slots with custom save folders, including imported Lemuroid states. Switching between app storage and a custom folder now verifies autosaves, manual states, and thumbnails before removing the originals.
- Moved PS2 memory cards into the saves folder for import, backup, and sync after play, with automatic migration that preserves the original cards ([#87](https://github.com/Ahmed-Abousaif/Omnidroid/pull/87)) ([@mlnchlc](https://github.com/mlnchlc)).
- Added native 7z streaming extraction and integrated `.7z` archives into library scanning, ROM identification, external launches, and game loading, including companion files for disc images ([#100](https://github.com/Ahmed-Abousaif/Omnidroid/pull/100)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif)).
- Enabled all four controller ports for GameCube and Wii games in Dolphin.
- Enabled Azahar's disk shader cache by default, made Vulkan the default for 3DS on devices with Vulkan 1.1 or later, and kept OpenGL as the fallback. Fixed the Accurate multiplication setting and removed unsupported Citra options ([#106](https://github.com/Ahmed-Abousaif/Omnidroid/pull/106), [#123](https://github.com/Ahmed-Abousaif/Omnidroid/pull/123)) ([@mlnchlc](https://github.com/mlnchlc)).
- Corrected an audio timing mismatch that could cause crackling in Game Boy, Game Boy Color, and Game Boy Advance games using Gambatte or mGBA.
- Allowed games with installed cores to launch during library scans or unrelated core downloads. Launches still wait for active save syncs to finish ([#124](https://github.com/Ahmed-Abousaif/Omnidroid/pull/124)) ([@mlnchlc](https://github.com/mlnchlc)).
- Kept games paused while reopening the in-game menu after returning from the background, replaced orphaned game processes before starting another session, serialized background saves on the emulation thread, and preserved pause state across Vulkan surface recreation.
- Added automatic missing/broken cover checks under Library settings, grouped repair results, the library search field with a missing count, and no automatic search focus; added a Google Images picker alongside local files, Libretro thumbnails, and IGDB, plus a wider, denser Find & Match dialog.
- Made online metadata and artwork lookup automatic when configured, with an option to limit background artwork downloads to unmetered connections.
- Improved IGDB matching and refreshed the README and companion website to list all 44 supported systems individually, including separate MSX and MSX2 entries. Grouped the README table by manufacturer.
- Preserved original device filenames and display titles in catalog requests, including distinct names that share the same normalized lookup key.
- Grouped in-game actions under Saves, Session, RetroAchievements, Gameplay, Controls, and Emulation, with separate standard and advanced options in Emulator settings.
- Made the Console view Start, favorite, and settings buttons reachable with a controller, with focus rings and navigation between the carousel, actions, and console bar ([#107](https://github.com/Ahmed-Abousaif/Omnidroid/pull/107)) ([@mlnchlc](https://github.com/mlnchlc)).
- Kept the controller dock highlight aligned with the selected console, entered the dock on the active filter, and improved focus retention when moving between the dock and games or cycling consoles with equal game counts ([#108](https://github.com/Ahmed-Abousaif/Omnidroid/pull/108)) ([@mlnchlc](https://github.com/mlnchlc)).
- Made the first D-pad press after using touch focus the Library games or open menu while honoring modal dialogs and search focus ([#122](https://github.com/Ahmed-Abousaif/Omnidroid/pull/122)) ([@mlnchlc](https://github.com/mlnchlc)).
- Kept controller focus inside the Library sort menu, added B and X shortcuts to close it, and returned focus to the Sort button when it closes ([#121](https://github.com/Ahmed-Abousaif/Omnidroid/pull/121)) ([@mlnchlc](https://github.com/mlnchlc)).
- Kept controller focus on the current game when pressing Right at the edge of the Library grid or list ([#110](https://github.com/Ahmed-Abousaif/Omnidroid/pull/110)) ([@mlnchlc](https://github.com/mlnchlc)).
- Added independent one- and two-column zoom for the landscape Library list using the slider, pinch gestures, or controller triggers, while portrait keeps one column ([#102](https://github.com/Ahmed-Abousaif/Omnidroid/pull/102)) ([@mlnchlc](https://github.com/mlnchlc)).
- Hid game titles at the middle and smallest Library grid zooms to keep covers uncluttered in portrait and landscape ([#101](https://github.com/Ahmed-Abousaif/Omnidroid/pull/101)) ([@mlnchlc](https://github.com/mlnchlc)).
- Unified Continue and favorite markers with shared pills and added favorite badges to grid covers ([#103](https://github.com/Ahmed-Abousaif/Omnidroid/pull/103)) ([@mlnchlc](https://github.com/mlnchlc)).
- Removed the duplicate last-played game from All Games while its Continue tile is pinned, preserving normal search, console, and favorites results ([#104](https://github.com/Ahmed-Abousaif/Omnidroid/pull/104)) ([@mlnchlc](https://github.com/mlnchlc)).
- Moved Startup screen and the landscape console bar toggle to Display settings, and grouped Library settings under Folder & scanning, Artwork, and Maintenance.
- Made Library top bar pill heights, button sizing, and text sizes consistent ([#99](https://github.com/Ahmed-Abousaif/Omnidroid/pull/99)) ([@mlnchlc](https://github.com/mlnchlc)).
- Matched top bar button spacing from the screen edge to the bottom console bar across screen sizes and UI scales ([#105](https://github.com/Ahmed-Abousaif/Omnidroid/pull/105)) ([@mlnchlc](https://github.com/mlnchlc)).
- Added distinct Library controller icons for Sega Saturn, 3DO, Atari Jaguar, Atari 5200, and ColecoVision.
- Removed the extra headers from the Sessions and Consoles tabs in Profile.
- Split the Library screen into smaller components, removed unused code, and shared controller focus, zoom, and layout logic across Library views ([#130](https://github.com/Ahmed-Abousaif/Omnidroid/pull/130)) ([@mlnchlc](https://github.com/mlnchlc)).
- Added regression tests for save-sync decisions, Library background work and required-core selection, console filter cycling and dock contents, startup views, and core settings ([#116](https://github.com/Ahmed-Abousaif/Omnidroid/pull/116), [#117](https://github.com/Ahmed-Abousaif/Omnidroid/pull/117), [#125](https://github.com/Ahmed-Abousaif/Omnidroid/pull/125), [#126](https://github.com/Ahmed-Abousaif/Omnidroid/pull/126)) ([@mlnchlc](https://github.com/mlnchlc)).
- Added a GitHub Actions workflow that runs JVM unit tests for the app, shared module, and Play extension on pushes and pull requests to `master` ([#128](https://github.com/Ahmed-Abousaif/Omnidroid/pull/128), [#120](https://github.com/Ahmed-Abousaif/Omnidroid/issues/120)) ([@mlnchlc](https://github.com/mlnchlc)).
- Rebuilt the bundled LibretroDroid AAR from the pinned source so builds using the bundled library compile and the release workflow can verify its revision ([#132](https://github.com/Ahmed-Abousaif/Omnidroid/pull/132), [#129](https://github.com/Ahmed-Abousaif/Omnidroid/issues/129)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif)).

### v3.2.0

- Added PlayStation 3 emulation via an integrated ARMSX3 engine (Android 13+, ARM64, Vulkan), supporting ISO and extracted-folder games, firmware/PKG/license imports, 15 graphics settings, manual snapshot slots, quick saves, and native save-folder archiving ([#88](https://github.com/Ahmed-Abousaif/Omnidroid/pull/88), [#83](https://github.com/Ahmed-Abousaif/Omnidroid/issues/83)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif), [@Deus0](https://github.com/Deus0))
- Added Sega 32X emulation via PicoDrive (`.32x`, `.bin`, `.gen`, `.md`, `.smd`, and `.zip`) with two 6-button controller ports, fixed SMD bank checksums, and made PicoDrive selectable alongside Genesis Plus GX for Genesis and Sega CD ([#93](https://github.com/Ahmed-Abousaif/Omnidroid/pull/93), [#89](https://github.com/Ahmed-Abousaif/Omnidroid/issues/89)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif), [@102hedgehog](https://github.com/102hedgehog))
- Automatically installs and verifies required Europe, Japan, and USA Sega CD BIOS files through core support assets so firmware survives rescans and repairs missing or corrupt copies from cache ([#92](https://github.com/Ahmed-Abousaif/Omnidroid/pull/92), [#91](https://github.com/Ahmed-Abousaif/Omnidroid/issues/91)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif))
- Added local-first metadata and artwork enrichment with IGDB fallback via `omnidroid.site` when local databases and Libretro thumbnails have no match, persisting accepted matches and cover art across rescans and restarts ([#90](https://github.com/Ahmed-Abousaif/Omnidroid/pull/90)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif))
- Always fall back to the official `libretro-thumbnails` GitHub repository when `thumbnails.libretro.com` fails or misses before consulting IGDB ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif))
- Preserved manual and curated game matches across library rescans ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif))
- Fixed a crash when choosing a custom save folder ([#79](https://github.com/Ahmed-Abousaif/Omnidroid/issues/79)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif), [@raycke1234-spec](https://github.com/raycke1234-spec))
- Organized custom save folder saves (`saves/<Console>/...`), save states (`states/<Console>/<core>/...`), and state previews (`state-previews/<Console>/<core>/...`) into per-console subfolders while keeping existing legacy saves compatible and safely migrated ([#94](https://github.com/Ahmed-Abousaif/Omnidroid/pull/94), [#84](https://github.com/Ahmed-Abousaif/Omnidroid/issues/84)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif), [@NinFanBoyFTW](https://github.com/NinFanBoyFTW))
- Enabled all four controller ports for Nintendo 64 games so multiplayer works with two or more physical controllers ([#86](https://github.com/Ahmed-Abousaif/Omnidroid/issues/86)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif), [@raycke1234-spec](https://github.com/raycke1234-spec))
- Added a "Reinstall app" option in the GitHub updater dialog when already on the latest release ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif))
- Added per-controller and per-orientation virtual pad opacity control in the touch-controls editor with global controller opacity fallback ([#85](https://github.com/Ahmed-Abousaif/Omnidroid/pull/85)) ([@SykikXO](https://github.com/SykikXO), [@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif))
- Highlighted controller-focused games in Library Grid and List views with the Console view's accent selection glow and outline, drawing above neighboring items ([#81](https://github.com/Ahmed-Abousaif/Omnidroid/pull/81)) ([@mlnchlc](https://github.com/mlnchlc))
- Moved controller focus into open game and library menus (including touch-opened menus on first D-pad press) and kept D-pad navigation inside until Back or Close ([#82](https://github.com/Ahmed-Abousaif/Omnidroid/pull/82)) ([@mlnchlc](https://github.com/mlnchlc))
- Prevented Settings slider rows from retaining a focus highlight in touch mode and kept focus on the row instead of the inner slider for clean D-pad navigation ([#80](https://github.com/Ahmed-Abousaif/Omnidroid/pull/80)) ([@mlnchlc](https://github.com/mlnchlc))

### v3.1.0

- Upgraded on-screen touch controls to Omnidroid PadKit for smoother, more reliable touch gameplay
- Fixed virtual buttons and analog sticks getting stuck when lifting fingers, cancelling touches, changing settings, or turning off tilt controls
- Improved touch vibration feedback with live intensity adjustment, instant muting, and broader compatibility across older devices
- Fixed analog-style D-pads to immediately follow 4-way, 8-way, and dead-zone settings while held, providing smoother and more accurate directional control
- Streamlined the touch control library for faster performance, lighter resource usage, and full compatibility with Android 7.0 and up
- Optimized touch input processing to eliminate input lag, prevent dropped presses, and improve battery life during gameplay
- Significantly reduced memory usage and stutter when holding multiple buttons or using multi-finger touch controls ([PadKit performance details](https://github.com/Ahmed-Abousaif/Omnidroid-padkit/blob/da4a1c12a69eeb744217624c4ee7496b07a12700/README.md#performance-results))
- Improved on-screen button layouts and touch hit detection, preventing missed touches when sliding between overlapping buttons
- Added extensive automated testing for touch, tilt, and button inputs across supported Android versions for greater overall stability
- Redesigned the game loading screen with game cover art, console name, and a sleek animated progress bar
- Fixed core download progress bars glitching or resetting when rotating the device
- Gamepad shortcuts for Quick Save, Quick Load, and Fast Forward are now visible in Settings even when unassigned, making them easier to discover and configure ([#40](https://github.com/Ahmed-Abousaif/Omnidroid/pull/40)) ([@mlnchlc](https://github.com/mlnchlc))
- Added a 4-way screen layout toggle for Nintendo DS and 3DS (dual, swapped dual, top only, bottom only) with a configurable gamepad shortcut, keeping your layout intact across screen rotations ([#41](https://github.com/Ahmed-Abousaif/Omnidroid/pull/41)) ([@mlnchlc](https://github.com/mlnchlc))
- DS and 3DS single-screen modes now fill the screen in landscape, and the touchscreen stays responsive even while holding on-screen buttons ([#42](https://github.com/Ahmed-Abousaif/Omnidroid/pull/42)) ([@mlnchlc](https://github.com/mlnchlc))
- Removed the dark background panels behind DS and 3DS controls in landscape for an unobstructed view of the game ([#43](https://github.com/Ahmed-Abousaif/Omnidroid/pull/43)) ([@mlnchlc](https://github.com/mlnchlc))
- Fixed visual glitches and corrupted frames in Vulkan games when changing screen orientation or resolution ([#44](https://github.com/Ahmed-Abousaif/Omnidroid/pull/44)) ([@mlnchlc](https://github.com/mlnchlc))
- Changing the graphics renderer during gameplay now safely takes effect on the next launch with a notice, avoiding crashes and protecting your unsaved progress ([#45](https://github.com/Ahmed-Abousaif/Omnidroid/pull/45)) ([@mlnchlc](https://github.com/mlnchlc))
- Fixed build errors caused by duplicate runtime libraries and missing audio build templates ([#39](https://github.com/Ahmed-Abousaif/Omnidroid/pull/39), [#44](https://github.com/Ahmed-Abousaif/Omnidroid/pull/44)) ([@mlnchlc](https://github.com/mlnchlc))
- Fixed controller navigation issues in the game and library side menus ([#50](https://github.com/Ahmed-Abousaif/Omnidroid/pull/50)) ([@mlnchlc](https://github.com/mlnchlc))
- Stopped gamepad shortcut notifications repeatedly appearing after rotating the screen ([#51](https://github.com/Ahmed-Abousaif/Omnidroid/pull/51)) ([@mlnchlc](https://github.com/mlnchlc))
- Restored automated code quality checks in development builds ([#48](https://github.com/Ahmed-Abousaif/Omnidroid/pull/48)) ([@mlnchlc](https://github.com/mlnchlc))
- Added confirmation dialogs before restarting a game, loading a state, or overwriting a save, with empty slot indicators and an option to disable prompts in Saves settings ([#53](https://github.com/Ahmed-Abousaif/Omnidroid/pull/53)) ([@mlnchlc](https://github.com/mlnchlc))
- Enhanced gamepad mapping with button conflict options (Swap, Replace, Cancel), single-key shortcuts, clear buttons, reset confirmations, and disconnected controller notices ([#54](https://github.com/Ahmed-Abousaif/Omnidroid/pull/54)) ([@mlnchlc](https://github.com/mlnchlc))
- Improved game cover art display: custom covers keep their original proportions without cropping, with sharper images in the carousel and high-resolution art in Game Details ([#55](https://github.com/Ahmed-Abousaif/Omnidroid/pull/55)) ([@mlnchlc](https://github.com/mlnchlc))
- Added helpful empty-library screens with quick-action buttons when no games, folders, favorites, or search results are found, and added cover management directly to Game Details ([#56](https://github.com/Ahmed-Abousaif/Omnidroid/pull/56)) ([@mlnchlc](https://github.com/mlnchlc))
- Cleaned up Settings UI: clearer reset warnings, visible numbers on sliders (tilt sensitivity, graphics quality), and visual fixes for Light Mode ([#57](https://github.com/Ahmed-Abousaif/Omnidroid/pull/57)) ([@mlnchlc](https://github.com/mlnchlc))
- Improved readability and accessibility with higher-contrast text, cleaner Light Mode accents, TalkBack screen reader labels, and adaptive controller hint bars ([#58](https://github.com/Ahmed-Abousaif/Omnidroid/pull/58)) ([@mlnchlc](https://github.com/mlnchlc))
- Made library browsing noticeably faster and smoother by preloading cover art and reducing disk access while scrolling ([#59](https://github.com/Ahmed-Abousaif/Omnidroid/pull/59)) ([@mlnchlc](https://github.com/mlnchlc))
- Added custom save folder support in Saves settings to store in-game saves and save states in any local or network/cloud folder, with safe data migration and offline backup sync ([#65](https://github.com/Ahmed-Abousaif/Omnidroid/pull/65), [#61](https://github.com/Ahmed-Abousaif/Omnidroid/issues/61)) ([@Ahmed-Abousaif](https://github.com/Ahmed-Abousaif))
- Added an option in Library settings to disable automatic library scanning when launching the app or returning from a game, speeding up launch times for large collections ([#63](https://github.com/Ahmed-Abousaif/Omnidroid/pull/63)) ([@SykikXO](https://github.com/SykikXO))
- Improved physical controller responsiveness: analog stick tilts register cleanly one step at a time, holding shoulder buttons or sticks scrolls continuously, and menu focus remains stable ([#60](https://github.com/Ahmed-Abousaif/Omnidroid/pull/60)) ([@mlnchlc](https://github.com/mlnchlc))
- Expanded button scaling in Display settings from 80% up to 140%, letting you shrink buttons for more screen room or enlarge them for easier tapping ([#66](https://github.com/Ahmed-Abousaif/Omnidroid/pull/66)) ([@mlnchlc](https://github.com/mlnchlc))
- Added an option in Library settings to place the console bar at the bottom in landscape mode (Switch-style layout), with responsive adjustments to keep titles and view buttons clearly visible ([#67](https://github.com/Ahmed-Abousaif/Omnidroid/pull/67)) ([@mlnchlc](https://github.com/mlnchlc), _u/calm_drink_)
- Added an Accent Color setting in Display settings with 9 vibrant color choices that theme highlights, focus rings, switches, sliders, and battery indicators ([#68](https://github.com/Ahmed-Abousaif/Omnidroid/pull/68)) ([@mlnchlc](https://github.com/mlnchlc))
- Replaced multi-step popup dialogs with one-tap inline choices for quick settings like Theme, Display Filter, and Touch Feedback ([#70](https://github.com/Ahmed-Abousaif/Omnidroid/pull/70)) ([@mlnchlc](https://github.com/mlnchlc))
- Added an on-screen gamepad color option in Controls settings to match virtual controller buttons to your chosen accent color while keeping clear transparency ([#71](https://github.com/Ahmed-Abousaif/Omnidroid/pull/71)) ([@mlnchlc](https://github.com/mlnchlc))
- In-game menus and game detail menus now open from the bottom as convenient bottom sheets in portrait mode, keeping the game visible above ([#73](https://github.com/Ahmed-Abousaif/Omnidroid/pull/73)) ([@mlnchlc](https://github.com/mlnchlc))
- Refined controller focus rings to draw cleanly inside buttons and cards, preventing outlines from being cut off by screen edges or adjacent cards ([#74](https://github.com/Ahmed-Abousaif/Omnidroid/pull/74)) ([@mlnchlc](https://github.com/mlnchlc))
- Added TV safe-area margins on Android TV and Google TV to prevent screen edges, the top bar, and the console bar from being cut off by display overscan ([#75](https://github.com/Ahmed-Abousaif/Omnidroid/pull/75)) ([@mlnchlc](https://github.com/mlnchlc))
- Improved controller navigation in Settings: opening a section lands directly on the active tab, and Up/Down movement stays within the current page in landscape ([#77](https://github.com/Ahmed-Abousaif/Omnidroid/pull/77)) ([@mlnchlc](https://github.com/mlnchlc))
- Fixed controller focus highlights on slider rows in Settings so it's always clear which slider is currently selected ([#78](https://github.com/Ahmed-Abousaif/Omnidroid/pull/78)) ([@mlnchlc](https://github.com/mlnchlc))
- Added an official Discord community link to the About screen and README
- Polished landscape carousel card sizes and spacing to make game titles and details clearer

### v3.0.0

- Rebuilt extra-display detection and output for dual-screen handhelds and compatible TVs, with an Omnidroid welcome screen, per-display controls, safe lifecycle handling, and a lightweight single-screen path that starts the display coordinator only when needed
- Rebuild the Consoles page to be the hub for managing installed emulators and game databases and assets and to help manage/update them
- Updated Nintendo Switch emulation to include Eden's latest fixes and improvements
- Added more save slots per game and an Autosave option in the Load State menu, where save states are supported
- Redesigned Wii U (Cemu) dual view in landscape with the TV above a centered GamePad at half the width and height; the on-screen button toggles directly between TV and dual view, with touch mapped to the displayed GamePad
- Fixed duplicated TV/GamePad output for Wii U by preserving separate screen images, and added automatic phone keyboard support for in-game text entry, editing, and Done confirmation
- Added button UI scaling for the library interface in Settings > Display, featuring a live mock library preview that scales the console, library, and favorites buttons, the view mode toggle, search bar, and top utility buttons up to 25% larger across 5 discrete increments
- Added clearer save/load errors and options to retry or quit without saving if a save fails
- Fixed Library crashing (tested 100,000 games) by Rebuilding Grid/List with bounded paging and correctly sized covers; fixed paging-key collisions and Continue-cover layout loops
- Redesigned the profile with divider-based sections, a compact landscape rail, a denser console grid, and day-grouped session history with game-detail shortcuts
- Standardized Settings and both side menus with reusable components and nested navigation; removed duplicate code, simplified Appearance actions, and matched dark-mode menu backgrounds
- **Overhauled Vulkan Rendering Pipeline**:
  - **Asynchronous Presentation**: Decoupled presentation to a background worker thread, running CPU emulation and GPU presents in parallel for higher sustained FPS in heavy 3D titles (PS2, GameCube/Wii, Wii U, 3DS, PSP)
  - **Eliminated VSYNC Stalls**: Removed presentation lock contention, preventing background GPU worker threads (Dolphin Video, PS2 MTGS, Cemu Latte) from freezing while waiting on Android VSYNC
  - **Massive Gains for ARM Mali & Immortalis**: Drastically boosts performance on MediaTek Dimensity, Google Tensor, and Exynos devices by eliminating Mali's 30 FPS VSYNC lock, bypassing costly on-chip tile clears, and unlocking native ARM in-tile blending
  - **Hardware-Accelerated Core Features**: Enabled native GPU blending, queries, and texture extensions (`dualSrcBlend`, `logicOp`, `geometryShader`, `wideLines`, BC/ASTC compression), unlocking Dolphin TEV blending & bounding boxes, PPSSPP wide lines, and PS2 alpha effects
  - **Cooler Gaming & Battery Savings**: Suppressed duplicate frame draws on 30 FPS games running on 60Hz/120Hz screens, cutting up to 50% wasted GPU workloads and thermal throttling across all 3D consoles
  - **Mobile GPU Bandwidth Optimizations**: Added dynamic rendering with tile memory bypass and Qualcomm UBWC texture decompression for lower power draw on Adreno and Mali SoCs
  - **Stutter-Free Push Descriptors**: Switched to native Vulkan push descriptors, eliminating CPU memory allocations and micro-stutters during frequent render target and resolution switching
  - **VRR & LTPO Display Matching**: Dynamically syncs variable refresh rate screens (Samsung, Pixel, OnePlus) directly to native game refresh rates (50Hz PAL, 60Hz NTSC, 30Hz)

### v2.6.5

- Removed the library rotation lock button; the app now rotates automatically and supports full flipping
- Added in-app update checker: Play flexible updates for the Play build, and GitHub Releases download/install for the free build (_u/ClearWolverine7_)
- Reordered Settings for clearer mobile and TV/controller use: Library-first with maintenance tools, Emulation vs Advanced split, and Controls grouped for on-screen, rumble, and gamepads
- Fixed Wii U (Cemu) controls dropping under heavy 3D load by shipping Cemu libretro v0.1.1 with thread-safe input and non-blocking Vulkan present

### v2.6.0

- Added Nintendo Switch emulation support via Eden with native Vulkan acceleration, docked/handheld modes, resolution scaling, in-game asynchronous shaders toggle, touch/gamepad controls, and prod.keys & optional system firmware import
- Added multi-tier save and state migration from Lemuroid: automatic 1-tap migration when accessible on device (with live save/state count detection), uncompressed folder import via SAF, lenient ZIP backup import, and in-app migration guide (_u/Kwametoure1_)
- Unified Saves & Backup settings across all builds (GitHub free and Google Play), adding local storage calculation, conflict resolution, and SAF folder import
- Added frontend intent support to launch games directly from frontends like Daijishō, Pegasus, and Beacon (ES-DE WIP)
- Added "Open with" file manager support for ROM files and zip archives, with automatic console detection and instant booting without prior library scanning
- Added Android TV Leanback launcher integration and home screen preview channels for recently played games
- Added a console library view, with a cover carousel in portrait and the selected game's cover, title, and start actions in landscape ([#17](https://github.com/Ahmed-Abousaif/Omnidroid/issues/17)) (_Deus0_)
- Added library sorting by name, console, recently played, and favorites, plus a button to play a random game
- Added light mode with a cool gray chrome theme; switch under Display settings (library, settings, profile, and game menus follow the theme; in-game view and gamepad binding stay dark) ([#33](https://github.com/Ahmed-Abousaif/Omnidroid/issues/33)) (_Deus0_)
- Fixed GameCube and Wii `.rvz` games crashing on launch by opening them from a real file instead of the virtual filesystem ([#19](https://github.com/Ahmed-Abousaif/Omnidroid/issues/19)) (_Deus0_)
- Fixed PlayStation 2 BIOS downloads not installing, and a failed download is shown in BIOS settings
- Fixed the d-pad analog emulation up-down flipped issue (_u/Separate-Bluebird30_)
- The game settings sidebar shows the full title and the cover without cropping
- Library chrome and in-game controls sit closer to display cutouts
- Removed RAWG support given it's not a method that fits the goals of this app

### v2.5.4

- Fixed missing box art when a console database name does not match the Libretro thumbnail filename ([#26](https://github.com/Ahmed-Abousaif/Omnidroid/issues/26)) (_Deus0_)
- PlayStation 2 BIOS follows the game region, and USA, Europe, or Japan can be chosen in settings ([#25](https://github.com/Ahmed-Abousaif/Omnidroid/issues/25)) (_Deus0_)
- Fixed Nintendo DS and 3DS game screen size in landscape ([#28](https://github.com/Ahmed-Abousaif/Omnidroid/issues/28)) (_Deus0_)
- Fixed Atari 7800 and PC Engine games not being detected, because `.a78` and `.pce` files were skipped during scanning ([#29](https://github.com/Ahmed-Abousaif/Omnidroid/issues/29)) (_Deus0_)

### v2.5.0

- Added customizable startup screen (launch directly into All Games, Favorites, or a chosen console)
- Added analog stick to D-pad directional routing on retro consoles
- Added N64 16:9 widescreen support (_u/SideEffect07_)
- Added compact adaptive layout & square screen scaling for 3.5" handhelds and 1:1 displays (_u/keithitreal_)
- Added in-game screen positioning (_u/GhiStale_)
- Fixed portrait startup flicker
- Add PS1/SNES aspect ratio & scaling
- Add real-time in-game refresh
- remove DeSmuME
- Added in-app "Fix Match / Search Box Art" dialog
- Smarter game matching with token-fuzzy search and franchise alias resolution & smart punctuation recovery
- Added "Pre-cache All Covers" in Advanced Settings for offline library artwork browsing
- Overhauled console database slices: ~47% smaller file sizes, deduplicated entries, and faster on-device lookups
- Added virtual controller opacity setting for on-screen pads
- Kept on-screen pads, sidebars, and top chrome clear of display cutouts (camera, sensors, etc.) in landscape (_u/-BMX-_)
- Modernized the Vulkan renderer for smoother frame pacing, reduced thermal throttling, and stutter-free shader execution on mobile GPUs.
- Fixed Immersive mode dynamic background coloring across OpenGL ES 3 mobile GPUs ([#8](https://github.com/Ahmed-Abousaif/Omnidroid/issues/8)) (_u/-BMX-_)
- Extended vertical gamepad positioning range in portrait mode to allow centered controls ([#11](https://github.com/Ahmed-Abousaif/Omnidroid/issues/11)) (_uiro1_)
- Added 3DS .zcci/.cxi scanning ([#16](https://github.com/Ahmed-Abousaif/Omnidroid/issues/16)) (_Deus0_)
- Added PS2 regional BIOS fallback ([#18](https://github.com/Ahmed-Abousaif/Omnidroid/issues/18)) (_Deus0_)
- Added safe zip ROM extraction ([#14](https://github.com/Ahmed-Abousaif/Omnidroid/issues/14)) (_Deus0_)
- Fixed PSP .chd disc booting by disabling virtual file system routing for PPSSPP ([#20](https://github.com/Ahmed-Abousaif/Omnidroid/issues/20)) (_Deus0_)
- Fixed Dreamcast (Flycast) black screen under OpenGL ES by isolating frontend context state ([#15](https://github.com/Ahmed-Abousaif/Omnidroid/issues/15)) (_yurix_)
- Fixed Nintendo 3DS touch screen input by routing secondary pointer gestures to the lower display ([#9](https://github.com/Ahmed-Abousaif/Omnidroid/issues/9)) (_vermahardik735_)
- Added landscape dual-screen layout options (Side-by-Side, Top-Bottom, Single Screen) for Nintendo 3DS ([#10](https://github.com/Ahmed-Abousaif/Omnidroid/issues/10)) (_vermahardik735_)
- Fixed arcade detection failure by resolving renamed archives via title and member CRC matching and aliasing driver names at launch ([#23](https://github.com/Ahmed-Abousaif/Omnidroid/issues/23)) (_Deus0_)

### v2.4.1

- Added Portrait layout mode and compact List view alongside Grid view (_u/Kwametoure1_, _u/AfroKenTheAfroDog_, _u/Fat_Stacks1_, _u/JungleRollers_)
- Migrated settings screen to portrait view and enhanced list view navigation

### v2.4.0

- Revised ROM scraping with content-based header scanning and modular title database slices (_u/keithitreal_)
- Added unrecognized files inspector and database slice management UI

### v2.2.0

- Added Nintendo Wii U support via Cemu
- Upgraded PS2 emulation core to ARMSX2 with OpenGL, Vulkan, and Software renderers (_u/RobinRelique_, _u/MatheusWillder_)
- Added Sega Dreamcast support via Flycast (_u/dogwater80085_, _u/milosmisic89_)

### v2.1.0

- Custom native engine fork (`omni-libretrodroid`) with Vulkan hardware acceleration
- Fixed MSU-1 ROM support (_u/Rent_Careless_)
- Fixed PSP CHD file detection (_u/Sans_2093_)
- Fixed menus that required touchscreen when using a controller (_u/Sans_2093_)
- Fixed missing automatic cover art on some consoles (_u/Sans_2093_)
- Fixed settings sidebar scroll (_u/Shitandroidowner_)

### v2.0.x

- Added Nintendo 3DS (Azahar / Citra) and GameCube / Wii (Dolphin) emulation
- Added quick dual-to-single screen layout toggle and hide virtual buttons for DS and 3DS
- Fixed 3DS touch button positioning (_u/RiverSorry2643_)
- Fixed screen dimming when leaving a game (_u/pulin_o_burrin_)

---

## In progress

- **Adobe Flash game support.** Play `.swf` games directly in Omnidroid using a built-in emulator or compatible runtime. ([#144](https://github.com/Ahmed-Abousaif/Omnidroid/issues/144), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- **Individual touch button customization.** Move each button anywhere on the screen and independently resize, recolor, hide, or remove it for the current game. ([#144](https://github.com/Ahmed-Abousaif/Omnidroid/issues/144), [#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))
- **Custom virtual buttons and combinations.** Create, edit, and delete multiple custom buttons per game. Open the button selector by long-pressing a custom button or using a Customize control, then assign one input or a simultaneous combination such as R + B. ([#144](https://github.com/Ahmed-Abousaif/Omnidroid/issues/144), [#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm))

---

## Up next

From [#191](https://github.com/Ahmed-Abousaif/Omnidroid/issues/191), reported by [@ziyadmagdy4-lgtm](https://github.com/ziyadmagdy4-lgtm). Tick an item when it lands, then move it to **Completed** under its release.

**Bugs**

- [ ] Moving objects leave ghost trails at 0.5x speed. Probably fixed by [#193](https://github.com/Ahmed-Abousaif/Omnidroid/pull/193) and [omni-libretrodroid#15](https://github.com/Ahmed-Abousaif/omni-libretrodroid/pull/15); needs checking on a phone.
- [ ] Achievements don't load in some games, such as Mega Man X, Mario RPG, and Castlevania titles. The app now says why and retries ([#219](https://github.com/Ahmed-Abousaif/Omnidroid/pull/219)), but these games still need testing with a signed-in account.
- [ ] Rapid button presses for one to two minutes can, rarely, freeze and reboot the phone. Also seen in Lemuroid (Realme C53, Android 14). Vibration is now limited to reduce the risk ([#217](https://github.com/Ahmed-Abousaif/Omnidroid/pull/217)), but the cause isn't confirmed.

**Features**

- [ ] Long-press **Show All** to choose which systems appear.
- [ ] Optional automatic achievement downloads, with system selection, an estimated size, and a permission prompt.
- [ ] Small icons beside settings and control-editing options.
- [ ] Keep the phone's navigation and hardware buttons usable in menus and while browsing games.
- [ ] More frontend themes and layouts.

---

## Other open items

- Netplay (paused for now). The simplest start is same Wi-Fi play on NES, SNES, and Mega Drive.
- libarchive update check: a scheduled CI job that compares the vendored libarchive version in `omnidroid-rar` with the latest upstream release and opens an issue when they differ. Releases that fix the RAR or RAR5 readers are security updates, because the app opens archives downloaded from anywhere.
- Two-way launcher & intent integration: launch Omnidroid games from external frontends, and launch standalone emulator apps (such as Winlator for PC emulation) from Omnidroid for unsupported systems (_u/Jeno_Jodi_, _u/Ok_Cartoonist_1737_)
- Google Play Store release (closed testing) (_u/Kwametoure1_)
  - [ ] Google Play upload automation with fastlane: check the service account key, upload the listing, upload a `playDynamicRelease` bundle to internal testing, and promote it to closed testing. An earlier draft was dropped because its promote step had no target track, its README described a lane that did not exist, and it uploaded listing changes together with every build.
  - [ ] Google Play release notes for each version, named after the version code in the bundle (the `versionCode` in `omnidroid-app/build.gradle.kts` times 10, so `4000.txt` for v4.0.0) and written from the release notes.
  - [ ] New store screenshots of the current version for phones, tablets, and Android TV. Google Play rejects screenshots whose long side is more than twice the short side, so full-screen captures from tall phones need cropping or framing. Use homebrew games instead of commercial covers.
  - [ ] Store graphics exported from the original artwork: a 512 x 512 icon that fills the square, a 1024 x 500 feature graphic, and a 1280 x 720 TV banner.
  - [ ] A clearer short store description, up to 80 characters, in the same plain style as the full one.
- Upscaling / higher resolution with finer control, plus more shader options (upscaling already works for Wii / GameCube / 3DS) (_u/Mr2Sexy_, _u/Abdallah_player1_, _u/bboy_3431_)
- Custom shaders at a RetroArch-like level (_u/Due-Car-6521_)
- Pico-8 (_u/milosmisic89_, _u/Kwametoure1_)
- PSP custom texture support (needed for some English patches) (_u/DragonBane52_)
- SNES widescreen patches (_u/Le_Sairo_)
- Better touchscreen customization overall (_u/Repulsive_Cow_2470_)
- Bulk import of RetroArch game covers (migration feature planned) (_u/JungleRollers_)
- Donation option in the Play Store build (support links already exist on GitHub and in About) (_u/Tall-Average5330_)
