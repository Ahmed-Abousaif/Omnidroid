package com.omnidroid.app.shared.performance

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.io.File

/** Where a temperature reading comes from. Battery is the fallback when no CPU zone can be read. */
enum class TemperatureSource { CPU, BATTERY }

data class TemperatureReading(
    val celsius: Float,
    val source: TemperatureSource,
)

/**
 * Reads the device's CPU temperature from the thermal sysfs, falling back to the battery
 * temperature when no CPU zone is readable (SELinux blocks the zones on some devices).
 *
 * Android has no public API for CPU temperature: HardwarePropertiesManager needs a signature
 * permission. The thermal zones are readable on most devices, but their names, count and units
 * are vendor-specific, so this picks zones by name once and treats every failure as "no reading".
 * File reads block: call [read] off the main thread.
 */
class CpuTemperatureReader internal constructor(
    private val thermalRoot: File,
    private val batteryTenths: () -> Int?,
) {
    constructor(context: Context) : this(File(THERMAL_ROOT), { readBatteryTenths(context.applicationContext) })

    private val cpuZones: List<File> by lazy { findCpuZones(thermalRoot) }

    /** The hottest readable CPU zone, or the battery when no CPU zone reads; null if neither does. */
    fun read(): TemperatureReading? {
        readCpu()?.let { return TemperatureReading(it, TemperatureSource.CPU) }
        val battery = batteryTenths()?.let { it / 10f }?.takeIf(::isPlausible) ?: return null
        return TemperatureReading(battery, TemperatureSource.BATTERY)
    }

    internal fun readCpu(): Float? = cpuZones.mapNotNull(::readZone).maxOrNull()

    companion object {
        const val THERMAL_ROOT = "/sys/class/thermal"
        const val POLL_INTERVAL_MS = 2000L

        private val CPU_PREFIXES = listOf("cpu", "tsens")
        private val CPU_NAMES = setOf("mtktscpu", "soc_thermal", "soc-thermal", "big", "mid", "little")

        /**
         * Zone types that measure the CPU: Qualcomm (`cpu-0-0-usr`, `cpuss-0`, `tsens_tz_sensor1`),
         * MediaTek (`mtktscpu`), Exynos and Rockchip (`cpu_thermal`, `soc_thermal`), Tensor
         * (`BIG`, `MID`, `LITTLE`). Cooling devices and frequency nodes are left out.
         */
        internal fun isCpuZoneType(type: String): Boolean {
            val name = type.trim().lowercase()
            if (name.isEmpty()) return false
            if (name in CPU_NAMES) return true
            if ("cool" in name || "freq" in name) return false
            return CPU_PREFIXES.any(name::startsWith)
        }

        /**
         * The kernel's raw value in degrees Celsius. Most zones report millidegrees (45000), some
         * hundredths or tenths, a few whole degrees; a phone is never at 1000 °C nor at 0.045 °C,
         * so the magnitude tells them apart. Values outside a plausible range return null, since
         * some zones hold a fan speed or a cooling state rather than a temperature.
         */
        internal fun toCelsius(raw: Long): Float? {
            val celsius =
                when {
                    raw > 10_000 -> raw / 1000f
                    raw > 1_000 -> raw / 100f
                    raw > 200 -> raw / 10f
                    else -> raw.toFloat()
                }
            return celsius.takeIf(::isPlausible)
        }

        internal fun parseZoneTemperature(text: String): Float? = text.trim().toLongOrNull()?.let(::toCelsius)

        internal fun findCpuZones(root: File): List<File> =
            runCatching { root.listFiles { file -> file.name.startsWith("thermal_zone") } }
                .getOrNull()
                .orEmpty()
                .sortedBy { it.name }
                .filter { zone ->
                    val type = runCatching { File(zone, "type").readText() }.getOrNull()
                    type != null && isCpuZoneType(type)
                }

        private fun readZone(zone: File): Float? =
            runCatching { File(zone, "temp").readText() }.getOrNull()?.let(::parseZoneTemperature)

        // Zero is what an idle or switched-off sensor reports, not a real CPU temperature.
        private fun isPlausible(celsius: Float) = celsius > 0f && celsius < 150f

        private fun readBatteryTenths(context: Context): Int? =
            runCatching {
                // A sticky broadcast: passing no receiver returns the last value without registering.
                context
                    .registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                    ?.takeIf { it != Int.MIN_VALUE }
            }.getOrNull()
    }
}
