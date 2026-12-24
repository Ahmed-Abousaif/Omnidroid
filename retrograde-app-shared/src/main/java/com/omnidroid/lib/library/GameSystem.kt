/*
 * GameSystem.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.omnidroid.lib.library

import androidx.annotation.StringRes
import com.omnidroid.lib.R
import com.omnidroid.lib.core.CoreVariable
import java.util.Locale

data class GameSystem(
    val id: SystemID,
    val libretroFullName: String,
    @StringRes
    val titleResId: Int,
    @StringRes
    val shortTitleResId: Int,
    val systemCoreConfigs: List<SystemCoreConfig>,
    val uniqueExtensions: List<String>,
    val supportedExtensions: List<String> = uniqueExtensions,
    val hasMultiDiskSupport: Boolean = false,
    val fastForwardSupport: Boolean = true,
    val hasTouchScreen: Boolean = false,
) {
    val aspectRatio: Float
        get() =
            when (id) {
                SystemID.GB, SystemID.GBC, SystemID.GG -> 10f / 9f
                SystemID.GBA -> 3f / 2f
                SystemID.PSP, SystemID.WII_U, SystemID.SWITCH, SystemID.PS3, SystemID.PSVITA -> 16f / 9f
                SystemID.NDS, SystemID.NINTENDO_3DS -> 4f / 6f
                SystemID.WS, SystemID.WSC -> 14f / 9f
                SystemID.NGP -> 20f / 19f
                SystemID.LYNX -> 160f / 102f
                else -> 4f / 3f
            }

    companion object {
        /** Auto only turns on the Arcade Card for discs the core knows, so patched games need to pick it. */
        private val geargrafxCdRomModel =
            ExposedSetting(
                "geargrafx_cdrom_type",
                R.string.setting_geargrafx_cdrom_type,
                arrayListOf(
                    ExposedSetting.Value("Auto", R.string.value_geargrafx_cdrom_type_auto),
                    ExposedSetting.Value("Standard", R.string.value_geargrafx_cdrom_type_standard),
                    ExposedSetting.Value("Super CD-ROM", R.string.value_geargrafx_cdrom_type_super),
                    ExposedSetting.Value("Arcade CD-ROM", R.string.value_geargrafx_cdrom_type_arcade),
                ),
            )

        private val gambatteSmoothSound =
            ExposedSetting(
                "omnidroid_gambatte_smooth_sound",
                R.string.setting_smooth_sound,
                arrayListOf(
                    ExposedSetting.Value("on", R.string.value_smooth_sound_on),
                    ExposedSetting.Value("off", R.string.value_smooth_sound_off),
                ),
            )

        private val gambatteAudioDefaults =
            listOf(
                CoreVariable("gambatte_audio_resampler", "sinc"),
                CoreVariable(gambatteSmoothSound.key, "on"),
            )

        private fun gearsystemConfig(
            handheld: Boolean = false,
            sg1000: Boolean = false,
        ) = SystemCoreConfig(
            CoreID.GEARSYSTEM,
            rewind = RewindConfig(),
            defaultSettings =
                if (sg1000) listOf(CoreVariable("gearsystem_system", "SG-1000 / Multivision")) else emptyList(),
            controllerConfigs =
                hashMapOf(
                    0 to arrayListOf(if (handheld) ControllerConfigs.GG else ControllerConfigs.SMS),
                ).apply {
                    if (!handheld) put(1, arrayListOf(ControllerConfigs.SMS))
                },
        )

        private fun picoDriveConfig(cd: Boolean = false) =
            SystemCoreConfig(
                CoreID.PICODRIVE,
                rewind = RewindConfig(),
                controllerConfigs =
                    hashMapOf(
                        0 to arrayListOf(ControllerConfigs.GENESIS_6.copy(libretroDescriptor = null, libretroId = 1)),
                        1 to arrayListOf(ControllerConfigs.GENESIS_6.copy(libretroDescriptor = null, libretroId = 1)),
                    ),
                defaultSettings =
                    listOf(
                        CoreVariable("picodrive_input1", "6 button pad"),
                        CoreVariable("picodrive_input2", "6 button pad"),
                    ),
                regionalBIOSFiles =
                    if (cd) {
                        mapOf(
                            "Europe" to "bios_CD_E.bin",
                            "Japan" to "bios_CD_J.bin",
                            "USA" to "bios_CD_U.bin",
                        )
                    } else {
                        emptyMap()
                    },
            )

        private val SYSTEMS =
            listOf(
                GameSystem(
                    SystemID.ATARI2600,
                    "Atari - 2600",
                    R.string.game_system_title_atari2600,
                    R.string.game_system_abbr_atari2600,
                    listOf(
                        SystemCoreConfig(
                            coreID = CoreID.STELLA,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "stella_filter",
                                        R.string.setting_stella_filter,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_stella_filter_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "composite",
                                                R.string.value_stella_filter_composite,
                                            ),
                                            ExposedSetting.Value(
                                                "s-video",
                                                R.string.value_stella_filter_svideo,
                                            ),
                                            ExposedSetting.Value("rgb", R.string.value_stella_filter_rgb),
                                            ExposedSetting.Value(
                                                "badly adjusted",
                                                R.string.value_stella_filter_badlyadjusted,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "stella_crop_hoverscan",
                                        R.string.setting_stella_crop_hoverscan,
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.ATARI_2600),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("a26"),
                ),
                GameSystem(
                    SystemID.NES,
                    "Nintendo - Nintendo Entertainment System",
                    R.string.game_system_title_nes,
                    R.string.game_system_abbr_nes,
                    listOf(
                        SystemCoreConfig(
                            CoreID.FCEUMM,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "fceumm_overscan_h",
                                        R.string.setting_fceumm_overscan_h,
                                    ),
                                    ExposedSetting(
                                        "fceumm_overscan_v",
                                        R.string.setting_fceumm_overscan_v,
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "fceumm_nospritelimit",
                                        R.string.setting_fceumm_nospritelimit,
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.NES),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("nes", "fds"),
                    // FCEUmm exposes each Famicom Disk System side as a swappable disk image.
                    hasMultiDiskSupport = true,
                ),
                GameSystem(
                    SystemID.SNES,
                    "Nintendo - Super Nintendo Entertainment System",
                    R.string.game_system_title_snes,
                    R.string.game_system_abbr_snes,
                    listOf(
                        SystemCoreConfig(
                            CoreID.SNES9X,
                            rewind = RewindConfig(),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.SNES),
                                    1 to arrayListOf(ControllerConfigs.SNES),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "snes9x_aspect_ratio",
                                        R.string.setting_snes9x_aspect_ratio,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "4:3",
                                                R.string.value_snes9x_aspect_ratio_4_3,
                                            ),
                                            ExposedSetting.Value(
                                                "8:7",
                                                R.string.value_snes9x_aspect_ratio_8_7,
                                            ),
                                            ExposedSetting.Value(
                                                "16:9",
                                                R.string.value_snes9x_aspect_ratio_16_9,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "snes9x_mode7_hires",
                                        R.string.setting_snes9x_mode7_hires,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_snes9x_mode7_hires_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "2x",
                                                R.string.value_snes9x_mode7_hires_2x,
                                            ),
                                            ExposedSetting.Value(
                                                "3x",
                                                R.string.value_snes9x_mode7_hires_3x,
                                            ),
                                            ExposedSetting.Value(
                                                "4x",
                                                R.string.value_snes9x_mode7_hires_4x,
                                            ),
                                            ExposedSetting.Value(
                                                "2x_hv",
                                                R.string.value_snes9x_mode7_hires_2x_hv,
                                            ),
                                            ExposedSetting.Value(
                                                "3x_hv",
                                                R.string.value_snes9x_mode7_hires_3x_hv,
                                            ),
                                            ExposedSetting.Value(
                                                "4x_hv",
                                                R.string.value_snes9x_mode7_hires_4x_hv,
                                            ),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "snes9x_mode7_hires_bilinear",
                                        R.string.setting_snes9x_mode7_hires_bilinear,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_snes9x_mode7_hires_bilinear_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "stable",
                                                R.string.value_snes9x_mode7_hires_bilinear_stable,
                                            ),
                                            ExposedSetting.Value(
                                                "smooth",
                                                R.string.value_snes9x_mode7_hires_bilinear_smooth,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "snes9x_hires_blend",
                                        R.string.setting_snes9x_hires_blend,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_snes9x_hires_blend_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "merge",
                                                R.string.value_snes9x_hires_blend_merge,
                                            ),
                                            ExposedSetting.Value(
                                                "blur",
                                                R.string.value_snes9x_hires_blend_blur,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "snes9x_overscan",
                                        R.string.setting_snes9x_overscan,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "auto",
                                                R.string.value_snes9x_overscan_auto,
                                            ),
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_snes9x_overscan_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "enabled",
                                                R.string.value_snes9x_overscan_enabled,
                                            ),
                                            ExposedSetting.Value(
                                                "12_pixels",
                                                R.string.value_snes9x_overscan_12_pixels,
                                            ),
                                            ExposedSetting.Value(
                                                "16_pixels",
                                                R.string.value_snes9x_overscan_16_pixels,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "snes9x_reduce_sprite_flicker",
                                        R.string.setting_snes9x_reduce_sprite_flicker,
                                    ),
                                    ExposedSetting(
                                        "snes9x_blargg",
                                        R.string.setting_snes9x_blargg,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_snes9x_blargg_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "composite",
                                                R.string.value_snes9x_blargg_composite,
                                            ),
                                            ExposedSetting.Value(
                                                "svideo",
                                                R.string.value_snes9x_blargg_svideo,
                                            ),
                                            ExposedSetting.Value(
                                                "rgb",
                                                R.string.value_snes9x_blargg_rgb,
                                            ),
                                            ExposedSetting.Value(
                                                "rf",
                                                R.string.value_snes9x_blargg_rf,
                                            ),
                                            ExposedSetting.Value(
                                                "monochrome",
                                                R.string.value_snes9x_blargg_monochrome,
                                            ),
                                        ),
                                    ),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("smc", "sfc", "fig", "swc", "bs"),
                ),
                GameSystem(
                    SystemID.SMS,
                    "Sega - Master System - Mark III",
                    R.string.game_system_title_sms,
                    R.string.game_system_abbr_sms,
                    listOf(
                        SystemCoreConfig(
                            CoreID.GENESIS_PLUS_GX,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_blargg_ntsc_filter",
                                        R.string.setting_genesis_plus_gx_blargg_ntsc_filter,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "monochrome",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_monochrome,
                                            ),
                                            ExposedSetting.Value(
                                                "composite",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_composite,
                                            ),
                                            ExposedSetting.Value(
                                                "svideo",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_svideo,
                                            ),
                                            ExposedSetting.Value(
                                                "rgb",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_rgb,
                                            ),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_no_sprite_limit",
                                        R.string.setting_genesis_plus_gx_no_sprite_limit,
                                    ),
                                    ExposedSetting(
                                        "genesis_plus_gx_overscan",
                                        R.string.setting_genesis_plus_gx_overscan,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_genesis_plus_gx_overscan_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "top/bottom",
                                                R.string.value_genesis_plus_gx_overscan_topbottom,
                                            ),
                                            ExposedSetting.Value(
                                                "left/right",
                                                R.string.value_genesis_plus_gx_overscan_leftright,
                                            ),
                                            ExposedSetting.Value(
                                                "full",
                                                R.string.value_genesis_plus_gx_overscan_full,
                                            ),
                                        ),
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.SMS),
                                ),
                        ),
                        gearsystemConfig(),
                    ),
                    uniqueExtensions = listOf("sms"),
                ),
                GameSystem(
                    SystemID.GENESIS,
                    "Sega - Mega Drive - Genesis",
                    R.string.game_system_title_genesis,
                    R.string.game_system_abbr_genesis,
                    listOf(
                        SystemCoreConfig(
                            CoreID.GENESIS_PLUS_GX,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_blargg_ntsc_filter",
                                        R.string.setting_genesis_plus_gx_blargg_ntsc_filter,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "monochrome",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_monochrome,
                                            ),
                                            ExposedSetting.Value(
                                                "composite",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_composite,
                                            ),
                                            ExposedSetting.Value(
                                                "svideo",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_svideo,
                                            ),
                                            ExposedSetting.Value(
                                                "rgb",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_rgb,
                                            ),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_no_sprite_limit",
                                        R.string.setting_genesis_plus_gx_no_sprite_limit,
                                    ),
                                    ExposedSetting(
                                        "genesis_plus_gx_overscan",
                                        R.string.setting_genesis_plus_gx_overscan,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_genesis_plus_gx_overscan_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "top/bottom",
                                                R.string.value_genesis_plus_gx_overscan_topbottom,
                                            ),
                                            ExposedSetting.Value(
                                                "left/right",
                                                R.string.value_genesis_plus_gx_overscan_leftright,
                                            ),
                                            ExposedSetting.Value(
                                                "full",
                                                R.string.value_genesis_plus_gx_overscan_full,
                                            ),
                                        ),
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                    1 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                    2 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                    3 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                ),
                        ),
                        picoDriveConfig(),
                    ),
                    uniqueExtensions = listOf("gen", "smd", "md"),
                ),
                GameSystem(
                    SystemID.SG1000,
                    "Sega - SG-1000",
                    R.string.game_system_title_sg1000,
                    R.string.game_system_abbr_sg1000,
                    listOf(gearsystemConfig(sg1000 = true)),
                    uniqueExtensions = listOf("sg", "mv"),
                    supportedExtensions = listOf("sg", "mv", "bin", "rom"),
                ),
                GameSystem(
                    SystemID.SEGA32X,
                    "Sega - 32X",
                    R.string.game_system_title_32x,
                    R.string.game_system_abbr_32x,
                    listOf(picoDriveConfig()),
                    uniqueExtensions = listOf("32x"),
                    supportedExtensions = listOf("32x", "bin", "gen", "md", "smd"),
                ),
                GameSystem(
                    SystemID.SEGACD,
                    "Sega - Mega-CD - Sega CD",
                    R.string.game_system_title_scd,
                    R.string.game_system_abbr_scd,
                    listOf(
                        SystemCoreConfig(
                            CoreID.GENESIS_PLUS_GX,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_blargg_ntsc_filter",
                                        R.string.setting_genesis_plus_gx_blargg_ntsc_filter,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "monochrome",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_monochrome,
                                            ),
                                            ExposedSetting.Value(
                                                "composite",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_composite,
                                            ),
                                            ExposedSetting.Value(
                                                "svideo",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_svideo,
                                            ),
                                            ExposedSetting.Value(
                                                "rgb",
                                                R.string.value_genesis_plus_gx_blargg_ntsc_filter_rgb,
                                            ),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_no_sprite_limit",
                                        R.string.setting_genesis_plus_gx_no_sprite_limit,
                                    ),
                                    ExposedSetting(
                                        "genesis_plus_gx_overscan",
                                        R.string.setting_genesis_plus_gx_overscan,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_genesis_plus_gx_overscan_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "top/bottom",
                                                R.string.value_genesis_plus_gx_overscan_topbottom,
                                            ),
                                            ExposedSetting.Value(
                                                "left/right",
                                                R.string.value_genesis_plus_gx_overscan_leftright,
                                            ),
                                            ExposedSetting.Value(
                                                "full",
                                                R.string.value_genesis_plus_gx_overscan_full,
                                            ),
                                        ),
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                    1 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                    2 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                    3 to
                                        arrayListOf(
                                            ControllerConfigs.GENESIS_3,
                                            ControllerConfigs.GENESIS_6,
                                        ),
                                ),
                            regionalBIOSFiles =
                                mapOf(
                                    "Europe" to "bios_CD_E.bin",
                                    "Japan" to "bios_CD_J.bin",
                                    "USA" to "bios_CD_U.bin",
                                ),
                        ),
                        picoDriveConfig(cd = true),
                    ),
                    uniqueExtensions = listOf(),
                    supportedExtensions = listOf("cue", "iso", "chd"),
                ),
                GameSystem(
                    SystemID.GG,
                    "Sega - Game Gear",
                    R.string.game_system_title_gg,
                    R.string.game_system_abbr_gg,
                    listOf(
                        SystemCoreConfig(
                            CoreID.GENESIS_PLUS_GX,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_lcd_filter",
                                        R.string.setting_genesis_plus_gx_lcd_filter,
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "genesis_plus_gx_no_sprite_limit",
                                        R.string.setting_genesis_plus_gx_no_sprite_limit,
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.GG),
                                ),
                        ),
                        gearsystemConfig(handheld = true),
                    ),
                    uniqueExtensions = listOf("gg"),
                ),
                GameSystem(
                    SystemID.GB,
                    "Nintendo - Game Boy",
                    R.string.game_system_title_gb,
                    R.string.game_system_abbr_gb,
                    listOf(
                        SystemCoreConfig(
                            CoreID.GAMBATTE,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    gambatteSmoothSound,
                                    ExposedSetting(
                                        "gambatte_gb_colorization",
                                        R.string.setting_gambatte_gb_colorization,
                                    ),
                                    ExposedSetting(
                                        "gambatte_gb_internal_palette",
                                        R.string.setting_gambatte_gb_internal_palette,
                                    ),
                                    ExposedSetting(
                                        "gambatte_mix_frames",
                                        R.string.setting_gambatte_mix_frames,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_gambatte_mix_frames_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "mix",
                                                R.string.value_gambatte_mix_frames_mix,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting",
                                                R.string.value_gambatte_mix_frames_lcd_ghosting,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting_fast",
                                                R.string.value_gambatte_mix_frames_lcd_ghosting_fast,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "gambatte_dark_filter_level",
                                        R.string.setting_gambatte_dark_filter_level,
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("gambatte_gb_colorization", "internal"),
                                    CoreVariable("gambatte_gb_internal_palette", "GB - Pocket"),
                                ) + gambatteAudioDefaults,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.GB),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("gb"),
                ),
                GameSystem(
                    SystemID.GBC,
                    "Nintendo - Game Boy Color",
                    R.string.game_system_title_gbc,
                    R.string.game_system_abbr_gbc,
                    listOf(
                        SystemCoreConfig(
                            CoreID.GAMBATTE,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    gambatteSmoothSound,
                                    ExposedSetting(
                                        "gambatte_mix_frames",
                                        R.string.setting_gambatte_mix_frames,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_gambatte_mix_frames_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "mix",
                                                R.string.value_gambatte_mix_frames_mix,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting",
                                                R.string.value_gambatte_mix_frames_lcd_ghosting,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting_fast",
                                                R.string.value_gambatte_mix_frames_lcd_ghosting_fast,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "gambatte_gbc_color_correction",
                                        R.string.setting_gambatte_gbc_color_correction,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_gambatte_gbc_color_correction_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "always",
                                                R.string.value_gambatte_gbc_color_correction_always,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "gambatte_dark_filter_level",
                                        R.string.setting_gambatte_dark_filter_level,
                                    ),
                                ),
                            rumbleSupported = true,
                            defaultSettings =
                                listOf(
                                    CoreVariable("gambatte_gbc_color_correction", "disabled"),
                                ) + gambatteAudioDefaults,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.GB),
                                ),
                        ),
                        // Gambatte refuses MBC7 (tilt) cartridges, so CoreOverrides sends them here.
                        SystemCoreConfig(
                            CoreID.MGBA,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting("mgba_audio_low_pass_filter", R.string.setting_smooth_sound),
                                    ExposedSetting(
                                        "mgba_interframe_blending",
                                        R.string.setting_mgba_interframe_blending,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OFF",
                                                R.string.value_mgba_interframe_blending_off,
                                            ),
                                            ExposedSetting.Value(
                                                "mix",
                                                R.string.value_mgba_interframe_blending_mix,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting",
                                                R.string.value_mgba_interframe_blending_lcd_ghosting,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting_fast",
                                                R.string.value_mgba_interframe_blending_lcd_ghosting_fast,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mgba_frameskip",
                                        R.string.setting_mgba_frameskip,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_mgba_frameskip_disabled,
                                            ),
                                            ExposedSetting.Value("auto", R.string.value_mgba_frameskip_auto),
                                        ),
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("mgba_audio_low_pass_filter", "enabled"),
                                    CoreVariable("mgba_audio_low_pass_range", "60"),
                                    CoreVariable("mgba_gb_model", "Autodetect"),
                                    CoreVariable("mgba_sgb_borders", "OFF"),
                                ),
                            rumbleSupported = true,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.GB),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("gbc"),
                ),
                GameSystem(
                    SystemID.GBA,
                    "Nintendo - Game Boy Advance",
                    R.string.game_system_title_gba,
                    R.string.game_system_abbr_gba,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MGBA,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting("mgba_audio_low_pass_filter", R.string.setting_smooth_sound),
                                    ExposedSetting(
                                        "mgba_solar_sensor_level",
                                        R.string.setting_mgba_solar_sensor_level,
                                    ),
                                    ExposedSetting(
                                        "mgba_interframe_blending",
                                        R.string.setting_mgba_interframe_blending,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OFF",
                                                R.string.value_mgba_interframe_blending_off,
                                            ),
                                            ExposedSetting.Value(
                                                "mix",
                                                R.string.value_mgba_interframe_blending_mix,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting",
                                                R.string.value_mgba_interframe_blending_lcd_ghosting,
                                            ),
                                            ExposedSetting.Value(
                                                "lcd_ghosting_fast",
                                                R.string.value_mgba_interframe_blending_lcd_ghosting_fast,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mgba_frameskip",
                                        R.string.setting_mgba_frameskip,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_mgba_frameskip_disabled,
                                            ),
                                            ExposedSetting.Value("auto", R.string.value_mgba_frameskip_auto),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mgba_color_correction",
                                        R.string.setting_mgba_color_correction,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OFF",
                                                R.string.value_mgba_color_correction_off,
                                            ),
                                            ExposedSetting.Value(
                                                "GBA",
                                                R.string.value_mgba_color_correction_gba,
                                            ),
                                        ),
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("mgba_audio_low_pass_filter", "enabled"),
                                    CoreVariable("mgba_audio_low_pass_range", "60"),
                                ),
                            rumbleSupported = true,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.GBA),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("gba"),
                ),
                GameSystem(
                    SystemID.N64,
                    "Nintendo - Nintendo 64",
                    R.string.game_system_title_n64,
                    R.string.game_system_abbr_n64,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MUPEN64_PLUS_NEXT,
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "mupen64plus-aspect",
                                        R.string.setting_mupen64plus_aspect,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "4:3",
                                                R.string.value_mupen64plus_aspect_4_3,
                                            ),
                                            ExposedSetting.Value(
                                                "16:9",
                                                R.string.value_mupen64plus_aspect_16_9,
                                            ),
                                            ExposedSetting.Value(
                                                "16:9 adjusted",
                                                R.string.value_mupen64plus_aspect_16_9_adjusted,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mupen64plus-43screensize",
                                        R.string.setting_mupen64plus_43screensize,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "320x240",
                                                R.string.value_mupen64plus_res_320x240,
                                            ),
                                            ExposedSetting.Value(
                                                "640x480",
                                                R.string.value_mupen64plus_res_640x480,
                                            ),
                                            ExposedSetting.Value(
                                                "960x720",
                                                R.string.value_mupen64plus_res_960x720,
                                            ),
                                            ExposedSetting.Value(
                                                "1280x960",
                                                R.string.value_mupen64plus_res_1280x960,
                                            ),
                                            ExposedSetting.Value(
                                                "1600x1200",
                                                R.string.value_mupen64plus_res_1600x1200,
                                            ),
                                            ExposedSetting.Value(
                                                "1920x1440",
                                                R.string.value_mupen64plus_res_1920x1440,
                                            ),
                                            ExposedSetting.Value(
                                                "2560x1920",
                                                R.string.value_mupen64plus_res_2560x1920,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mupen64plus-CropMode",
                                        R.string.setting_mupen64plus_crop_mode,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Auto",
                                                R.string.value_mupen64plus_crop_mode_auto,
                                            ),
                                            ExposedSetting.Value(
                                                "Off",
                                                R.string.value_mupen64plus_crop_mode_off,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mupen64plus-MSAA",
                                        R.string.setting_mupen64plus_msaa,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "0",
                                                R.string.value_mupen64plus_msaa_0,
                                            ),
                                            ExposedSetting.Value(
                                                "2",
                                                R.string.value_mupen64plus_msaa_2,
                                            ),
                                            ExposedSetting.Value(
                                                "4",
                                                R.string.value_mupen64plus_msaa_4,
                                            ),
                                            ExposedSetting.Value(
                                                "8",
                                                R.string.value_mupen64plus_msaa_8,
                                            ),
                                            ExposedSetting.Value(
                                                "16",
                                                R.string.value_mupen64plus_msaa_16,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mupen64plus-BilinearMode",
                                        R.string.setting_mupen64plus_BilinearMode,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "standard",
                                                R.string.value_mupen64plus_bilinearmode_standard,
                                            ),
                                            ExposedSetting.Value(
                                                "3point",
                                                R.string.value_mupen64plus_bilinearmode_3point,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mupen64plus-pak1",
                                        R.string.setting_mupen64plus_pak1,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "memory",
                                                R.string.value_mupen64plus_mupen64plus_pak1_memory,
                                            ),
                                            ExposedSetting.Value(
                                                "rumble",
                                                R.string.value_mupen64plus_mupen64plus_pak1_rumble,
                                            ),
                                            ExposedSetting.Value(
                                                "none",
                                                R.string.value_mupen64plus_mupen64plus_pak1_none,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "mupen64plus-pak2",
                                        R.string.setting_mupen64plus_pak2,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "none",
                                                R.string.value_mupen64plus_mupen64plus_pak2_none,
                                            ),
                                            ExposedSetting.Value(
                                                "rumble",
                                                R.string.value_mupen64plus_mupen64plus_pak2_rumble,
                                            ),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "mupen64plus-cpucore",
                                        R.string.setting_mupen64plus_cpucore,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "dynamic_recompiler",
                                                R.string.value_mupen64plus_cpucore_dynamicrecompiler,
                                            ),
                                            ExposedSetting.Value(
                                                "pure_interpreter",
                                                R.string.value_mupen64plus_cpucore_pureinterpreter,
                                            ),
                                            ExposedSetting.Value(
                                                "cached_interpreter",
                                                R.string.value_mupen64plus_cpucore_cachedinterpreter,
                                            ),
                                        ),
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("mupen64plus-aspect", "4:3"),
                                    CoreVariable("mupen64plus-43screensize", "320x240"),
                                    CoreVariable("mupen64plus-169screensize", "640x360"),
                                    CoreVariable("mupen64plus-MSAA", "0"),
                                    CoreVariable("mupen64plus-CropMode", "Auto"),
                                    CoreVariable("mupen64plus-FrameDuping", "True"),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.N64),
                                    1 to arrayListOf(ControllerConfigs.N64),
                                    2 to arrayListOf(ControllerConfigs.N64),
                                    3 to arrayListOf(ControllerConfigs.N64),
                                ),
                            rumbleSupported = true,
                            skipDuplicateFrames = false,
                        ),
                    ),
                    uniqueExtensions = listOf("n64", "z64", "v64"),
                ),
                GameSystem(
                    SystemID.PSX,
                    "Sony - PlayStation",
                    R.string.game_system_title_psx,
                    R.string.game_system_abbr_psx,
                    listOf(
                        SystemCoreConfig(
                            CoreID.PCSX_REARMED,
                            rewind = RewindConfig(),
                            controllerConfigs =
                                hashMapOf(
                                    0 to
                                        arrayListOf(
                                            ControllerConfigs.PSX_STANDARD,
                                            ControllerConfigs.PSX_DUALSHOCK,
                                        ),
                                    1 to
                                        arrayListOf(
                                            ControllerConfigs.PSX_STANDARD,
                                            ControllerConfigs.PSX_DUALSHOCK,
                                        ),
                                    2 to
                                        arrayListOf(
                                            ControllerConfigs.PSX_STANDARD,
                                            ControllerConfigs.PSX_DUALSHOCK,
                                        ),
                                    3 to
                                        arrayListOf(
                                            ControllerConfigs.PSX_STANDARD,
                                            ControllerConfigs.PSX_DUALSHOCK,
                                        ),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "pcsx_rearmed_aspect_ratio",
                                        R.string.setting_pcsx_rearmed_aspect_ratio,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "4:3",
                                                R.string.value_pcsx_rearmed_aspect_4_3,
                                            ),
                                            ExposedSetting.Value(
                                                "16:9",
                                                R.string.value_pcsx_rearmed_aspect_16_9,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "pcsx_rearmed_neon_enhancement_enable",
                                        R.string.setting_pcsx_rearmed_neon_enhancement_enable,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_pcsx_rearmed_res_1x,
                                            ),
                                            ExposedSetting.Value(
                                                "enabled",
                                                R.string.value_pcsx_rearmed_res_2x,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "pcsx_rearmed_frameskip",
                                        R.string.setting_pcsx_rearmed_frameskip,
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "pcsx_rearmed_drc",
                                        R.string.setting_pcsx_rearmed_drc,
                                    ),
                                    ExposedSetting(
                                        "pcsx_rearmed_neon_enhancement_no_main",
                                        R.string.setting_pcsx_rearmed_neon_enhancement_no_main,
                                    ),
                                    ExposedSetting(
                                        "pcsx_rearmed_neon_enhancement_tex_adj_v2",
                                        R.string.setting_pcsx_rearmed_neon_enhancement_tex_adj_v2,
                                    ),
                                    ExposedSetting(
                                        "pcsx_rearmed_dithering",
                                        R.string.setting_pcsx_rearmed_dithering,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_dithering_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "enabled",
                                                R.string.value_dithering_enabled,
                                            ),
                                            ExposedSetting.Value(
                                                "force",
                                                R.string.value_dithering_force,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "pcsx_rearmed_rgb32_output",
                                        R.string.setting_pcsx_rearmed_rgb32_output,
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("pcsx_rearmed_drc", "disabled"),
                                    CoreVariable("pcsx_rearmed_aspect_ratio", "4:3"),
                                    CoreVariable("pcsx_rearmed_neon_enhancement_enable", "disabled"),
                                    CoreVariable("pcsx_rearmed_neon_enhancement_no_main", "disabled"),
                                    CoreVariable("pcsx_rearmed_neon_enhancement_tex_adj_v2", "disabled"),
                                ),
                            rumbleSupported = true,
                            supportsLibretroVFS = true,
                            skipDuplicateFrames = false,
                        ),
                    ),
                    uniqueExtensions = listOf(),
                    supportedExtensions = listOf("iso", "pbp", "chd", "cue", "m3u"),
                    hasMultiDiskSupport = true,
                ),
                GameSystem(
                    SystemID.PSP,
                    "Sony - PlayStation Portable",
                    R.string.game_system_title_psp,
                    R.string.game_system_abbr_psp,
                    listOf(
                        SystemCoreConfig(
                            CoreID.PPSSPP,
                            defaultSettings =
                                listOf(
                                    CoreVariable("ppsspp_frame_duplication", "enabled"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "ppsspp_rendering_backend",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OpenGL",
                                                R.string.value_graphics_api_opengl,
                                            ),
                                            ExposedSetting.Value(
                                                "Vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "ppsspp_auto_frameskip",
                                        R.string.setting_ppsspp_auto_frameskip,
                                    ),
                                    ExposedSetting(
                                        "ppsspp_frameskip",
                                        R.string.setting_mgba_frameskip,
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "ppsspp_cpu_core",
                                        R.string.setting_ppsspp_cpu_core,
                                        arrayListOf(
                                            ExposedSetting.Value("JIT", R.string.value_ppsspp_cpu_core_jit),
                                            ExposedSetting.Value(
                                                "IR JIT",
                                                R.string.value_ppsspp_cpu_core_irjit,
                                            ),
                                            ExposedSetting.Value(
                                                "Interpreter",
                                                R.string.value_ppsspp_cpu_core_interpreter,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "ppsspp_internal_resolution",
                                        R.string.setting_ppsspp_internal_resolution,
                                    ),
                                    ExposedSetting(
                                        "ppsspp_texture_scaling_level",
                                        R.string.setting_ppsspp_texture_scaling_level,
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.PSP),
                                ),
                            supportsLibretroVFS = false,
                        ),
                    ),
                    uniqueExtensions = listOf(),
                    supportedExtensions = listOf("iso", "cso", "pbp", "chd"),
                ),
                GameSystem(
                    SystemID.FBNEO,
                    "FBNeo - Arcade Games",
                    R.string.game_system_title_arcade_fbneo,
                    R.string.game_system_abbr_arcade_fbneo,
                    listOf(
                        SystemCoreConfig(
                            CoreID.FBNEO,
                            rewind = RewindConfig(),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "fbneo-frameskip",
                                        R.string.setting_fbneo_frameskip,
                                    ),
                                    ExposedSetting(
                                        "fbneo-cpu-speed-adjust",
                                        R.string.setting_fbneo_cpu_speed_adjust,
                                    ),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.FB_NEO_4, ControllerConfigs.FB_NEO_6),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf(),
                    supportedExtensions = listOf("zip"),
                ),
                GameSystem(
                    SystemID.MAME2003PLUS,
                    "MAME 2003-Plus",
                    R.string.game_system_title_arcade_mame2003_plus,
                    R.string.game_system_abbr_arcade_mame2003_plus,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MAME2003PLUS,
                            statesSupported = false,
                            controllerConfigs =
                                hashMapOf(
                                    0 to
                                        arrayListOf(
                                            ControllerConfigs.MAME_2003_4,
                                            ControllerConfigs.MAME_2003_6,
                                        ),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf(),
                    supportedExtensions = listOf("zip"),
                ),
                GameSystem(
                    SystemID.NDS,
                    "Nintendo - Nintendo DS",
                    R.string.game_system_title_nds,
                    R.string.game_system_abbr_nds,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MELONDS_DS,
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "melonds_screen_layout1",
                                        R.string.setting_melonds_screen_layout,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "top-bottom",
                                                R.string.value_melonds_screen_layout_topbottom,
                                            ),
                                            ExposedSetting.Value(
                                                "left-right",
                                                R.string.value_melonds_screen_layout_leftright,
                                            ),
                                            ExposedSetting.Value(
                                                "bottom-top",
                                                R.string.value_melonds_screen_layout_bottomtop,
                                            ),
                                            ExposedSetting.Value(
                                                "right-left",
                                                R.string.value_melonds_screen_layout_rightleft,
                                            ),
                                            ExposedSetting.Value(
                                                "top",
                                                R.string.value_melonds_screen_layout_toponly,
                                            ),
                                            ExposedSetting.Value(
                                                "bottom",
                                                R.string.value_melonds_screen_layout_bottomonly,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "melonds_mic_input",
                                        R.string.setting_melonds_mic_input,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "microphone",
                                                R.string.value_melonds_mic_input_microphone,
                                            ),
                                            ExposedSetting.Value(
                                                "blow",
                                                R.string.value_melonds_mic_input_blow,
                                            ),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "melonds_threaded_renderer",
                                        R.string.setting_melonds_threaded_renderer,
                                    ),
                                    ExposedSetting(
                                        "melonds_jit_enable",
                                        R.string.setting_melonds_jit_enable,
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("melonds_number_of_screen_layouts", "1"),
                                    CoreVariable("melonds_touch_mode", "touch"),
                                    CoreVariable("melonds_threaded_renderer", "enabled"),
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.MELONDS),
                                ),
                            statesVersion = 2,
                            supportsMicrophone = true,
                            supportedOnlyArchitectures = setOf("arm64-v8a", "armeabi-v7a", "x86_64"),
                        ),
                    ),
                    uniqueExtensions = listOf("nds"),
                    hasTouchScreen = true,
                ),
                GameSystem(
                    SystemID.ATARI7800,
                    "Atari - 7800",
                    R.string.game_system_title_atari7800,
                    R.string.game_system_abbr_atari7800,
                    listOf(
                        SystemCoreConfig(
                            CoreID.PROSYSTEM,
                            rewind = RewindConfig(),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.ATARI7800),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("a78"),
                    supportedExtensions = listOf("a78", "bin"),
                ),
                GameSystem(
                    SystemID.LYNX,
                    "Atari - Lynx",
                    R.string.game_system_title_lynx,
                    R.string.game_system_abbr_lynx,
                    listOf(
                        SystemCoreConfig(
                            CoreID.HANDY,
                            rewind = RewindConfig(),
                            requiredBIOSFiles =
                                listOf(
                                    "lynxboot.img",
                                ),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.LYNX),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "handy_rot",
                                        R.string.setting_handy_rot,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "None",
                                                R.string.value_handy_rot_none,
                                            ),
                                            ExposedSetting.Value(
                                                "90",
                                                R.string.value_handy_rot_90,
                                            ),
                                            ExposedSetting.Value(
                                                "270",
                                                R.string.value_handy_rot_270,
                                            ),
                                        ),
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("handy_rot", "None"),
                                    CoreVariable("handy_refresh_rate", "60"),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("lnx"),
                ),
                GameSystem(
                    SystemID.PC_ENGINE,
                    "NEC - PC Engine - TurboGrafx 16",
                    R.string.game_system_title_pce,
                    R.string.game_system_abbr_pce,
                    listOf(pceConfig(CoreID.MEDNAFEN_PCE_FAST), pceConfig(CoreID.GEARGRAFX)),
                    uniqueExtensions = listOf("pce"),
                    supportedExtensions = listOf("pce", "bin"),
                ),
                GameSystem(
                    SystemID.PC_ENGINE_CD,
                    "NEC - PC Engine CD - TurboGrafx-CD",
                    R.string.game_system_title_pcecd,
                    R.string.game_system_abbr_pcecd,
                    listOf(pceConfig(CoreID.GEARGRAFX, cd = true), pceConfig(CoreID.MEDNAFEN_PCE_FAST, cd = true)),
                    uniqueExtensions = emptyList(),
                    supportedExtensions = listOf("cue", "chd"),
                ),
                GameSystem(
                    SystemID.NGP,
                    "SNK - Neo Geo Pocket",
                    R.string.game_system_title_ngp,
                    R.string.game_system_abbr_ngp,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MEDNAFEN_NGP,
                            rewind = RewindConfig(),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.NGP),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("ngp"),
                ),
                GameSystem(
                    SystemID.NGC,
                    "SNK - Neo Geo Pocket Color",
                    R.string.game_system_title_ngc,
                    R.string.game_system_abbr_ngc,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MEDNAFEN_NGP,
                            rewind = RewindConfig(),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.NGP),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("ngc"),
                ),
                GameSystem(
                    SystemID.WS,
                    "Bandai - WonderSwan",
                    R.string.game_system_title_ws,
                    R.string.game_system_abbr_ws,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MEDNAFEN_WSWAN,
                            rewind = RewindConfig(),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.WS_LANDSCAPE, ControllerConfigs.WS_PORTRAIT),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "wswan_rotate_display",
                                        R.string.setting_wswan_rotate_display,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "landscape",
                                                R.string.value_wswan_rotate_display_landscape,
                                            ),
                                            ExposedSetting.Value(
                                                "portrait",
                                                R.string.value_wswan_rotate_display_portrait,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "wswan_mono_palette",
                                        R.string.setting_wswan_mono_palette,
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("wswan_rotate_display", "landscape"),
                                    CoreVariable("wswan_mono_palette", "wonderswan"),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("ws"),
                ),
                GameSystem(
                    SystemID.WSC,
                    "Bandai - WonderSwan Color",
                    R.string.game_system_title_wsc,
                    R.string.game_system_abbr_wsc,
                    listOf(
                        SystemCoreConfig(
                            CoreID.MEDNAFEN_WSWAN,
                            rewind = RewindConfig(),
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.WS_LANDSCAPE, ControllerConfigs.WS_PORTRAIT),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "wswan_rotate_display",
                                        R.string.setting_wswan_rotate_display,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "landscape",
                                                R.string.value_wswan_rotate_display_landscape,
                                            ),
                                            ExposedSetting.Value(
                                                "portrait",
                                                R.string.value_wswan_rotate_display_portrait,
                                            ),
                                        ),
                                    ),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("wswan_rotate_display", "landscape"),
                                ),
                        ),
                    ),
                    uniqueExtensions = listOf("wsc"),
                ),
                GameSystem(
                    SystemID.DOS,
                    "DOS",
                    R.string.game_system_title_dos,
                    R.string.game_system_abbr_dos,
                    listOf(
                        SystemCoreConfig(
                            CoreID.DOSBOX_PURE,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.DOS_AUTO),
                                ),
                            statesSupported = false,
                        ),
                    ),
                    fastForwardSupport = false,
                    uniqueExtensions = listOf("dosz"),
                ),
                GameSystem(
                    SystemID.NINTENDO_3DS,
                    "Nintendo - Nintendo 3DS",
                    R.string.game_system_title_3ds,
                    R.string.game_system_abbr_3ds,
                    listOf(
                        SystemCoreConfig(
                            CoreID.AZAHAR,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.NINTENDO_3DS),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("citra_shaders_accurate_mul", "disabled"),
                                    CoreVariable("citra_enable_touch_touchscreen", "enabled"),
                                    CoreVariable("citra_enable_mouse_touchscreen", "disabled"),
                                    // Without the disk cache every shader is compiled again each session, so
                                    // each new scene stutters while it builds; with it only the first visit does.
                                    CoreVariable("citra_use_disk_shader_cache", "enabled"),
                                    // Vulkan keeps its disk shader cache under libretro; OpenGL lost it until Azahar #2914.
                                    CoreVariable("citra_graphics_api", "Vulkan"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "citra_graphics_api",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OpenGL",
                                                R.string.value_graphics_api_opengl,
                                            ),
                                            ExposedSetting.Value(
                                                "Vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "citra_layout_option",
                                        R.string.setting_citra_layout_option,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Default Top-Bottom Screen",
                                                R.string.value_citra_layout_option_topbottom,
                                            ),
                                            ExposedSetting.Value(
                                                "Side by Side",
                                                R.string.value_citra_layout_option_sidebyside,
                                            ),
                                            ExposedSetting.Value(
                                                "Single Screen Only",
                                                R.string.value_citra_layout_option_single,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "citra_swap_screen",
                                        R.string.setting_citra_swap_screen,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Top",
                                                R.string.value_citra_swap_screen_top,
                                            ),
                                            ExposedSetting.Value(
                                                "Bottom",
                                                R.string.value_citra_swap_screen_bottom,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "citra_resolution_factor",
                                        R.string.setting_citra_resolution_factor,
                                        arrayListOf(
                                            ExposedSetting.Value("1", R.string.value_citra_res_1x),
                                            ExposedSetting.Value("2", R.string.value_citra_res_2x),
                                            ExposedSetting.Value("3", R.string.value_citra_res_3x),
                                            ExposedSetting.Value("4", R.string.value_citra_res_4x),
                                            ExposedSetting.Value("5", R.string.value_citra_res_5x),
                                            ExposedSetting.Value("6", R.string.value_citra_res_6x),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "citra_shaders_accurate_mul",
                                        R.string.setting_citra_use_acc_mul,
                                    ),
                                ),
                            statesSupported = true,
                            supportsLibretroVFS = true,
                            supportedOnlyArchitectures = setOf("arm64-v8a"),
                        ),
                        SystemCoreConfig(
                            CoreID.CITRA,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.NINTENDO_3DS),
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("citra_use_acc_mul", "disabled"),
                                    CoreVariable("citra_touch_touchscreen", "enabled"),
                                    CoreVariable("citra_mouse_touchscreen", "disabled"),
                                    CoreVariable("citra_render_touchscreen", "disabled"),
                                    CoreVariable("citra_use_hw_shader_cache", "disabled"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "citra_layout_option",
                                        R.string.setting_citra_layout_option,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Default Top-Bottom Screen",
                                                R.string.value_citra_layout_option_topbottom,
                                            ),
                                            ExposedSetting.Value(
                                                "Side by Side",
                                                R.string.value_citra_layout_option_sidebyside,
                                            ),
                                            ExposedSetting.Value(
                                                "Single Screen Only",
                                                R.string.value_citra_layout_option_single,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "citra_swap_screen",
                                        R.string.setting_citra_swap_screen,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Top",
                                                R.string.value_citra_swap_screen_top,
                                            ),
                                            ExposedSetting.Value(
                                                "Bottom",
                                                R.string.value_citra_swap_screen_bottom,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "citra_resolution_factor",
                                        R.string.setting_citra_resolution_factor,
                                        arrayListOf(
                                            ExposedSetting.Value("1", R.string.value_citra_res_1x),
                                            ExposedSetting.Value("2", R.string.value_citra_res_2x),
                                            ExposedSetting.Value("3", R.string.value_citra_res_3x),
                                            ExposedSetting.Value("4", R.string.value_citra_res_4x),
                                            ExposedSetting.Value("5", R.string.value_citra_res_5x),
                                            ExposedSetting.Value("6", R.string.value_citra_res_6x),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "citra_use_acc_mul",
                                        R.string.setting_citra_use_acc_mul,
                                    ),
                                    ExposedSetting(
                                        "citra_use_acc_geo_shaders",
                                        R.string.setting_citra_use_acc_geo_shaders,
                                    ),
                                ),
                            statesSupported = false,
                            supportsLibretroVFS = true,
                            supportedOnlyArchitectures = setOf("arm64-v8a", "x86_64"),
                            allowFrameCatchUp = false,
                            forceStandardAudioBuffer = true,
                        ),
                    ),
                    uniqueExtensions = listOf("3ds", "cci", "zcci", "cxi", "3dsx", "cia"),
                    supportedExtensions = listOf("3ds", "cci", "zcci", "cxi", "3dsx", "cia"),
                    hasTouchScreen = true,
                ),
                GameSystem(
                    SystemID.PS2,
                    "Sony - PlayStation 2",
                    R.string.game_system_title_ps2,
                    R.string.game_system_abbr_ps2,
                    listOf(
                        SystemCoreConfig(
                            CoreID.ARMSX2,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.PS2_DUALSHOCK2),
                                    1 to arrayListOf(ControllerConfigs.PS2_DUALSHOCK2),
                                    2 to arrayListOf(ControllerConfigs.PS2_DUALSHOCK2),
                                    3 to arrayListOf(ControllerConfigs.PS2_DUALSHOCK2),
                                ),
                            requiredBIOSFiles =
                                listOf(
                                    "scph39001.bin",
                                ),
                            regionalBIOSFiles =
                                mapOf(
                                    "USA" to "scph39001.bin",
                                    "Europe" to "scph39004.bin",
                                    "Japan" to "scph39000.bin",
                                ),
                            defaultSettings =
                                listOf(
                                    CoreVariable("armsx2_renderer", "OpenGL"),
                                    CoreVariable("armsx2_upscale", "1x"),
                                    CoreVariable("armsx2_blending_accuracy", "Basic"),
                                    CoreVariable("armsx2_hw_download_mode", "Disabled"),
                                    // ARM SX2 exposes no SPU2 sync or time-stretch variable, so the
                                    // frontend stretcher is the only one. Cycle skip stays mild
                                    // until LRDStats shows EE time is the retro_run bottleneck.
                                    CoreVariable("armsx2_ee_cycle_skip", "mild"),
                                    CoreVariable("armsx2_ee_cycle_rate", "100%"),
                                    CoreVariable("armsx2_mtvu", "enabled"),
                                    CoreVariable("armsx2_instant_vu1", "enabled"),
                                    CoreVariable("armsx2_fast_boot", "enabled"),
                                    CoreVariable("armsx2_dithering", "Off"),
                                    CoreVariable("armsx2_anisotropic_filtering", "0"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "armsx2_renderer",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OpenGL",
                                                R.string.value_graphics_api_opengl,
                                            ),
                                            ExposedSetting.Value(
                                                "Vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                            ExposedSetting.Value(
                                                "Software",
                                                R.string.value_graphics_api_software,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "armsx2_upscale",
                                        R.string.setting_armsx2_upscale,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "1x",
                                                R.string.value_armsx2_res_1x,
                                            ),
                                            ExposedSetting.Value(
                                                "2x",
                                                R.string.value_armsx2_res_2x,
                                            ),
                                            ExposedSetting.Value(
                                                "3x",
                                                R.string.value_armsx2_res_3x,
                                            ),
                                            ExposedSetting.Value(
                                                "4x",
                                                R.string.value_armsx2_res_4x,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "armsx2_blending_accuracy",
                                        R.string.setting_armsx2_blending_accuracy,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Basic",
                                                R.string.value_armsx2_blending_basic,
                                            ),
                                            ExposedSetting.Value(
                                                "Minimum",
                                                R.string.value_armsx2_blending_minimum,
                                            ),
                                            ExposedSetting.Value(
                                                "Medium",
                                                R.string.value_armsx2_blending_medium,
                                            ),
                                            ExposedSetting.Value(
                                                "High",
                                                R.string.value_armsx2_blending_high,
                                            ),
                                            ExposedSetting.Value(
                                                "Full",
                                                R.string.value_armsx2_blending_full,
                                            ),
                                            ExposedSetting.Value(
                                                "Maximum",
                                                R.string.value_armsx2_blending_maximum,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "armsx2_hw_download_mode",
                                        R.string.setting_armsx2_hw_download_mode,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Disabled",
                                                R.string.value_armsx2_hw_download_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "Unsynchronized",
                                                R.string.value_armsx2_hw_download_unsynchronized,
                                            ),
                                            ExposedSetting.Value(
                                                "Disable Readbacks",
                                                R.string.value_armsx2_hw_download_disable_readbacks,
                                            ),
                                            ExposedSetting.Value(
                                                "Accurate",
                                                R.string.value_armsx2_hw_download_accurate,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "armsx2_ee_cycle_skip",
                                        R.string.setting_armsx2_ee_cycle_skip,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "mild",
                                                R.string.value_armsx2_ee_cycle_skip_mild,
                                            ),
                                            ExposedSetting.Value(
                                                "disabled",
                                                R.string.value_armsx2_ee_cycle_skip_disabled,
                                            ),
                                            ExposedSetting.Value(
                                                "moderate",
                                                R.string.value_armsx2_ee_cycle_skip_moderate,
                                            ),
                                            ExposedSetting.Value(
                                                "maximum",
                                                R.string.value_armsx2_ee_cycle_skip_maximum,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "armsx2_ee_cycle_rate",
                                        R.string.setting_armsx2_ee_cycle_rate,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "100%",
                                                R.string.value_armsx2_ee_cycle_rate_100,
                                            ),
                                            ExposedSetting.Value(
                                                "75%",
                                                R.string.value_armsx2_ee_cycle_rate_75,
                                            ),
                                            ExposedSetting.Value(
                                                "60%",
                                                R.string.value_armsx2_ee_cycle_rate_60,
                                            ),
                                            ExposedSetting.Value(
                                                "50%",
                                                R.string.value_armsx2_ee_cycle_rate_50,
                                            ),
                                            ExposedSetting.Value(
                                                "130%",
                                                R.string.value_armsx2_ee_cycle_rate_130,
                                            ),
                                            ExposedSetting.Value(
                                                "180%",
                                                R.string.value_armsx2_ee_cycle_rate_180,
                                            ),
                                            ExposedSetting.Value(
                                                "300%",
                                                R.string.value_armsx2_ee_cycle_rate_300,
                                            ),
                                        ),
                                    ),
                                ),
                            rumbleSupported = true,
                            statesSupported = true,
                            supportsLibretroVFS = false,
                            skipDuplicateFrames = false,
                            supportedOnlyArchitectures = setOf("arm64-v8a"),
                            allowFrameCatchUp = false,
                            forceStandardAudioBuffer = false,
                        ),
                    ),
                    uniqueExtensions = listOf(),
                    supportedExtensions =
                        listOf(
                            "iso",
                            "chd",
                            "cue",
                            "m3u",
                            "cso",
                            "zso",
                            "gz",
                            "bin",
                            "mdf",
                            "elf",
                            "irx",
                        ),
                    hasMultiDiskSupport = true,
                ),
                GameSystem(
                    SystemID.GAMECUBE,
                    "Nintendo - GameCube",
                    R.string.game_system_title_gamecube,
                    R.string.game_system_abbr_gamecube,
                    listOf(
                        SystemCoreConfig(
                            CoreID.DOLPHIN,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.GAMECUBE),
                                    1 to arrayListOf(ControllerConfigs.GAMECUBE),
                                    2 to arrayListOf(ControllerConfigs.GAMECUBE),
                                    3 to arrayListOf(ControllerConfigs.GAMECUBE),
                                ),
                            rumbleSupported = true,
                            statesSupported = true,
                            // A lone .rvz is handed to Dolphin as a virtual file and crashes on open.
                            // The same file inside a zip is extracted to a real cache file and boots.
                            supportsLibretroVFS = false,
                            supportedOnlyArchitectures = setOf("arm64-v8a", "x86_64"),
                            defaultSettings =
                                listOf(
                                    CoreVariable("dolphin_renderer", "Hardware"),
                                    CoreVariable("dolphin_graphics_api", "OpenGL"),
                                    CoreVariable("dolphin_call_back_audio_method", "0"),
                                    CoreVariable("dolphin_fastmem", "disabled"),
                                    CoreVariable("dolphin_main_cpu_thread", "disabled"),
                                    CoreVariable("dolphin_efb_to_texture", "enabled"),
                                    CoreVariable("dolphin_xfb_to_texture_enable", "enabled"),
                                    CoreVariable("dolphin_immediate_xfb", "enabled"),
                                    CoreVariable("dolphin_defer_efb_copies", "enabled"),
                                    CoreVariable("dolphin_wait_for_shaders", "disabled"),
                                    CoreVariable("dolphin_texture_cache_accuracy", "512"),
                                    CoreVariable("dolphin_shader_compilation_mode", "0"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "dolphin_graphics_api",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OpenGL",
                                                R.string.value_graphics_api_opengl,
                                            ),
                                            ExposedSetting.Value(
                                                "Vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "dolphin_efb_scale",
                                        R.string.setting_dolphin_efb_scale,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "1",
                                                R.string.value_dolphin_res_1x,
                                            ),
                                            ExposedSetting.Value(
                                                "2",
                                                R.string.value_dolphin_res_2x,
                                            ),
                                            ExposedSetting.Value(
                                                "3",
                                                R.string.value_dolphin_res_3x,
                                            ),
                                            ExposedSetting.Value(
                                                "4",
                                                R.string.value_dolphin_res_4x,
                                            ),
                                        ),
                                    ),
                                ),
                            skipDuplicateFrames = false,
                            allowFrameCatchUp = false,
                            forceStandardAudioBuffer = false,
                        ),
                    ),
                    uniqueExtensions = listOf("gcm", "tgc"),
                    supportedExtensions = listOf("iso", "gcm", "gcz", "rvz", "ciso", "tgc", "m3u", "dol", "elf"),
                    hasMultiDiskSupport = true,
                ),
                GameSystem(
                    SystemID.WII,
                    "Nintendo - Wii",
                    R.string.game_system_title_wii,
                    R.string.game_system_abbr_wii,
                    listOf(
                        SystemCoreConfig(
                            CoreID.DOLPHIN,
                            controllerConfigs =
                                hashMapOf(
                                    0 to
                                        arrayListOf(
                                            ControllerConfigs.WII_SIDEWAYS,
                                            ControllerConfigs.WII_REMOTE,
                                            ControllerConfigs.WII_CLASSIC,
                                        ),
                                    1 to
                                        arrayListOf(
                                            ControllerConfigs.WII_SIDEWAYS,
                                            ControllerConfigs.WII_REMOTE,
                                            ControllerConfigs.WII_CLASSIC,
                                        ),
                                    2 to
                                        arrayListOf(
                                            ControllerConfigs.WII_SIDEWAYS,
                                            ControllerConfigs.WII_REMOTE,
                                            ControllerConfigs.WII_CLASSIC,
                                        ),
                                    3 to
                                        arrayListOf(
                                            ControllerConfigs.WII_SIDEWAYS,
                                            ControllerConfigs.WII_REMOTE,
                                            ControllerConfigs.WII_CLASSIC,
                                        ),
                                ),
                            rumbleSupported = true,
                            statesSupported = true,
                            // A lone .rvz is handed to Dolphin as a virtual file and crashes on open.
                            // The same file inside a zip is extracted to a real cache file and boots.
                            supportsLibretroVFS = false,
                            supportedOnlyArchitectures = setOf("arm64-v8a", "x86_64"),
                            defaultSettings =
                                listOf(
                                    CoreVariable("dolphin_renderer", "Hardware"),
                                    CoreVariable("dolphin_graphics_api", "OpenGL"),
                                    CoreVariable("dolphin_call_back_audio_method", "0"),
                                    CoreVariable("dolphin_fastmem", "disabled"),
                                    CoreVariable("dolphin_main_cpu_thread", "disabled"),
                                    CoreVariable("dolphin_efb_to_texture", "enabled"),
                                    CoreVariable("dolphin_xfb_to_texture_enable", "enabled"),
                                    CoreVariable("dolphin_immediate_xfb", "enabled"),
                                    CoreVariable("dolphin_defer_efb_copies", "enabled"),
                                    CoreVariable("dolphin_wait_for_shaders", "disabled"),
                                    CoreVariable("dolphin_texture_cache_accuracy", "512"),
                                    CoreVariable("dolphin_shader_compilation_mode", "0"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "dolphin_graphics_api",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OpenGL",
                                                R.string.value_graphics_api_opengl,
                                            ),
                                            ExposedSetting.Value(
                                                "Vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "dolphin_efb_scale",
                                        R.string.setting_dolphin_efb_scale,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "1",
                                                R.string.value_dolphin_res_1x,
                                            ),
                                            ExposedSetting.Value(
                                                "2",
                                                R.string.value_dolphin_res_2x,
                                            ),
                                            ExposedSetting.Value(
                                                "3",
                                                R.string.value_dolphin_res_3x,
                                            ),
                                            ExposedSetting.Value(
                                                "4",
                                                R.string.value_dolphin_res_4x,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "dolphin_sensor_bar_position",
                                        R.string.setting_dolphin_sensor_bar_position,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "0",
                                                R.string.value_dolphin_sensor_bar_bottom,
                                            ),
                                            ExposedSetting.Value(
                                                "1",
                                                R.string.value_dolphin_sensor_bar_top,
                                            ),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "dolphin_widescreen",
                                        R.string.setting_dolphin_widescreen,
                                    ),
                                    ExposedSetting(
                                        "dolphin_progressive_scan",
                                        R.string.setting_dolphin_progressive_scan,
                                    ),
                                ),
                            skipDuplicateFrames = false,
                            allowFrameCatchUp = false,
                            forceStandardAudioBuffer = false,
                        ),
                    ),
                    uniqueExtensions = listOf("wbfs", "wad"),
                    supportedExtensions = listOf("iso", "wbfs", "gcz", "rvz", "ciso", "wad", "m3u", "dol", "elf"),
                    hasMultiDiskSupport = true,
                ),
                GameSystem(
                    SystemID.DREAMCAST,
                    "Sega - Dreamcast",
                    R.string.game_system_title_dreamcast,
                    R.string.game_system_abbr_dreamcast,
                    listOf(
                        SystemCoreConfig(
                            CoreID.FLYCAST,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.DREAMCAST),
                                    1 to arrayListOf(ControllerConfigs.DREAMCAST),
                                    2 to arrayListOf(ControllerConfigs.DREAMCAST),
                                    3 to arrayListOf(ControllerConfigs.DREAMCAST),
                                ),
                            rumbleSupported = true,
                            statesSupported = true,
                            supportsLibretroVFS = false,
                            defaultSettings =
                                listOf(
                                    CoreVariable("flycast_threaded_rendering", "enabled"),
                                    CoreVariable("flycast_internal_resolution", "640x480"),
                                    CoreVariable("flycast_cable_type", "TV (Composite)"),
                                    CoreVariable("flycast_alpha_sorting", "Per-Triangle (normal)"),
                                    CoreVariable("flycast_anisotropic_filtering", "disabled"),
                                    CoreVariable("flycast_widescreen_hack", "disabled"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "flycast_internal_resolution",
                                        R.string.setting_flycast_internal_resolution,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "640x480",
                                                R.string.value_flycast_res_640x480,
                                            ),
                                            ExposedSetting.Value(
                                                "1280x960",
                                                R.string.value_flycast_res_1280x960,
                                            ),
                                            ExposedSetting.Value(
                                                "1920x1440",
                                                R.string.value_flycast_res_1920x1440,
                                            ),
                                            ExposedSetting.Value(
                                                "2560x1920",
                                                R.string.value_flycast_res_2560x1920,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "flycast_cable_type",
                                        R.string.setting_flycast_cable_type,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "TV (Composite)",
                                                R.string.value_flycast_cable_composite,
                                            ),
                                            ExposedSetting.Value(
                                                "TV (RGB)",
                                                R.string.value_flycast_cable_rgb,
                                            ),
                                            ExposedSetting.Value(
                                                "VGA (RGB)",
                                                R.string.value_flycast_cable_vga,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "flycast_alpha_sorting",
                                        R.string.setting_flycast_alpha_sorting,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Per-Strip (fast, least accurate)",
                                                R.string.value_flycast_alpha_sorting_strip,
                                            ),
                                            ExposedSetting.Value(
                                                "Per-Triangle (normal)",
                                                R.string.value_flycast_alpha_sorting_triangle,
                                            ),
                                            ExposedSetting.Value(
                                                "Per-Pixel (accurate, but slowest)",
                                                R.string.value_flycast_alpha_sorting_pixel,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "flycast_anisotropic_filtering",
                                        R.string.setting_flycast_anisotropic_filtering,
                                        arrayListOf(
                                            ExposedSetting.Value("disabled", R.string.value_flycast_af_off),
                                            ExposedSetting.Value("2", R.string.value_flycast_af_2x),
                                            ExposedSetting.Value("4", R.string.value_flycast_af_4x),
                                            ExposedSetting.Value("8", R.string.value_flycast_af_8x),
                                            ExposedSetting.Value("16", R.string.value_flycast_af_16x),
                                        ),
                                    ),
                                ),
                            exposedAdvancedSettings =
                                listOf(
                                    ExposedSetting(
                                        "flycast_widescreen_hack",
                                        R.string.setting_flycast_widescreen_hack,
                                    ),
                                    ExposedSetting(
                                        "flycast_threaded_rendering",
                                        R.string.setting_flycast_threaded_rendering,
                                    ),
                                ),
                            skipDuplicateFrames = false,
                        ),
                    ),
                    uniqueExtensions = listOf("cdi", "gdi", "lst"),
                    supportedExtensions = listOf("cdi", "gdi", "chd", "cue", "m3u", "lst"),
                    hasMultiDiskSupport = true,
                ),
                GameSystem(
                    SystemID.WII_U,
                    "Nintendo - Wii U",
                    R.string.game_system_title_wii_u,
                    R.string.game_system_abbr_wii_u,
                    listOf(
                        SystemCoreConfig(
                            CoreID.CEMU,
                            controllerConfigs =
                                hashMapOf(
                                    0 to
                                        arrayListOf(
                                            ControllerConfigs.WII_U_GAMEPAD,
                                            ControllerConfigs.WII_U_PRO,
                                        ),
                                    1 to
                                        arrayListOf(
                                            ControllerConfigs.WII_U_PRO,
                                            ControllerConfigs.WII_U_GAMEPAD,
                                        ),
                                    2 to
                                        arrayListOf(
                                            ControllerConfigs.WII_U_PRO,
                                            ControllerConfigs.WII_U_GAMEPAD,
                                        ),
                                    3 to
                                        arrayListOf(
                                            ControllerConfigs.WII_U_PRO,
                                            ControllerConfigs.WII_U_GAMEPAD,
                                        ),
                                ),
                            rumbleSupported = true,
                            statesSupported = false,
                            supportsLibretroVFS = false,
                            supportedOnlyArchitectures = setOf("arm64-v8a"),
                            defaultSettings =
                                listOf(
                                    CoreVariable("cemu_graphics_api", "Vulkan"),
                                    CoreVariable("cemu_cpu_mode", "recompiler_multi"),
                                    CoreVariable("cemu_screen_view", "tv"),
                                    CoreVariable("cemu_dual_screen_layout", "stacked"),
                                    CoreVariable("cemu_audio_volume", "100"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "cemu_graphics_api",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "Vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "cemu_cpu_mode",
                                        R.string.setting_cemu_cpu_mode,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "recompiler_multi",
                                                R.string.value_cemu_cpu_multi,
                                            ),
                                            ExposedSetting.Value(
                                                "recompiler_dual",
                                                R.string.value_cemu_cpu_dual,
                                            ),
                                            ExposedSetting.Value(
                                                "recompiler_single",
                                                R.string.value_cemu_cpu_single,
                                            ),
                                            ExposedSetting.Value(
                                                "interpreter",
                                                R.string.value_cemu_cpu_interpreter,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "cemu_screen_view",
                                        R.string.setting_cemu_screen_view,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "tv",
                                                R.string.value_cemu_screen_tv,
                                            ),
                                            ExposedSetting.Value(
                                                "pad",
                                                R.string.value_cemu_screen_pad,
                                            ),
                                            ExposedSetting.Value(
                                                "side_by_side",
                                                R.string.value_cemu_screen_side_by_side,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "cemu_audio_volume",
                                        R.string.setting_cemu_audio_volume,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "100",
                                                R.string.value_cemu_volume_100,
                                            ),
                                            ExposedSetting.Value(
                                                "80",
                                                R.string.value_cemu_volume_80,
                                            ),
                                            ExposedSetting.Value(
                                                "60",
                                                R.string.value_cemu_volume_60,
                                            ),
                                            ExposedSetting.Value(
                                                "40",
                                                R.string.value_cemu_volume_40,
                                            ),
                                            ExposedSetting.Value(
                                                "20",
                                                R.string.value_cemu_volume_20,
                                            ),
                                            ExposedSetting.Value(
                                                "0",
                                                R.string.value_cemu_volume_0,
                                            ),
                                        ),
                                    ),
                                ),
                            skipDuplicateFrames = false,
                            allowFrameCatchUp = false,
                            forceStandardAudioBuffer = true,
                        ),
                    ),
                    uniqueExtensions = listOf("wud", "wux", "wua", "rpx"),
                    supportedExtensions = listOf("wud", "wux", "wua", "iso", "rpx", "elf"),
                    hasTouchScreen = true,
                    hasMultiDiskSupport = false,
                ),
                GameSystem(
                    SystemID.PS3,
                    "Sony - PlayStation 3",
                    R.string.game_system_title_ps3,
                    R.string.game_system_abbr_ps3,
                    listOf(
                        SystemCoreConfig(
                            CoreID.ARMSX3,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.PS3_DUALSHOCK3),
                                    1 to arrayListOf(ControllerConfigs.PS3_DUALSHOCK3),
                                    2 to arrayListOf(ControllerConfigs.PS3_DUALSHOCK3),
                                    3 to arrayListOf(ControllerConfigs.PS3_DUALSHOCK3),
                                ),
                            statesSupported = true,
                            autoSaveSupported = false,
                            rumbleSupported = true,
                            supportedOnlyArchitectures = setOf("arm64-v8a"),
                            defaultSettings = com.omnidroid.lib.backend.ps3.Ps3GraphicsOptions.defaults,
                            exposedSettings = com.omnidroid.lib.backend.ps3.Ps3GraphicsOptions.settings,
                            exposedAdvancedSettings = com.omnidroid.lib.backend.ps3.Ps3GraphicsOptions.advancedSettings,
                        ),
                    ),
                    uniqueExtensions = emptyList(),
                    supportedExtensions = listOf("iso", "sfo"),
                    fastForwardSupport = false,
                ),
                GameSystem(
                    SystemID.PSVITA,
                    "Sony - PlayStation Vita",
                    R.string.game_system_title_psvita,
                    R.string.game_system_abbr_psvita,
                    listOf(
                        SystemCoreConfig(
                            CoreID.VITA3K,
                            controllerConfigs =
                                hashMapOf(
                                    0 to arrayListOf(ControllerConfigs.PSVITA),
                                ),
                            statesSupported = false,
                            autoSaveSupported = false,
                            rumbleSupported = false,
                            supportedOnlyArchitectures = setOf("arm64-v8a"),
                            defaultSettings = com.omnidroid.lib.backend.vita.VitaOptions.defaults,
                            exposedSettings = com.omnidroid.lib.backend.vita.VitaOptions.settings,
                            exposedAdvancedSettings = com.omnidroid.lib.backend.vita.VitaOptions.advancedSettings,
                        ),
                    ),
                    uniqueExtensions = listOf("vpk"),
                    // .zip/.7z/.rar dumps are recognised by their sce_sys/param.sfo during scanning.
                    supportedExtensions = listOf("vpk", "sfo", "zip", "7z", "rar"),
                    hasTouchScreen = true,
                    fastForwardSupport = false,
                ),
                GameSystem(
                    SystemID.SWITCH,
                    "Nintendo - Switch",
                    R.string.game_system_title_switch,
                    R.string.game_system_abbr_switch,
                    listOf(
                        SystemCoreConfig(
                            CoreID.SWITCH,
                            controllerConfigs =
                                hashMapOf(
                                    0 to
                                        arrayListOf(
                                            ControllerConfigs.SWITCH_PRO,
                                        ),
                                    1 to
                                        arrayListOf(
                                            ControllerConfigs.SWITCH_PRO,
                                        ),
                                    2 to
                                        arrayListOf(
                                            ControllerConfigs.SWITCH_PRO,
                                        ),
                                    3 to
                                        arrayListOf(
                                            ControllerConfigs.SWITCH_PRO,
                                        ),
                                ),
                            rumbleSupported = true,
                            statesSupported = false,
                            supportsLibretroVFS = false,
                            supportedOnlyArchitectures = setOf("arm64-v8a"),
                            defaultSettings =
                                listOf(
                                    CoreVariable("switch_docked_mode", "false"),
                                    CoreVariable("switch_resolution", "3"),
                                    CoreVariable("switch_async_shaders", "true"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "switch_docked_mode",
                                        R.string.setting_switch_docked_mode,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "false",
                                                R.string.value_switch_docked_handheld,
                                            ),
                                            ExposedSetting.Value(
                                                "true",
                                                R.string.value_switch_docked_docked,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "switch_resolution",
                                        R.string.setting_switch_resolution,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "1",
                                                R.string.value_switch_res_0_50x,
                                            ),
                                            ExposedSetting.Value(
                                                "2",
                                                R.string.value_switch_res_0_75x,
                                            ),
                                            ExposedSetting.Value(
                                                "3",
                                                R.string.value_switch_res_1_00x,
                                            ),
                                            ExposedSetting.Value(
                                                "5",
                                                R.string.value_switch_res_1_50x,
                                            ),
                                            ExposedSetting.Value(
                                                "6",
                                                R.string.value_switch_res_2_00x,
                                            ),
                                        ),
                                    ),
                                    ExposedSetting(
                                        "switch_async_shaders",
                                        R.string.setting_switch_async_shaders,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "true",
                                                R.string.value_switch_async_shaders_enabled,
                                            ),
                                            ExposedSetting.Value(
                                                "false",
                                                R.string.value_switch_async_shaders_disabled,
                                            ),
                                        ),
                                    ),
                                ),
                            skipDuplicateFrames = false,
                            allowFrameCatchUp = false,
                            forceStandardAudioBuffer = true,
                        ),
                    ),
                    uniqueExtensions = listOf("xci", "nsp", "nsz", "nso", "nca"),
                    supportedExtensions = listOf("xci", "nsp", "nsz", "nso", "nca"),
                    hasMultiDiskSupport = false,
                    hasTouchScreen = true,
                    // The engine has no call to change its speed.
                    fastForwardSupport = false,
                ),
            ) + LegacySystems.all()

        private val byIdCache by lazy { mapOf(*SYSTEMS.map { it.id.dbname to it }.toTypedArray()) }
        private val byExtensionCache by lazy {
            val mutableMap = mutableMapOf<String, GameSystem>()
            for (system in SYSTEMS) {
                for (extension in system.uniqueExtensions) {
                    mutableMap[extension.lowercase(Locale.US)] = system
                }
            }
            mutableMap.toMap()
        }

        fun findById(id: String): GameSystem = byIdCache.getValue(id)

        private fun pceConfig(
            core: CoreID,
            cd: Boolean = false,
        ) = SystemCoreConfig(
            core,
            rewind = RewindConfig(),
            requiredBIOSFiles = if (cd) listOf("syscard3.pce") else emptyList(),
            exposedSettings = if (cd && core == CoreID.GEARGRAFX) listOf(geargrafxCdRomModel) else emptyList(),
            controllerConfigs = hashMapOf(0 to arrayListOf(ControllerConfigs.PCE)),
        )

        fun all() = SYSTEMS

        fun getSupportedExtensions(): List<String> = SYSTEMS.flatMap { it.supportedExtensions }

        fun findSystemForCore(coreID: CoreID): List<GameSystem> =
            all().filter { system ->
                system.systemCoreConfigs.any {
                    it.coreID == coreID
                }
            }

        fun findByUniqueFileExtension(fileExtension: String): GameSystem? =
            byExtensionCache[fileExtension.lowercase(Locale.US)]
    }
}
