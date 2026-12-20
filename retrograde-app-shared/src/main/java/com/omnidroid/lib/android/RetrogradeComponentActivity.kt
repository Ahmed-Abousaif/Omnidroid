package com.omnidroid.lib.android

import android.content.Context
import androidx.activity.ComponentActivity

abstract class RetrogradeComponentActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.attachTo(this)
    }
}
