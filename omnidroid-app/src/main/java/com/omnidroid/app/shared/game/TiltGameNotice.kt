package com.omnidroid.app.shared.game

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.widget.Toast
import com.omnidroid.R

/** Tells the player, as a tilt game starts, that it is played by tilting the device. */
object TiltGameNotice {
    fun show(context: Context) {
        val message =
            if (hasAccelerometer(context)) {
                R.string.gbc_tilt_notice
            } else {
                R.string.gbc_tilt_notice_no_sensor
            }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private fun hasAccelerometer(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
}
