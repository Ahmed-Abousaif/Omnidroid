package com.omnidroid.app.mobile.feature.settings.graphicsapi

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.graphics.VulkanDetector
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class GraphicsApiSelectionViewModel(
    private val context: Context,
) : ViewModel() {

    class Factory(
        private val context: Context,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GraphicsApiSelectionViewModel(context) as T
        }
    }

    private data class GraphicsApiSystem(
        val systemId: SystemID,
        val variableKey: String,
        val options: List<String>,
        val defaultValue: String,
    )

    data class SystemGraphicsApiConfig(
        val system: GameSystem,
        val variableKey: String,
        val options: List<String>,
        val currentSelection: String,
    )

    private val _systemConfigs = MutableStateFlow<List<SystemGraphicsApiConfig>>(emptyList())
    val systemConfigs: StateFlow<List<SystemGraphicsApiConfig>> = _systemConfigs.asStateFlow()

    private val _isVulkanSupported = MutableStateFlow(false)
    val isVulkanSupported: StateFlow<Boolean> = _isVulkanSupported.asStateFlow()

    private val _vulkanVersion = MutableStateFlow<String?>(null)
    val vulkanVersion: StateFlow<String?> = _vulkanVersion.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _isVulkanSupported.value = VulkanDetector.isVulkanSupported(context)
            _vulkanVersion.value = VulkanDetector.getVulkanVersionString(context)
        }
        loadConfigurations()
    }

    fun loadConfigurations() {
        viewModelScope.launch(Dispatchers.IO) {
            val azaharVulkanSupported = VulkanDetector.isVulkan11Supported(context)
            val supportedSystems = listOf(
                GraphicsApiSystem(
                    SystemID.NINTENDO_3DS,
                    "citra_graphics_api",
                    if (azaharVulkanSupported) listOf("OpenGL", "Vulkan") else listOf("OpenGL"),
                    if (azaharVulkanSupported) "Vulkan" else "OpenGL",
                ),
                GraphicsApiSystem(SystemID.GAMECUBE, "dolphin_graphics_api", listOf("OpenGL", "Vulkan"), "OpenGL"),
                GraphicsApiSystem(SystemID.WII, "dolphin_graphics_api", listOf("OpenGL", "Vulkan"), "OpenGL"),
                GraphicsApiSystem(SystemID.PSP, "ppsspp_rendering_backend", listOf("OpenGL", "Vulkan"), "OpenGL"),
                GraphicsApiSystem(SystemID.PS2, "armsx2_renderer", listOf("OpenGL", "Vulkan", "Software"), "OpenGL"),
                GraphicsApiSystem(SystemID.WII_U, "cemu_graphics_api", listOf("Vulkan"), "Vulkan"),
            )

            val prefs = SharedPreferencesHelper.getSharedPreferences(context)
            val list = mutableListOf<SystemGraphicsApiConfig>()

            for (entry in supportedSystems) {
                val gameSystem = GameSystem.findById(entry.systemId.dbname) ?: continue
                val prefKey = CoreVariablesManager.computeSharedPreferenceKey(entry.variableKey, entry.systemId.dbname)
                val saved = prefs.getString(prefKey, entry.defaultValue) ?: entry.defaultValue
                val currentValue = saved.takeIf { it in entry.options } ?: entry.defaultValue

                list.add(
                    SystemGraphicsApiConfig(
                        system = gameSystem,
                        variableKey = entry.variableKey,
                        options = entry.options,
                        currentSelection = currentValue,
                    )
                )
            }
            _systemConfigs.value = list
        }
    }

    fun setGraphicsApi(systemId: SystemID, variableKey: String, value: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = SharedPreferencesHelper.getSharedPreferences(context)
            val prefKey = CoreVariablesManager.computeSharedPreferenceKey(variableKey, systemId.dbname)
            prefs.edit().putString(prefKey, value).apply()
            loadConfigurations()
        }
    }
}
