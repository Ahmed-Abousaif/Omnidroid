package com.omnidroid.app.mobile.feature.settings.deviceprofile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.app.shared.deviceprofile.DeviceInfoCollector
import com.omnidroid.app.shared.deviceprofile.DeviceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DeviceProfileViewModel(appContext: Context) : ViewModel() {
    private val _profile = MutableStateFlow<DeviceProfile?>(null)

    /** Null while the device information is being collected. */
    val profile: StateFlow<DeviceProfile?> = _profile.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.Default) {
            _profile.value = DeviceInfoCollector.collect(appContext)
        }
    }

    class Factory(
        private val context: Context,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DeviceProfileViewModel(context.applicationContext) as T
        }
    }
}
