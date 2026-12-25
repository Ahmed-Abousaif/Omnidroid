package com.omnidroid.app.shared.performance

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.io.File
import kotlin.math.abs

/** A live value and the most it can be, when the device says. */
data class Reading(
    val value: Float,
    val max: Float? = null,
) {
    val fraction: Float? get() = max?.takeIf { it > 0f }?.let { (value / it).coerceIn(0f, 1f) }
}

/** Anything the device keeps to itself is null. */
data class DeviceMetrics(
    val temperature: TemperatureReading? = null,
    val cpuGhz: Reading? = null,
    val gpuMhz: Reading? = null,
    val batteryWatts: Reading? = null,
    val ramGb: Reading? = null,
    val batteryMinutesLeft: Int? = null,
)

/** What the battery reports. [microAmps] has no sign, as vendors disagree on its direction. */
internal data class BatterySample(
    val microAmps: Long,
    val milliVolts: Int,
    val chargeMicroAmpHours: Long?,
    val discharging: Boolean,
)

/**
 * Reads clocks, power and memory for the second-screen dashboard. Like the thermal zones, the
 * clocks live in vendor-specific sysfs files that some devices block, so every failure is
 * "no reading". File reads block: call [read] off the main thread, always from one caller.
 */
class DeviceMetricsReader internal constructor(
    private val sys: File,
    private val temperature: () -> TemperatureReading?,
    private val battery: () -> BatterySample?,
    private val memoryBytes: () -> Pair<Long, Long>?,
) {
    constructor(context: Context) : this(
        File("/sys"),
        CpuTemperatureReader(context)::read,
        { readBattery(context.applicationContext) },
        { readMemory(context.applicationContext) },
    )

    private val cpuPolicies: List<File> by lazy {
        File(sys, "devices/system/cpu")
            .children { CPU_DIRECTORY.matches(it) }
            .map { File(it, "cpufreq") }
    }
    private val cpuMaxGhz: Float? by lazy {
        cpuPolicies.mapNotNull { File(it, "cpuinfo_max_freq").readNumber() }.maxOrNull()?.let { it / KHZ_PER_GHZ }
    }
    private val gpuClocks: Pair<File, File>? by lazy { findGpuClocks() }
    private var averageMicroAmps: Double? = null

    fun read(): DeviceMetrics {
        val sample = battery()
        return DeviceMetrics(
            temperature = temperature(),
            cpuGhz = readCpu(),
            gpuMhz = readGpu(),
            batteryWatts = sample?.let(::watts),
            ramGb = memoryBytes()?.let { (used, total) -> Reading(used / BYTES_PER_GB, total / BYTES_PER_GB) },
            batteryMinutesLeft = minutesLeft(sample),
        )
    }

    /** The fastest core right now. */
    private fun readCpu(): Reading? =
        cpuPolicies
            .mapNotNull { File(it, "scaling_cur_freq").readNumber() }
            .maxOrNull()
            ?.takeIf { it > 0 }
            ?.let { Reading(it / KHZ_PER_GHZ, cpuMaxGhz) }

    private fun readGpu(): Reading? {
        val (current, max) = gpuClocks ?: return null
        val mhz = current.readNumber()?.takeIf { it > 0 }?.let(::toMhz) ?: return null
        return Reading(mhz, max.readNumber()?.takeIf { it > 0 }?.let(::toMhz))
    }

    private fun findGpuClocks(): Pair<File, File>? {
        val adreno = File(sys, "class/kgsl/kgsl-3d0")
        val samsung = File(sys, "kernel/gpu")
        val devfreq =
            File(sys, "class/devfreq")
                .children { name -> GPU_NAMES.any(name.lowercase()::contains) && "bus" !in name.lowercase() }
                .map { File(it, "cur_freq") to File(it, "max_freq") }
        return (
            listOf(
                File(adreno, "gpuclk") to File(adreno, "max_gpuclk"),
                File(samsung, "gpu_clock") to File(samsung, "gpu_max_clock"),
            ) + devfreq
        ).firstOrNull { (current, _) -> current.readNumber() != null }
    }

    private fun watts(sample: BatterySample): Reading? =
        (sample.microAmps / 1e6 * sample.milliVolts / 1e3)
            .toFloat()
            .takeIf { it > 0f && it < 200f }
            ?.let { Reading(it, POWER_GAUGE_WATTS) }

    /** Averaged over recent samples, since the current jumps with every scene of a game. */
    private fun minutesLeft(sample: BatterySample?): Int? {
        if (sample == null || !sample.discharging || sample.microAmps == 0L) {
            averageMicroAmps = null
            return null
        }
        val average = averageMicroAmps?.let { it * 0.9 + sample.microAmps * 0.1 } ?: sample.microAmps.toDouble()
        averageMicroAmps = average
        val charge = sample.chargeMicroAmpHours?.takeIf { it > 0 } ?: return null
        return (charge / average * 60).toInt().takeIf { it in 1..MAX_MINUTES_LEFT }
    }

    companion object {
        const val POLL_INTERVAL_MS = 2000L

        private const val KHZ_PER_GHZ = 1_000_000f
        private const val BYTES_PER_GB = 1024f * 1024f * 1024f
        private const val POWER_GAUGE_WATTS = 20f
        private const val MAX_MINUTES_LEFT = 48 * 60
        private val CPU_DIRECTORY = Regex("cpu\\d+")
        private val GPU_NAMES = listOf("gpu", "mali", "kgsl")

        /** Clock files hold Hz, kHz or MHz depending on the driver; the magnitude tells them apart. */
        internal fun toMhz(raw: Long): Float =
            when {
                raw >= 10_000_000 -> raw / 1_000_000f
                raw >= 10_000 -> raw / 1_000f
                else -> raw.toFloat()
            }

        /** Android asks for microamps, but some vendors report milliamps. No running device draws under 20 mA. */
        internal fun toMicroAmps(raw: Int): Long = abs(raw.toLong()).let { if (it < 20_000) it * 1_000 else it }

        private fun File.readNumber(): Long? = runCatching { readText().trim().toLongOrNull() }.getOrNull()

        private fun File.children(accept: (String) -> Boolean): List<File> =
            runCatching { listFiles { file -> accept(file.name) } }.getOrNull().orEmpty().sortedBy { it.name }

        private fun readMemory(context: Context): Pair<Long, Long>? {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
            return (info.totalMem - info.availMem to info.totalMem).takeIf { info.totalMem > 0 }
        }

        private fun readBattery(context: Context): BatterySample? =
            runCatching {
                val manager = context.getSystemService(BatteryManager::class.java)
                val current = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                // A sticky broadcast: passing no receiver returns the last value without registering.
                val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val milliVolts = status?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
                if (current == 0 || current == Int.MIN_VALUE || milliVolts <= 0) return null
                BatterySample(
                    microAmps = toMicroAmps(current),
                    milliVolts = milliVolts,
                    chargeMicroAmpHours =
                        manager
                            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                            .takeIf { it > 0 }
                            ?.toLong(),
                    discharging = status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0,
                )
            }.getOrNull()
    }
}
