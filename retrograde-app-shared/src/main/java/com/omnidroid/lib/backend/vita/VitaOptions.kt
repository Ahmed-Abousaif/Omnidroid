package com.omnidroid.lib.backend.vita

import com.omnidroid.lib.R
import com.omnidroid.lib.core.CoreVariable
import com.omnidroid.lib.library.ExposedSetting

/** Curated Vita3K controls shown in Omnidroid's settings. Engine internals stay private. */
object VitaOptions {
    enum class Kind { NUMBER, STRING, BOOL }

    data class Option(
        val key: String,
        /** Vita3K config key, or a "host." key handled by Omnidroid's engine host. */
        val engineKey: String,
        val title: Int,
        val default: String,
        val kind: Kind,
        val choices: List<ExposedSetting.Value>,
        val advanced: Boolean,
        val restartRequired: Boolean,
    ) {
        fun exposed() = ExposedSetting(key, title, ArrayList(choices))

        fun accepts(value: String) = choices.any { it.key == value }

        fun storedValue(raw: Any?): String {
            val value =
                when (raw) {
                    is Boolean -> if (raw) "enabled" else "disabled"
                    is String -> raw
                    else -> default
                }
            return value.takeIf(::accepts) ?: default
        }

        /** The JSON value the engine host expects for [value]. */
        fun json(value: String): String {
            val selected = value.takeIf(::accepts) ?: default
            return when (kind) {
                Kind.NUMBER -> selected
                Kind.BOOL -> (selected == "enabled").toString()
                Kind.STRING -> org.json.JSONObject.quote(selected)
            }
        }
    }

    private fun bool(
        key: String,
        engineKey: String,
        title: Int,
        default: Boolean,
        on: Int,
        off: Int,
        advanced: Boolean,
        restartRequired: Boolean = true,
    ) = Option(
        key,
        engineKey,
        title,
        if (default) "enabled" else "disabled",
        Kind.BOOL,
        if (default) {
            listOf(ExposedSetting.Value("enabled", on), ExposedSetting.Value("disabled", off))
        } else {
            listOf(ExposedSetting.Value("disabled", off), ExposedSetting.Value("enabled", on))
        },
        advanced,
        restartRequired,
    )

    val all =
        listOf(
            Option(
                "vita_resolution",
                "resolution-multiplier",
                R.string.setting_vita_resolution,
                "1",
                Kind.NUMBER,
                listOf(
                    ExposedSetting.Value("1", R.string.value_vita_resolution_0),
                    ExposedSetting.Value("1.5", R.string.value_vita_resolution_1),
                    ExposedSetting.Value("2", R.string.value_vita_resolution_2),
                    ExposedSetting.Value("0.75", R.string.value_vita_resolution_3),
                ),
                advanced = false,
                restartRequired = true,
            ),
            bool(
                "vita_vsync",
                "v-sync",
                R.string.setting_vita_vsync,
                true,
                R.string.value_vita_vsync_0,
                R.string.value_vita_vsync_1,
                advanced = false,
                restartRequired = false,
            ),
            Option(
                "vita_anisotropic",
                "anisotropic-filtering",
                R.string.setting_vita_anisotropic,
                "1",
                Kind.NUMBER,
                listOf(
                    ExposedSetting.Value("1", R.string.value_vita_anisotropic_0),
                    ExposedSetting.Value("2", R.string.value_vita_anisotropic_1),
                    ExposedSetting.Value("4", R.string.value_vita_anisotropic_2),
                    ExposedSetting.Value("8", R.string.value_vita_anisotropic_3),
                    ExposedSetting.Value("16", R.string.value_vita_anisotropic_4),
                ),
                advanced = false,
                restartRequired = true,
            ),
            Option(
                "vita_screen_filter",
                "screen-filter",
                R.string.setting_vita_screen_filter,
                "Bilinear",
                Kind.STRING,
                listOf(
                    ExposedSetting.Value("Bilinear", R.string.value_vita_screen_filter_0),
                    ExposedSetting.Value("Nearest", R.string.value_vita_screen_filter_1),
                    ExposedSetting.Value("Bicubic", R.string.value_vita_screen_filter_2),
                    ExposedSetting.Value("FSR", R.string.value_vita_screen_filter_3),
                ),
                advanced = false,
                restartRequired = true,
            ),
            bool(
                "vita_fps_hack",
                "fps-hack",
                R.string.setting_vita_fps_hack,
                false,
                R.string.value_vita_fps_hack_1,
                R.string.value_vita_fps_hack_0,
                advanced = false,
            ),
            Option(
                "vita_touch_mode",
                "host.touch-mode",
                R.string.setting_vita_touch_mode,
                "0",
                Kind.NUMBER,
                listOf(
                    ExposedSetting.Value("0", R.string.value_vita_touch_mode_0),
                    ExposedSetting.Value("1", R.string.value_vita_touch_mode_1),
                    ExposedSetting.Value("2", R.string.value_vita_touch_mode_2),
                ),
                advanced = false,
                restartRequired = false,
            ),
            bool(
                "vita_shader_cache",
                "shader-cache",
                R.string.setting_vita_shader_cache,
                true,
                R.string.value_vita_shader_cache_0,
                R.string.value_vita_shader_cache_1,
                advanced = true,
            ),
            bool(
                "vita_async_pipelines",
                "async-pipeline-compilation",
                R.string.setting_vita_async_pipelines,
                false,
                R.string.value_vita_async_pipelines_1,
                R.string.value_vita_async_pipelines_0,
                advanced = true,
            ),
            bool(
                "vita_accurate_scheduling",
                "accurate-thread-scheduling",
                R.string.setting_vita_accurate_scheduling,
                true,
                R.string.value_vita_accurate_scheduling_0,
                R.string.value_vita_accurate_scheduling_1,
                advanced = true,
            ),
            Option(
                "vita_memory_mapping",
                "memory-mapping",
                R.string.setting_vita_memory_mapping,
                "page-table",
                Kind.STRING,
                listOf(
                    ExposedSetting.Value("page-table", R.string.value_vita_memory_mapping_0),
                    ExposedSetting.Value("native-buffer", R.string.value_vita_memory_mapping_1),
                    ExposedSetting.Value("double-buffer", R.string.value_vita_memory_mapping_2),
                ),
                advanced = true,
                restartRequired = true,
            ),
            bool(
                "vita_high_accuracy",
                "high-accuracy",
                R.string.setting_vita_high_accuracy,
                true,
                R.string.value_vita_high_accuracy_0,
                R.string.value_vita_high_accuracy_1,
                advanced = true,
            ),
        )

    val defaults get() = all.map { CoreVariable(it.key, it.default) }
    val settings get() = all.filterNot { it.advanced }.map { it.exposed() }
    val advancedSettings get() = all.filter { it.advanced }.map { it.exposed() }
}
