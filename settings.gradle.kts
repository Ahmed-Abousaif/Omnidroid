@file:Suppress("ktlint")

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
    }
}

include(
    ":omnidroid-chd",
    ":omnidroid-archive",
    ":omnidroid-7z",
    ":omnidroid-rar",
    ":omnidroid-ra",
    ":retrograde-util",
    ":retrograde-app-shared",
    ":omnidroid-padkit",
    ":omnidroid-touchinput",
    ":omnidroid-app",
    ":omnidroid-metadata-libretro-db",
    ":omnidroid-app-ext-free",
    ":omnidroid-app-ext-play",
    ":baselineprofile"
)

// Optional modules that depend on the omnidroid-cores submodule. Skip them when it is not
// checked out so non-bundle flavors still configure.
val hasCoresSubmodule = file("omnidroid-cores/bundled-cores").exists()
if (hasCoresSubmodule) {
    include(":bundled-cores", ":libretro-db-builder")
    project(":bundled-cores").projectDir = File("omnidroid-cores/bundled-cores")
    project(":libretro-db-builder").projectDir = File("omnidroid-cores/tools/libretro-db-builder")
}

if (file("omni-libretrodroid/build.gradle.kts").isFile) {
    include(":omni-libretrodroid")
} else if (file("libretrodroid/build.gradle.kts").isFile) {
    include(":libretrodroid")
}

fun usePlayDynamicFeatures(): Boolean {
    val task = gradle.startParameter.taskRequests.toString()
    return (task.contains("Play") && task.contains("Dynamic")) ||
        task.contains("Switch") || task.contains("switch")
}

if (usePlayDynamicFeatures()) {
    include(
        ":omnidroid_core_a5200",
        ":omnidroid_core_atari800",
        ":omnidroid_core_yabasanshiro",
        ":omnidroid_core_opera",
        ":omnidroid_core_gearcoleco",
        ":omnidroid_core_vice_x64",
        ":omnidroid_core_fmsx",
        ":omnidroid_core_applewin",
        ":omnidroid_core_virtualjaguar",
        ":omnidroid_core_dosbox_pure",
        ":omnidroid_core_fbneo",
        ":omnidroid_core_fceumm",
        ":omnidroid_core_gambatte",
        ":omnidroid_core_genesis_plus_gx",
        ":omnidroid_core_picodrive",
        ":omnidroid_core_gearsystem",
        ":omnidroid_core_opencdi",
        ":omnidroid_core_handy",
        ":omnidroid_core_mame2003_plus",
        ":omnidroid_core_mednafen_ngp",
        ":omnidroid_core_mednafen_pce_fast",
        ":omnidroid_core_geargrafx",
        ":omnidroid_core_mednafen_wswan",
        ":omnidroid_core_melondsds",
        ":omnidroid_core_mgba",
        ":omnidroid_core_mupen64plus_next_gles3",
        ":omnidroid_core_pcsx_rearmed",
        ":omnidroid_core_ppsspp",
        ":omnidroid_core_prosystem",
        ":omnidroid_core_snes9x",
        ":omnidroid_core_stella",
        ":omnidroid_core_citra",
        ":omnidroid_core_azahar",
        ":omnidroid_core_armsx2",
        ":omnidroid_core_dolphin",
        ":omnidroid_core_flycast",
        ":omnidroid_core_cemu",
        ":omnidroid_core_switch",
        ":omnidroid_core_armsx3",
        ":omnidroid_core_vita3k"
    )

    project(":omnidroid_core_a5200").projectDir = File("omnidroid-cores/omnidroid_core_a5200")
    project(":omnidroid_core_atari800").projectDir = File("omnidroid-cores/omnidroid_core_atari800")
    project(":omnidroid_core_yabasanshiro").projectDir = File("omnidroid-cores/omnidroid_core_yabasanshiro")
    project(":omnidroid_core_opera").projectDir = File("omnidroid-cores/omnidroid_core_opera")
    project(":omnidroid_core_gearcoleco").projectDir = File("omnidroid-cores/omnidroid_core_gearcoleco")
    project(":omnidroid_core_vice_x64").projectDir = File("omnidroid-cores/omnidroid_core_vice_x64")
    project(":omnidroid_core_fmsx").projectDir = File("omnidroid-cores/omnidroid_core_fmsx")
    project(":omnidroid_core_applewin").projectDir = File("omnidroid-cores/omnidroid_core_applewin")
    project(":omnidroid_core_virtualjaguar").projectDir = File("omnidroid-cores/omnidroid_core_virtualjaguar")
    project(":omnidroid_core_gambatte").projectDir = File("omnidroid-cores/omnidroid_core_gambatte")
    project(":omnidroid_core_melondsds").projectDir = File("omnidroid-cores/omnidroid_core_melondsds")
    project(":omnidroid_core_fbneo").projectDir = File("omnidroid-cores/omnidroid_core_fbneo")
    project(":omnidroid_core_fceumm").projectDir = File("omnidroid-cores/omnidroid_core_fceumm")
    project(":omnidroid_core_genesis_plus_gx").projectDir = File("omnidroid-cores/omnidroid_core_genesis_plus_gx")
    project(":omnidroid_core_opencdi").projectDir = File("omnidroid-cores/omnidroid_core_opencdi")
    project(":omnidroid_core_gearsystem").projectDir = File("omnidroid-cores/omnidroid_core_gearsystem")
    project(":omnidroid_core_picodrive").projectDir = File("omnidroid-cores/omnidroid_core_picodrive")
    project(":omnidroid_core_mame2003_plus").projectDir = File("omnidroid-cores/omnidroid_core_mame2003_plus")
    project(":omnidroid_core_mgba").projectDir = File("omnidroid-cores/omnidroid_core_mgba")
    project(":omnidroid_core_mupen64plus_next_gles3").projectDir = File("omnidroid-cores/omnidroid_core_mupen64plus_next_gles3")
    project(":omnidroid_core_pcsx_rearmed").projectDir = File("omnidroid-cores/omnidroid_core_pcsx_rearmed")
    project(":omnidroid_core_ppsspp").projectDir = File("omnidroid-cores/omnidroid_core_ppsspp")
    project(":omnidroid_core_snes9x").projectDir = File("omnidroid-cores/omnidroid_core_snes9x")
    project(":omnidroid_core_stella").projectDir = File("omnidroid-cores/omnidroid_core_stella")
    project(":omnidroid_core_handy").projectDir = File("omnidroid-cores/omnidroid_core_handy")
    project(":omnidroid_core_prosystem").projectDir = File("omnidroid-cores/omnidroid_core_prosystem")
    project(":omnidroid_core_geargrafx").projectDir = File("omnidroid-cores/omnidroid_core_geargrafx")
    project(":omnidroid_core_mednafen_pce_fast").projectDir = File("omnidroid-cores/omnidroid_core_mednafen_pce_fast")
    project(":omnidroid_core_mednafen_ngp").projectDir = File("omnidroid-cores/omnidroid_core_mednafen_ngp")
    project(":omnidroid_core_mednafen_wswan").projectDir = File("omnidroid-cores/omnidroid_core_mednafen_wswan")
    project(":omnidroid_core_dosbox_pure").projectDir = File("omnidroid-cores/omnidroid_core_dosbox_pure")
    project(":omnidroid_core_citra").projectDir = File("omnidroid-cores/omnidroid_core_citra")
    project(":omnidroid_core_azahar").projectDir = File("omnidroid-cores/omnidroid_core_azahar")
    project(":omnidroid_core_armsx2").projectDir = File("omnidroid-cores/omnidroid_core_armsx2")
    project(":omnidroid_core_dolphin").projectDir = File("omnidroid-cores/omnidroid_core_dolphin")
    project(":omnidroid_core_flycast").projectDir = File("omnidroid-cores/omnidroid_core_flycast")
    project(":omnidroid_core_cemu").projectDir = File("omnidroid-cores/omnidroid_core_cemu")
    project(":omnidroid_core_switch").projectDir = File("omnidroid-cores/omnidroid_core_switch")
    project(":omnidroid_core_armsx3").projectDir = File("omnidroid-cores/omnidroid_core_armsx3")
    project(":omnidroid_core_vita3k").projectDir = File("omnidroid-cores/omnidroid_core_vita3k")
}
