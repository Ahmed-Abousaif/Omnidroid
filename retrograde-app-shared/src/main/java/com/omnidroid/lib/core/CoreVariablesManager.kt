package com.omnidroid.lib.core

import android.content.SharedPreferences
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.SystemID
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.InvalidParameterException

class CoreVariablesManager(
    private val sharedPreferences: Lazy<SharedPreferences>,
    private val vulkan11Supported: Boolean,
) {
    suspend fun getOptionsForCore(
        systemID: SystemID,
        systemCoreConfig: SystemCoreConfig,
    ): List<CoreVariable> {
        val defaultMap = convertCoreVariablesToMap(systemCoreConfig.defaultSettings)
        val coreVariables = retrieveCustomCoreVariables(systemID, systemCoreConfig)
        val coreVariablesMap = (defaultMap + convertCoreVariablesToMap(coreVariables)).toMutableMap()

        if (systemID == SystemID.N64) {
            val res43 = coreVariablesMap["mupen64plus-43screensize"] ?: "320x240"
            coreVariablesMap["mupen64plus-169screensize"] = mapN64To169Resolution(res43)
        }

        if (systemID == SystemID.GAMECUBE || systemID == SystemID.WII) {
            coreVariablesMap["dolphin_call_back_audio_method"] = "0"
        }

        // Azahar fails to load if the device cannot provide its minimum Vulkan version.
        if (systemCoreConfig.coreID == CoreID.AZAHAR && !vulkan11Supported && coreVariablesMap[CITRA_API] == "Vulkan") {
            coreVariablesMap[CITRA_API] = "OpenGL"
        }

        return convertMapToCoreVariables(coreVariablesMap).map {
            CoreOptionNames.forCore(systemCoreConfig.coreID, it)
        }
    }

    private fun mapN64To169Resolution(res43: String): String {
        return when (res43) {
            "320x240" -> "640x360"
            "640x480" -> "960x540"
            "960x720" -> "1280x720"
            "1280x960" -> "1920x1080"
            "1600x1200" -> "1920x1080"
            "1920x1440" -> "2560x1440"
            "2240x1680" -> "2560x1440"
            "2560x1920" -> "3840x2160"
            "2880x2160" -> "3840x2160"
            "3200x2400" -> "3840x2160"
            "3520x2640" -> "7680x4320"
            "3840x2880" -> "7680x4320"
            else -> "640x360"
        }
    }

    private fun convertMapToCoreVariables(variablesMap: Map<String, String>): List<CoreVariable> {
        return variablesMap.entries.map { CoreVariable(it.key, it.value) }
    }

    private fun convertCoreVariablesToMap(coreVariables: List<CoreVariable>): Map<String, String> {
        return coreVariables.associate { it.key to it.value }
    }

    private suspend fun retrieveCustomCoreVariables(
        systemID: SystemID,
        systemCoreConfig: SystemCoreConfig,
    ): List<CoreVariable> =
        withContext(Dispatchers.IO) {
            val exposedKeys = systemCoreConfig.exposedSettings
            val exposedAdvancedKeys = systemCoreConfig.exposedAdvancedSettings

            val requestedKeys =
                (exposedKeys + exposedAdvancedKeys).map { it.key }
                    .map { computeSharedPreferenceKey(it, systemID.dbname) }

            CoreOptionNames.migrateSaved(sharedPreferences.get(), systemID)
            sharedPreferences.get().all.filter { it.key in requestedKeys }
                .map { (key, value) ->
                    val result =
                        when (value!!) {
                            is Boolean -> if (value as Boolean) "enabled" else "disabled"
                            is String -> value as String
                            else -> throw InvalidParameterException("Invalid setting in SharedPreferences")
                        }
                    CoreVariable(computeOriginalKey(key, systemID.dbname), result)
                }
        }

    companion object {
        private const val CITRA_API = "citra_graphics_api"
        private const val RETRO_OPTION_PREFIX = "cv"

        fun computeSharedPreferenceKey(
            retroVariableName: String,
            systemID: String,
        ): String {
            return "${computeSharedPreferencesPrefix(systemID)}$retroVariableName"
        }

        fun computeOriginalKey(
            sharedPreferencesKey: String,
            systemID: String,
        ): String {
            return sharedPreferencesKey.replace(computeSharedPreferencesPrefix(systemID), "")
        }

        private fun computeSharedPreferencesPrefix(systemID: String): String {
            return "${RETRO_OPTION_PREFIX}_${systemID}_"
        }
    }
}
