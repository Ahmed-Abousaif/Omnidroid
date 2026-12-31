# Omnidroid

<p align="center">
  <a href="https://github.com/Ahmed-Abousaif/Omnidroid/releases"><img src="https://img.shields.io/github/v/release/Ahmed-Abousaif/Omnidroid?style=for-the-badge&logo=android&color=3DDC84" alt="Release"></a>
  <a href="https://github.com/Ahmed-Abousaif/Omnidroid/stargazers"><img src="https://img.shields.io/github/stars/Ahmed-Abousaif/Omnidroid?style=for-the-badge&logo=github&color=FFD700" alt="Stars"></a>
  <a href="https://discord.gg/vzRWmbB5Z4"><img src="https://img.shields.io/badge/Discord-Community-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Discord"></a>
  <a href="https://github.com/Ahmed-Abousaif/Omnidroid/blob/master/COPYING"><img src="https://img.shields.io/badge/License-GPLv3-blue.svg?style=for-the-badge" alt="License: GPLv3"></a>
  <a href="https://github.com/Ahmed-Abousaif/omni-libretrodroid"><img src="https://img.shields.io/badge/Graphics-Vulkan%20%7C%20OpenGL%20ES-E63946.svg?style=for-the-badge&logo=vulkan" alt="Vulkan Hardware Acceleration"></a>
</p>

<p align="center">
  <strong>Omnidroid</strong> is a modern, landscape-first, Libretro-powered multi-console emulation platform for Android with support for <strong>45 systems</strong>. Forked from <a href="https://github.com/Swordfish90/Lemuroid">Lemuroid</a>, Omnidroid elevates mobile and handheld gaming with native <strong>Vulkan hardware acceleration</strong>, complete <strong>controller-first navigation</strong>, multi-provider <strong>cloud saves</strong>, and a built-in <strong>gamer profile & XP progression system</strong> — all packaged into a lightweight release (about 9.4 MiB for the universal APK).
</p>

<p align="center">
  <a href="#-community"><b>Community</b></a> •
  <a href="#-support-omnidroid"><b>Support</b></a> •
  <a href="#-screenshots"><b>Screenshots</b></a> •
  <a href="#-for-players-getting-started"><b>For Players</b></a> •
  <a href="#-supported-consoles--systems"><b>Supported Systems</b></a> •
  <a href="#-omnidroid-padkit"><b>PadKit</b></a> •
  <a href="#-features-deep-dive"><b>Features</b></a> •
  <a href="#-for-contributors--developers"><b>For Contributors</b></a> •
  <a href="#star-history"><b>Star History</b></a>
</p>

---

## 💬 Community

Join our official [Discord Community](https://discord.gg/vzRWmbB5Z4) to chat with players, get setup help, suggest features, and follow development announcements!

<p align="center">
  <a href="https://discord.gg/vzRWmbB5Z4"><img src="https://img.shields.io/badge/Discord-Join%20our%20Community-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Discord" height="40" /></a>
</p>

---

## ☕ Support Omnidroid

If Omnidroid helps you play, you can fuel continued development here:

<p align="center">
  <a href="https://www.buymeacoffee.com/abousaif"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me A Coffee" height="48" /></a>
  &nbsp;&nbsp;&nbsp;&nbsp;
  <a href="https://ko-fi.com/abousaif"><img src="https://storage.ko-fi.com/cdn/brandasset/v2/support_me_on_kofi_blue.png" alt="Support me on Ko-fi" height="48" /></a>
</p>

---

## 📸 Screenshots

<p align="center">
  <img src="docs/screenshots/launcher_landscape.jpg" alt="Omnidroid Handheld Landscape Launcher" width="100%" />
</p>
<p align="center">
  <em>Landscape console view with cover artwork, full game details, and quick play actions</em>
</p>

<table align="center" width="100%">
  <tr>
    <td width="31.8%" rowspan="2" align="center" valign="middle">
      <img src="docs/screenshots/library_grid_portrait.jpg" alt="Portrait Console Carousel" width="100%" /><br />
      <b>Portrait Console Carousel</b><br />
      <sub>Interactive cover flow carousel, quick Continue & live search</sub>
    </td>
    <td width="68.2%" align="center" valign="middle">
      <img src="docs/screenshots/console_management.jpg" alt="Console Selection Carousel" width="100%" /><br />
      <b>Console Carousel</b><br />
      <sub>On-demand Libretro cores & database slice downloads</sub>
    </td>
  </tr>
  <tr>
    <td width="68.2%" align="center" valign="middle">
      <img src="docs/screenshots/gamer_profile.jpg" alt="Gamer Profile & Stats" width="100%" /><br />
      <b>Gamer Profile & Stats</b><br />
      <sub>Track play hours, daily streaks, XP leveling & session history</sub>
    </td>
  </tr>
</table>

---

## ⚡ Highlights

- 🌋 **Native Vulkan & OpenGL ES Engine:** Powered by our custom [omni-libretrodroid](https://github.com/Ahmed-Abousaif/omni-libretrodroid) native C++ engine with per-system graphics API switching (Vulkan, GLES 2/3, Software) for rock-solid 60 FPS performance and reduced thermal throttling.
- 🎮 **Controller-First Navigation:** Seamless navigation across the entire app (library, search, consoles, settings, game pages) using physical gamepads with focus glow and button hint bars.
- 📱 **Handheld & Phone UI:** Fluid landscape and portrait modes with dedicated layouts for handhelds (Retroid, Odin, ANBERNIC), phones, tablets, and Android TV.
- ☀️ **Light & Dark Themes:** Switch between dark and light mode in Display settings — library, settings, profile, and game menus follow a cool gray chrome theme; in-game view and gamepad binding stay dark for play focus.
- 🚀 **Frontend & File Manager Integration:** Exported launcher activity for external frontends (Daijishō, Pegasus, Beacon) and direct "Open With" file manager launching for ROMs and archives without requiring a prior library scan.
- 📚 **Console Carousel & Library Sorting:** Dedicated console views with a portrait cover carousel, landscape details pane, flexible sorting (name, console, recently played, favorites), and random game selection.
- 🔄 **Saves Backup & Lemuroid Migration:** Multi-tier save and state migration from Lemuroid (automatic 1-tap direct migration, uncompressed folder import via SAF, and lenient ZIP backup import), plus multi-provider cloud sync (**Google Drive**, **Dropbox**, **OneDrive**) with full conflict resolution.
- 🏅 **RetroAchievements Integration:** Track achievements, leaderboards, and Rich Presence across supported Libretro cores using `rcheevos`, with Hardcore Mode enforcement, Encore/Spectator/Unofficial modes, customizable unlock overlays with synthesized chimes, offline achievement caching, and a dedicated **Retro Achievements** tab in your Profile.
- ⏪ **Rewind & Quick Speed Controls:** Opt-in rewind on supported systems, with compact hold-to-rewind and speed buttons that follow the selected Gray, Accent, or Black pad design.
- 🧩 **Cheats & Cover Repair:** Find Libretro cheats by game name, manage codes in a compact in-game list, and repair missing or broken artwork with local files, IGDB, or Google Images.
- 🏆 **Gamification & Profile System:** Earn XP from play sessions, maintain daily streaks, level up, and unlock collection badges (Collector → Enthusiast → Historian → Omnidroid Master). Browse day-grouped sessions with game-detail shortcuts, a compact console grid, and a Retro Achievements summary in separate tabs, with a dedicated profile rail in landscape.
- 📺 **Android TV & Big-Screen Integration:** Full Android TV Leanback launcher support with dynamic home screen preview channels for recently played games, plus wireless and HDMI casting.
- 🛡️ **Lightweight & 16KB Page-Aligned:** The universal release APK is about 9.4 MiB and fully aligned for Android 15+ 16KB memory page sizes. The GitHub build downloads emulator cores, their game catalogs, and managed firmware as needed.

---

## 🎮 For Players: Getting Started

### 1. Installation

Download the latest APK from the [Releases](https://github.com/Ahmed-Abousaif/Omnidroid/releases) page and install it on your Android device (Android 7.0+ / API 24+ required).

### 2. Adding ROMs

1. Launch Omnidroid and grant storage permissions when prompted.
2. Select the directory where your game ROMs are stored.
3. Omnidroid's **content-based ROM scanner** automatically identifies your games from file headers (no strict folder structure required).
4. Supported compression formats include `.zip`, `.7z`, and `.chd`.
5. **Nintendo 3DS `.cia` files** must be decrypted. Game CIAs show up in the library and play like any other 3DS game. Update and DLC CIAs don't appear as games: open the game, go to its **DLC & Updates** tab and turn them on to install them.
6. **Child CHDs** hold only what differs from a parent CHD, such as a translation. Keep both in your library folders: the child doesn't appear as a game. Open the parent's game, go to its **Child CHDs** tab and turn it on to play it in place of the original disc.

### 3. BIOS & Decryption Keys

Most retro consoles run immediately without external BIOS files. For systems that require BIOS dumps or decryption keys:

- **Nintendo Switch (Eden):** Requires `prod.keys` and supports optional System Firmware for games that require system applets or fonts (import both under **Settings → Emulation → BIOS & system files**).
- **PlayStation 2 (ARMSX2):** Compatible with USA, Europe, and Japan BIOS images.
- **Philips CD-i (Beta):** ARM64/ARMv7 devices. Add `cdi220b.rom` (recommended) or `cdi200.rom` to your scanned library for BIOS import. Digital Video titles also require `vmpega.rom`. Load `.cue`/`.bin`, `.iso`, or `.chd` discs; Dreamcast retains the `.cdi` file extension. Touch controls include pointer movement, buttons 1/2/1+2, pad speed and cursor boost.
- **Neo Geo (FBNeo):** Omnidroid installs `neogeo.zip` automatically with the FBNeo core. You can also place your own `neogeo.zip` in your games folder to use it for games in that folder.
- **Other BIOS files** (PlayStation, Nintendo DS, GBA, and more): choose **Settings → Emulation → BIOS & system files → Add BIOS files** and pick the files, or a ZIP that contains them. You can also leave them in your games folder, where a library scan finds them.

#### Setting up PS3

**Device:** Android 13 or newer, a 64-bit ARM (ARM64) CPU with the ARMv8.2 features LSE atomics, RDM, FP16 and dot-product, and Vulkan. Omnidroid checks these before starting the emulator and tells you if the device falls short.

**Firmware (required):** PS3 games need the official PS3 system update file, `PS3UPDAT.PUP`. Download it from PlayStation's website (search for "PS3 system software update"), then choose it under **Settings → Emulation → BIOS & system files → PS3 System Firmware**. The installed version is shown there.

**Games** come in three forms. Each needs something different:

| Format | How to add it | What else it needs |
| --- | --- | --- |
| **Folder** (a disc copied as files, with `PS3_GAME/PARAM.SFO`) | Put the folder in your games folder; the library scan finds it. | Nothing. |
| **ISO** disc image (`.iso`) | Put the file in your games folder. | Encrypted (Redump) ISOs need their **disc key** (`.dkey` or `.key`). The key must have the same name as the ISO, e.g. `Game.iso` and `Game.dkey`. Decrypted ISOs need nothing. |
| **PKG** package (`.pkg`, games, updates and DLC) | **BIOS & system files → Game, update or DLC (.pkg)**. Installed games appear in the library on their own. | PSN games need their **license** (`.rap`), named after the game's content ID, e.g. `UP0001-NPUB30162_00-0000000000000001.rap`. Free titles need nothing. |

Add licenses and disc keys under **BIOS & system files**: you can pick several files at once, or a ZIP of them. They're listed there afterwards, and tapping one removes it. If a game won't start because its disc key or license is missing, Omnidroid says which one and offers **Add disc key** or **Add license**; the file you pick is saved under the name the game looks for.

### 4. Controller Setup

- **Physical Gamepads:** Plug in via USB or pair via Bluetooth (Xbox, PlayStation DualShock/DualSense, Nintendo Switch Pro, 8BitDo, and integrated handheld controls). Key mappings are applied automatically.
- **Touch Controls:** On-screen virtual pads can be customized for size, position, opacity, and 4-way vs. 8-way D-Pad modes. Retro systems support routing the virtual analog stick to D-Pad inputs.

### 5. Saves, Backup & Lemuroid Migration

Under **Settings → Saves & Backup**:

- **Migrate from Lemuroid:** Move your battery saves (`.srm`) and save states (`.state`) seamlessly. If Lemuroid is detected on your device (Android ≤10, gaming handhelds, rooted devices), tap **Migrate from Lemuroid** for instant 1-tap migration. On Android 11+, use **Import from folder** or copy via PC USB using the in-app guide.
- **Backup & Folder Import:** Import uncompressed save folders from SD cards or external storage, or export/import a local `.zip` backup.
- **Cloud Saves (Play Build):** Connect **Google Drive**, **Dropbox**, or **OneDrive** for automatic cross-device synchronization and conflict management.

---

## 🕹️ Supported Consoles & Systems

Omnidroid supports **45 consoles, handhelds, and computers**:

| System                           | Console / Generation     | Emulation Core                                                                                     |
| :------------------------------- | :----------------------- | :------------------------------------------------------------------------------------------------- |
| **Nintendo Switch** _(Beta)_     | Hybrid Console (8th Gen) | [Eden](https://github.com/eden-emulator/eden)                                                      |
| **Nintendo 3DS** _(`.3ds`, `.cci`, `.cxi`, `.3dsx`, decrypted `.cia`)_ | Handheld (8th Gen) | [Azahar](https://github.com/azahar-emu/azahar) / [Citra](https://docs.libretro.com/library/citra/) |
| **Nintendo Wii U** _(Beta)_      | Home Console (8th Gen)   | [Cemu](https://github.com/cemu-project/Cemu)                                                       |
| **Nintendo Wii** _(Beta)_        | Home Console (7th Gen)   | [Dolphin](https://docs.libretro.com/library/dolphin/)                                              |
| **Nintendo GameCube**            | Home Console (6th Gen)   | [Dolphin](https://docs.libretro.com/library/dolphin/)                                              |
| **Nintendo DS (NDS)**            | Handheld (7th Gen)       | [melonDS DS](https://github.com/JesseTG/melonds-ds)                                                |
| **Nintendo 64 (N64)**            | Home Console (5th Gen)   | [mupen64plus](https://docs.libretro.com/library/mupen64plus/)                                      |
| **Game Boy Advance (GBA)**       | Handheld (6th Gen)       | [mgba](https://docs.libretro.com/library/mgba/)                                                    |
| **Game Boy Color (GBC)**         | Handheld (5th Gen)       | [gambatte](https://docs.libretro.com/library/gambatte/)                                            |
| **Game Boy (GB)**                | Handheld (4th Gen)       | [gambatte](https://docs.libretro.com/library/gambatte/)                                            |
| **Super Nintendo (SNES)**        | Home Console (4th Gen)   | [snes9x](https://docs.libretro.com/library/snes9x/)                                                |
| **NES / Famicom**                | Home Console (3rd Gen)   | [fceumm](https://docs.libretro.com/library/fceumm/)                                                |
| **PlayStation 3 (PS3)** _(Beta)_ | Home Console (7th Gen)   | ARMSX3 (Android 13+, ARM64, Vulkan)                                                                |
| **PlayStation 2 (PS2)** _(Beta)_ | Home Console (6th Gen)   | [ARMSX2](https://github.com/ARMSX2/ARMSX2)                                                         |
| **PlayStation Portable (PSP)**   | Handheld (7th Gen)       | [ppsspp](https://docs.libretro.com/library/ppsspp/)                                                |
| **PlayStation (PSX)**            | Home Console (5th Gen)   | [PCSX-ReARMed](https://docs.libretro.com/library/pcsx_rearmed/)                                    |
| **Sega Dreamcast**               | Home Console (6th Gen)   | [flycast](https://docs.libretro.com/library/flycast/)                                              |
| **Sega Saturn**                  | Home Console             | YabaSanshiro                                                                                       |
| **Sega 32X**                     | Add-on (5th Gen)         | PicoDrive                                                                                          |
| **Sega Genesis / Mega Drive**    | Home Console (4th Gen)   | [genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/) / PicoDrive                  |
| **Sega CD / Mega CD**            | Add-on (4th Gen)         | [genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/) / PicoDrive                  |
| **Sega Game Gear**               | Handheld (4th Gen)       | [genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/) / [Gearsystem](https://docs.libretro.com/library/gearsystem/) |
| **Sega Master System**           | Home Console (3rd Gen)   | [genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/) / [Gearsystem](https://docs.libretro.com/library/gearsystem/) |
| **Sega SG-1000** | Home Console (3rd Gen) | [Gearsystem](https://docs.libretro.com/library/gearsystem/) |
| **Philips CD-i** _(Beta)_ | Home Console (4th Gen) | [OpenCDi](https://github.com/sigsantilio/opencdi) · ARM64/ARMv7 |
| **Atari Jaguar**                 | Home Console             | Virtual Jaguar                                                                                     |
| **Atari Lynx**                   | Handheld (4th Gen)       | [handy](https://docs.libretro.com/library/handy/)                                                  |
| **Atari 7800**                   | Home Console (3rd Gen)   | [prosystem](https://docs.libretro.com/library/prosystem/)                                          |
| **Atari 5200**                   | Home Console             | a5200                                                                                              |
| **Atari 2600**                   | Home Console (2nd Gen)   | [stella](https://docs.libretro.com/library/stella/)                                                |
| **Atari 8-bit (400/800/XL/XE)**  | Home Computer            | Atari800                                                                                           |
| **Neo Geo Pocket Color**         | Handheld (6th Gen)       | [mednafen_ngp](https://docs.libretro.com/library/beetle_neopop/)                                   |
| **Neo Geo Pocket**               | Handheld (5th Gen)       | [mednafen_ngp](https://docs.libretro.com/library/beetle_neopop/)                                   |
| **WonderSwan Color**             | Handheld (5th Gen)       | [beetle_cygne](https://docs.libretro.com/library/beetle_cygne/)                                    |
| **WonderSwan**                   | Handheld (5th Gen)       | [beetle_cygne](https://docs.libretro.com/library/beetle_cygne/)                                    |
| **PC Engine / TurboGrafx-16**    | Home Console (4th Gen)   | [Beetle PCE Fast](https://docs.libretro.com/library/beetle_pce_fast/), [Geargrafx](https://docs.libretro.com/library/geargrafx/) |
| **PC Engine CD / TurboGrafx-CD** | Home Console (4th Gen)   | [Geargrafx](https://docs.libretro.com/library/geargrafx/), [Beetle PCE Fast](https://docs.libretro.com/library/beetle_pce_fast/) |
| **3DO**                          | Home Console             | Opera                                                                                              |
| **ColecoVision**                 | Home Console             | Gearcoleco                                                                                         |
| **Commodore 64**                 | Home Computer            | VICE x64                                                                                           |
| **Apple II**                     | Home Computer            | AppleWin                                                                                           |
| **MSX**                          | Home Computer            | fMSX                                                                                               |
| **MSX2**                         | Home Computer            | fMSX                                                                                               |
| **Arcade**                       | Classic Coin-Op Arcade   | [FBNeo](https://github.com/libretro/FBNeo/) / MAME 2003-Plus                                       |
| **DOS**                          | Personal Computer        | DOSBox Pure                                                                                        |

---

## 🎮 Omnidroid PadKit

Our touch controls use [Omnidroid PadKit](https://github.com/Ahmed-Abousaif/Omnidroid-padkit/blob/da4a1c12a69eeb744217624c4ee7496b07a12700/README.md), an Android-only fork of PadKit compiled directly from the pinned submodule. It preserves Android **7.0 / API 24** support, customizable button/stick visuals, multi-touch, radial layouts, composite buttons, and double-tap stick clicks.

The fork adds reliable releases during cancellation, removal, remapping, and disposal; immediate tilt/simulation overrides; adjustable Android haptics; grid-layout helpers; and analog-style D-pads that honor four/eight-way settings and dead zones while held.

Performance work reduces allocation and repeated work in the touch path:

- Pointer capture uses an owner index and reusable routing buffers; unchanged handlers, capture sets, and simulated state skip redundant processing.
- Face controls reuse pressed-key storage and cache immutable contributions. Event and haptic generation share allocation-light state diffs.
- Analog thumbs read movement state during placement, avoiding recomposition just to move the thumb. Face layouts remember their immutable anchor/key lists.
- In the latest warmed host replay, held face-button updates allocated **65–68% fewer bytes**, changing three-finger selections allocated **37% fewer**, and mixed routing through 12 controls allocated **29% fewer**. An earlier, separate routing pass reduced allocations by **66–72%** in its two/five/ten-pointer replays.

These measurements use different staged baselines and are not additive. They measure host allocations, not Android FPS, touch latency, battery life, or whole-app memory. The latest performance pass adds 890 bytes to the unshrunk library AAR in exchange for reusable storage and lower allocation churn. See the [full changes and measurement method](https://github.com/Ahmed-Abousaif/Omnidroid-padkit/blob/da4a1c12a69eeb744217624c4ee7496b07a12700/README.md#changes-from-the-original-padkit).

The library has **114 passing tests**, including **24 API 24 cases**, plus five Omnidroid tilt tests. Its release packaging, Android API lint, and Omnidroid release R8 checks pass. Library mechanics live in PadKit; skins, preferences, sensors, console placement, and emulator routing remain in Omnidroid.

---

## 🔍 Features Deep Dive

<details>
<summary><b>🌋 Vulkan Hardware Acceleration & Graphics API Selection</b></summary>
<br>

- **Custom Native Engine:** Built on our custom `omni-libretrodroid` engine, offering native Vulkan hardware acceleration alongside OpenGL ES 2.0/3.0+ and Software rendering.
- **Per-System API Switching:** Configure Graphics API globally or per console (**Auto**, **Vulkan**, **OpenGL**, **Software**) directly from Settings.
- **Low Overhead:** Drastically lowers CPU draw-call bottlenecks on modern mobile GPUs (Adreno, Mali, Immortalis), maintaining a smooth 60 FPS in demanding cores.
</details>

<details>
<summary><b>📱 Handheld-First Launcher & UI Customization</b></summary>
<br>

- **Console Carousel & Details View:** Portrait mode offers an interactive cover flow carousel, while landscape mode features a side-by-side view with cover art, release metadata, and instant play actions.
- **Library Sorting & Random Play:** Sort by title, console, recently played, or favorites, plus a random game button for spontaneous gaming.
- **Three Library Views:** Choose the Console carousel, zoomable Grid, or compact List in portrait and landscape. Grid and List share a renderer with bounded paging and covers decoded at their displayed size for efficient browsing of large libraries.
- **Landscape Navigation:** Dedicated sidebar for quick navigation between All Games, Favorites, and specific consoles, showing uncropped covers and titles.
- **Startup Screen Selector:** Choose what Omnidroid opens to on launch (All Games, Favorites, or a favorite console).
- **Light & Dark Mode:** Theme preference under Display settings applies instantly across library chrome, settings, profile, dialogs, and game menus (in-game view and gamepad screens remain dark).
- **Consistent Side Menus:** The in-game menu and library Game settings share panel styling, transitions, nested pages, and controller navigation. Cover and name actions are grouped under Appearance.
- **Home Screen Launcher:** Set Omnidroid as your Android device's default launcher for a dedicated console feel.
- **System Telemetry:** Live on-screen battery percentage, Wi-Fi/mobile network status, and connected gamepads right on the top bar.
</details>

<details>
<summary><b>🚀 External Frontends & File Manager Launching</b></summary>
<br>

- **Frontend Launcher Contract:** Boot games directly from external launchers like Daijishō, Pegasus, and Beacon using `ExternalGameLauncherActivity` with standard Android `ACTION_VIEW` intents.
- **"Open With" File Manager Support:** Tap any supported ROM or zipped archive in your Android file manager to boot directly into the game without requiring a prior library scan.
- **Clean Return on Exit:** Quitting an externally launched game returns focus directly to the calling frontend without leaving stale tasks on your recent apps overview.
</details>

<details>
<summary><b>📺 Android TV Home Screen & Leanback Support</b></summary>
<br>

- **Leanback Launcher:** Native Android TV home screen banner and D-pad optimized navigation designed for a 10-foot couch experience.
- **Home Screen Channels:** Automatically publishes a dynamic "Omnidroid" recommendations row on the Android TV home screen displaying recently played games.
- **Direct Resume:** Click any game tile directly from your TV home screen to resume playing immediately.
</details>

<details>
<summary><b>🎮 Nintendo Switch Emulation (Eden Core)</b></summary>
<br>

- **Eden Core Architecture:** Powered by the dedicated Eden backend, delivering 64-bit ARM emulation with high-performance Vulkan graphics acceleration for smooth handheld and mobile gameplay.
- **Broad Format Support:** Out-of-the-box detection and execution for Nintendo Switch packages (`.nsp`, `.xci`, `.nca`, and `.nro`).
- **Direct Embedded Cover Extraction:** Automatic background icon extractor extracts high-resolution official game artwork straight from ROM packages into the library cache without requiring external network lookups.
- **Complete Controller Mapping:** Native Pro Controller / Joy-Con layout with clickable dual analog sticks (L3/R3), D-pad, shoulder buttons and analog triggers (L/R/ZL/ZR), and system buttons (+, -, Home, Capture).
- **On-Demand Dynamic Delivery:** Packaged as an isolated dynamic feature module, keeping the base APK installation lightweight and downloading core binaries only when needed.
</details>

<details>
<summary><b>🕹️ Dual-Screen Layouts (Nintendo 3DS & DS)</b></summary>
<br>

- **Flexible Screen Configurations:** Top-Bottom in portrait, one big screen with a small one beside it in landscape, or Single Screen (Top or Bottom).
- **Quick Screen Toggle:** Tap the on-screen layout button to switch between both screens and the top screen only, and to swap the big screen in landscape, without opening menus.
- **True Stylus Multi-Touch:** Bottom touch screen supports simultaneous multi-touch input, allowing you to use the stylus overlay while holding virtual buttons.
- **Hide Pads Mode:** Tap the pad toggle to slide virtual controls away for stylus-heavy gameplay; tap the edge tab to bring them back.
</details>

<details>
<summary><b>🐬 GameCube & Wii Emulation (Dolphin Core)</b></summary>
<br>

- **Automated Sys Asset Provisioning:** Essential Dolphin `Sys/` assets (game database, system fonts, DSP binary engines) are downloaded automatically on first launch.
- **Adaptive Internal Resolution Scaling:** 1x Native (640×528), 2x (720p), 3x (1080p), and 4x (1440p / QHD) with dynamic intermediate framebuffer reallocation.
- **Versatile Controller Profiles:** Native GameCube controller, Sideways Wiimote (for 2D platformers), Wiimote + Nunchuk (for 3D adventures), and Wii Classic Controller.
- **Ghost Controller Prevention:** Automatically disconnects unused controller ports to prevent false multiplayer detections in games like _Super Smash Bros. Melee_.
</details>

<details>
<summary><b>⚡ PlayStation 2 & Wii U Emulation</b></summary>
<br>

- **PlayStation 2 (ARMSX2):** PCSX2-derived 64-bit ARM core with Vulkan, OpenGL, and Software rendering pipelines. Features dedicated DualShock 2 touch layout with dual analog sticks, rumble support, and automatic BIOS verification.
- **Nintendo Wii U (Cemu):** Vulkan-accelerated 64-bit ARM core with Multi-Core Recompiler support, interactive touch GamePad view, and side-by-side TV/GamePad rendering.
</details>

<details>
<summary><b>📊 Device Profile</b></summary>
<br>

- Under **Settings → Advanced → Device profile**, view detailed hardware specs: SoC, RAM, CPU cores/frequencies, GPU / OpenGL ES, and Vulkan driver versions.
</details>

<details>
<summary><b>💾 Saves, Backup & Lemuroid Migration</b></summary>
<br>

- **More Save Slots:** Need more than four? Choose **Save to new slot** in the Save State menu, where supported.
- **Load Your Autosave:** Choose **Autosave** in the Load State menu to return to your saved position.
- **Clear Save Errors:** If saving fails when quitting, you can retry, keep playing, or quit without saving.
- **Seamless Lemuroid Migration:** 100% format compatibility with Lemuroid and RetroArch saves (`.srm` raw SRAM and `.state` Libretro serialized states).
- **1-Tap Direct Detection:** Automatically detects existing Lemuroid saves in `/sdcard/Android/data/com.swordfish.lemuroid/files/` when accessible, prompting a 1-tap migration with live file counts.
- **Storage Access Framework (SAF) Folder Import:** Select any uncompressed folder on your device, SD card, or USB drive via the system document tree picker.
- **Lenient ZIP Backup Import:** Supports Omnidroid backups, raw Lemuroid dumps, or loose `.srm` files without strict root folder hierarchies.
- **Zero-Loss Conflict Resolution:** Existing files are preserved; differing incoming files are saved with timestamped backups and surfaced in an interactive conflict resolver.
- **Built-in Migration Guide:** In-app walkthrough with step-by-step instructions for PC/USB file transfer and on-device file managers.
</details>

<details>
<summary><b>⏪ Rewind, Fast-Forward & Cheats</b></summary>
<br>

- **Rewind:** Enable it under **Settings → Emulation** or in the in-game menu to keep up to 30 seconds of history. Supported: Atari 2600, 5200, 7800 and Lynx, NES, SNES, Game Boy, Game Boy Color, Game Boy Advance, Master System, SG-1000, Game Gear, Mega Drive, Mega-CD, 32X, PC Engine and PC Engine CD, Neo Geo Pocket and Color, WonderSwan and Color, ColecoVision, MSX, MSX2, PlayStation, and FBNeo arcade games. History is compressed and uses at most 48 MiB, or less on phones with less memory. If a game's states are too large or too slow, rewind turns itself off and says why. It is disabled in RetroAchievements Hardcore mode.
- **Rewind Button:** Pin it under **in-game menu → On-screen shortcuts** and hold it to go back. It can sit in the top bar or at the bottom of the screen.
- **Compact Pad Controls:** The top-right speed button switches between **1×, 2×, and 4×** on supported systems. Hold it to pick any speed from **0.5×** to **8×**, including **1.5×**. Both corner buttons use the selected **Gray, Accent, or Black** pad styling, opacity, and press feedback.
- **Find Cheats Online:** Open **in-game menu → Cheats → Find cheats online**. Search uses the full game name first, then retries without parentheses and their contents if no files match. A single file imports directly; multiple matches offer a region/version choice. New codes start disabled.
- **Import a Cheat File:** Use **Import file** on the Cheats screen to add the codes from a Libretro `.cht` file on your device. New codes start disabled, and codes already in your list stay as they are.
- **Compact Cheat Management:** See enabled and available totals, filter codes, add or edit a code, disable all, and delete individual entries. Cheat activation is limited to verified cores and blocked in Hardcore mode. Online codes come from the [Libretro cheat database](https://github.com/libretro/libretro-database/tree/master/cht).
</details>

<details>
<summary><b>🖼️ Cover Repair & Online Image Picker</b></summary>
<br>

- **Missing & Broken Covers:** Open **Settings → Library → Missing & broken covers** to check artwork automatically. The library-style search field shows a missing-cover count; results are organized into missing, broken, and unverified artwork. Search stays unfocused until selected.
- **Artwork Sources:** Use a local image, **Search IGDB**, or **Search Online** for Google Images. Long-press an online image to preview it before saving it as a local custom cover. Changing only the cover preserves the game's title and catalog match.
- **Compact Find & Match:** A wider dialog uses smaller cover thumbnails and adjacent **Search IGDB** / **Search Online** buttons directly below the search field.
</details>

<details>
<summary><b>🏅 RetroAchievements & Hardcore Mode</b></summary>
<br>

- **Native `rcheevos` Engine (`omni_ra`):** Pure-C module powered by `rcheevos` supporting Libretro memory maps, ROM hashing (including optical disc and CHD track inspection via `omnidroid-chd`), Rich Presence, leaderboards, and Softcore save-state progress serialization.
- **Profile, Game Details & In-Game Views:** Inspect overall RetroAchievements stats, mastered/beaten titles, and unlocked achievements in **Profile -> Retro Achievements**, view compact achievement and leaderboard cards in **Game Details -> Achievements**, or check live progress from the in-game Achievements menu.
- **Hardcore Mode & Fair-Play Guards:** Enforces RetroAchievements Hardcore rules by blocking save-state loading, rewind, slow-motion (`< 1x`), cheats, memory edits, pause cooldown abuse, and disallowed core enhancements.
- **Flexible Modes & Custom Overlays:** Supports Encore, Spectator, and Unofficial achievement modes alongside configurable screen positions for unlock overlays, mastery/beaten/subset/leaderboard banners, and synthesized unlock chimes.
- **Seamless Delivery:** Bundled into Play/bundle builds and downloaded cleanly on demand with offline metadata caching for GitHub builds.
</details>

---

## 🛠️ For Contributors & Developers

Start with a public fork and the Free debug variant. UI, input, metadata, documentation, and native-engine changes can be developed separately.

### Repository map

```text
Omnidroid/
├── omnidroid-app/                  # Compose UI, game screens, settings, and app lifecycle
├── omnidroid-app-ext-free/         # GitHub/free distribution services
├── omnidroid-app-ext-play/         # Google Play and cloud-service integrations
├── omnidroid-touchinput/           # Omnidroid control skins, layouts, tilt, and backend routing
├── omnidroid-padkit/               # Builds the pinned PadKit sources with Omnidroid's toolchain
├── modules/padkit/upstream/omnidroid-padkit/   # PadKit submodule
├── modules/switch/upstream/eden/   # Eden source submodule
├── modules/cemu/upstream/cemu-libretro-android/ # Cemu Android/libretro source submodule
├── omni-libretrodroid/             # Native Vulkan/GLES runtime submodule
├── omnidroid-cores/                # Core binaries, build/update tools, and SDL Java sources
├── omnidroid-chd/                  # CHD wrapper; libchdr submodule is under src/main/cpp/
├── omnidroid-ra/                   # Kotlin/JNI bridge and dynamic loader for libomnidroid_ra.so
├── omnidroid-metadata-libretro-db/ # Offline identification database and title matching
├── retrograde-app-shared/          # Shared game, database, storage, and lifecycle code
└── retrograde-util/                # Common utilities
```

### Fork and clone

All six direct source submodules and their 13 nested dependencies were checked for anonymous Git access on **16 November 2026**. They use public HTTPS URLs; no private-repository access or maintainer credentials are needed to check out the recorded sources. Forking Omnidroid does not require forking every dependency.

Fork this repository on GitHub, then:

```bash
git clone --recurse-submodules https://github.com/YOUR-USER/Omnidroid.git
cd Omnidroid
git remote add upstream https://github.com/Ahmed-Abousaif/Omnidroid.git
git switch -c fix/your-change
```

For an existing clone, or after switching branches/pulling changes:

```bash
git submodule sync --recursive
git submodule update --init --recursive
git submodule status --recursive
```

A leading `-` in submodule status means a dependency is uninitialized; `+` means its checkout differs from the parent pin. Initial clones include large core binaries and native source trees.

The direct dependencies are:

- `modules/padkit/upstream/omnidroid-padkit`: [Omnidroid-padkit](https://github.com/Ahmed-Abousaif/Omnidroid-padkit).
- `omnidroid-cores`: [OmnidroidCores](https://github.com/Ahmed-Abousaif/OmnidroidCores).
- `omni-libretrodroid`: [omni-libretrodroid](https://github.com/Ahmed-Abousaif/omni-libretrodroid).
- `modules/cemu/upstream/cemu-libretro-android`: [cemu-libretro-android](https://github.com/Ahmed-Abousaif/cemu-libretro-android).
- `modules/switch/upstream/eden`: [Eden](https://git.eden-emu.dev/eden-emu/eden), hosted outside GitHub.
- `omnidroid-chd/src/main/cpp/libchdr`: [libchdr](https://github.com/rtissera/libchdr).

[.gitmodules](.gitmodules) is the authoritative list of URLs and tracked branches. Normal setup checks out committed pins; `--remote` intentionally changes dependency versions and is not part of everyday setup.

### Tools and Android SDK

Use the checked-in Gradle wrapper instead of a system Gradle installation.

- **JDK 17** is the compilation baseline; set `JAVA_HOME` and use a compatible Gradle JDK in Android Studio.
- **Gradle 9.3.1** is selected by [gradle-wrapper.properties](gradle/wrapper/gradle-wrapper.properties).
- Install **Android SDK Platform 37.0**, **Build Tools 36.0.0**, and **Platform Tools**. The app supports Android API 24 and above.
- Set `ANDROID_HOME` to your SDK directory, or let Android Studio create an ignored `local.properties` containing `sdk.dir`.
- APK/native builds also need the NDK, CMake, and host build tools requested by the selected native modules. Kotlin compilation and the input unit tests below do not rebuild emulator engines.

For command-line SDK installation:

```bash
sdkmanager "platforms;android-37.0" "build-tools;36.0.0" "platform-tools"
```

The current Android Gradle Plugin is **9.1.1** with compile SDK **37**; target SDK remains **36** and minimum SDK remains **24 (Android 7.0)**. Kotlin is **2.2.10**, Compose BOM **2026.08.00**, KSP **2.2.10-2.0.2**, and Dagger/Hilt **2.60.1**. Check [build.gradle.kts](build.gradle.kts) and [deps.kt](buildSrc/src/main/java/deps.kt) before changing tool versions.

### First build and useful checks

From the repository root:

```bash
# Fast app source check; no release signing or Play credentials required
./gradlew :omnidroid-app:compileFreeDynamicDebugKotlin

# PadKit release/lint/API 24 regression gate, plus host tilt tests
./gradlew :omnidroid-padkit:verifyAndroid7Compatibility :omnidroid-touchinput:testDebugUnitTest

# Build a debug APK, or install it on a connected device
./gradlew :omnidroid-app:assembleFreeDynamicDebug
./gradlew :omnidroid-app:installFreeDynamicDebug

# Formatting checks for the modules changed by your PR
./gradlew :omnidroid-app:ktlintCheck :omnidroid-touchinput:ktlintCheck
```

On Windows, replace `./gradlew` with `.\gradlew.bat`. Debug APKs are written under `omnidroid-app/build/outputs/apk/`. Use `adb devices` to check the device connection.

There are two flavor dimensions: distribution (`free` / `play`) and core packaging (`dynamic` / `bundle`). Specify a complete variant rather than relying on ambiguous tasks such as `assembleDebug`. Start with `FreeDynamicDebug`; bundled-core and Play release builds have additional packaging/distribution requirements.

Tests under a module's `src/test` run on the host. Tests under `src/androidTest` require a device or emulator. For input changes, also check multi-finger touch, cancellation/backgrounding, tilt transitions, and vibration on hardware.

### Native engines and core updates

Most frontend work uses the recorded native sources and existing core binaries. Native engine development belongs in its submodule:

- **Eden:** use the source selected by the parent pin. Its Android Gradle file specifies the NDK/CMake versions; the CI recipe is [.github/actions/setup-eden/action.yml](.github/actions/setup-eden/action.yml). The pinned-source builder is `python3 omnidroid-cores/update_cores.py --cores switch --eden-ref pinned --eden-jobs 2`; follow that tool's prerequisites before running it.
- **Cemu:** follow the Android/libretro build instructions and workflow in the Cemu fork.
- **Native runtime / CHD:** their Gradle modules invoke the CMake projects under `src/main/cpp`.
- **Other cores / databases:** see the update tools in `omnidroid-cores` and [.github/workflows/cores-update.yml](.github/workflows/cores-update.yml).

A full APK/native build is a separate check from Kotlin compilation. Include the engine, ABI, toolchain, and device details when reporting native-build failures.

### Editing PadKit or another submodule

PadKit sources live at `modules/padkit/upstream/omnidroid-padkit`; `omnidroid-padkit/` is the Android source wrapper, not a second copy of the library. Editing the submodule is immediately reflected in Omnidroid's builds.

PadKit is an Android-only library with built-in Kotlin support. Its library tests live in the submodule, including Compose and haptic cases for API 24. Both its own `:lib:verifyAndroid7Compatibility` task and the parent wrapper's compatibility task build a release AAR, run lint, and execute those tests. See [the optimization implementation](docs/padkit-optimization.md) for the changes and measured limits.

Submodules normally have detached HEADs. Create a branch before editing:

```bash
git -C modules/padkit/upstream/omnidroid-padkit switch -c fix/control-behavior
```

Keep reusable capture, simulation, directional output, and feedback behavior in PadKit. Keep Omnidroid skins, saved preferences, console layouts, host actions, and emulator routing in the app. See [the capability migration](docs/padkit-capability-migration.md) and [input lifecycle coverage](docs/padkit-input-lifecycle.md).

To contribute shared changes, fork the relevant submodule repository, add your fork as a remote inside that submodule, and push a topic branch there. Open its PR against that repository's default branch. Publish/merge the dependency change before updating Omnidroid's pin.

To select a published revision:

```bash
git -C modules/padkit/upstream/omnidroid-padkit fetch origin
git -C modules/padkit/upstream/omnidroid-padkit checkout --detach PUBLISHED-COMMIT
git add modules/padkit/upstream/omnidroid-padkit
git commit -m "build: update PadKit pin"
```

For an intentional branch-head refresh, use `git submodule update --remote -- PATH`, review the upstream changes, synchronize its nested dependencies, run relevant checks, and commit the changed parent pin. Avoid independently upgrading nested dependencies owned by another upstream project.

For your own distribution, `git submodule set-url PATH https://github.com/YOUR-USER/YOUR-FORK.git` changes the source. Commit both `.gitmodules` and the pin, then run `git submodule sync --recursive`. The selected commit must be publicly fetchable from the recorded URL. Untracked local sources, sibling-directory overrides, and unpushed dependency commits cannot reproduce a build for another contributor.

### Contributor workflow and technical guides

Before opening a PR, read [.github/CONTRIBUTING.md](.github/CONTRIBUTING.md), run the checks relevant to your change, and include reproduction/validation details. UI changes should include screenshots or a recording. Target `master` in Omnidroid; shared-library/engine PRs target their own repositories.

Use the issue forms for bugs and feature requests; use Discussions or our [Discord server](https://discord.gg/vzRWmbB5Z4) for questions and design proposals. Maintainers review PRs before merging. Do not attach ROMs, firmware, BIOS files, console keys, signing keys, or account credentials.

- [Library screen](docs/LIBRARY_SCREEN_TECHNICAL_GUIDE.md): paging, covers, state, controller input, and tests.
- [Settings](docs/SETTINGS_TECHNICAL_GUIDE.md): feature sections, typed preferences, and navigation.
- [Side menus](docs/SIDE_MENUS_TECHNICAL_GUIDE.md): shared panels, composable pages, and host actions.
- [Save states](docs/SAVE_STATES_TECHNICAL_GUIDE.md): slots, autosave, errors, and backend support.
- [RetroAchievements](docs/retroachievements.md): architecture, Hardcore Mode policy, module delivery, and UI surfaces.
- [RetroAchievements testing](docs/retroachievements-testing.md): native C tests, Gradle unit suites, and device smoke checks.

### Distribution and app updates

The `free` flavor checks GitHub Releases; `play` uses Play In-App Updates. For your own GitHub distribution, set `GITHUB_OWNER` and `GITHUB_REPO` in [omnidroid-app/build.gradle.kts](omnidroid-app/build.gradle.kts); they currently point to `Ahmed-Abousaif/Omnidroid`.

Maintainer release examples:

```bash
./gradlew :omnidroid-app:assembleFreeBundleRelease
./gradlew :omnidroid-app:bundlePlayDynamicRelease
```

Publish a non-draft, non-prerelease tag such as `v3.1.0` with one signed APK asset for GitHub self-updates; an optional matching SHA-256 asset documents integrity. Updates must use the same signing key as the installed app. Play and GitHub signing keys may differ, so switching distributions can require reinstalling. Debug builds use debug signing; production signing and cloud-service credentials are maintainer setup, not prerequisites for the first source checks.

---

## Star History

<a href="https://www.star-history.com/?repos=ahmed-abousaif%2Fomnidroid&type=date&releases=&legend=bottom-right">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=ahmed-abousaif/omnidroid&type=date&theme=dark&legend=bottom-right" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=ahmed-abousaif/omnidroid&type=date&legend=bottom-right" />
   <img alt="Star History Chart" src="https://api.star-history.com/chart?repos=ahmed-abousaif/omnidroid&type=date&legend=bottom-right" />
 </picture>
</a>

---

## 📜 License & Acknowledgements

- **License:** Omnidroid is licensed under the [GNU General Public License v3.0 (GPLv3)](COPYING).
- **Upstream & Heritage:** Based on [Lemuroid](https://github.com/Swordfish90/Lemuroid) by Filippo Scognamiglio, which originated from [Retrograde](https://github.com/retrograde/retrograde-android).
- **Libretro:** Built on the incredible [Libretro](https://www.libretro.com/) ecosystem and powered by the dedicated authors of all open-source emulation cores.
