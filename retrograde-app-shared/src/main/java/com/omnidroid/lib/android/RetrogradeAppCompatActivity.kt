package com.omnidroid.lib.android

import android.content.Context
import androidx.appcompat.app.AppCompatActivity

abstract class RetrogradeAppCompatActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.attachTo(this)
    }
}
