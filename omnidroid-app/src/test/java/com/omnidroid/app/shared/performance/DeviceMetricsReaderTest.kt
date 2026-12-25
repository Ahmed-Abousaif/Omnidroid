package com.omnidroid.app.shared.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeviceMetricsReaderTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun file(
        path: String,
        text: String,
    ) = File(temporary.root, path).apply { parentFile!!.mkdirs() }.writeText("$text\n")

    private fun reader(
        battery: () -> BatterySample? = { null },
        memory: Pair<Long, Long>? = null,
    ) = DeviceMetricsReader(temporary.root, { null }, battery, { memory })

    @Test fun blockedSensorsGiveNoReadings() {
        assertEquals(DeviceMetrics(), reader().read())
    }

    @Test fun cpuShowsTheFastestCoreAgainstTheFastestLimit() {
        file("devices/system/cpu/cpu0/cpufreq/scaling_cur_freq", "1800000")
        file("devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq", "2000000")
        file("devices/system/cpu/cpu7/cpufreq/scaling_cur_freq", "2400000")
        file("devices/system/cpu/cpu7/cpufreq/cpuinfo_max_freq", "3200000")
        file("devices/system/cpu/cpufreq/scaling_cur_freq", "9900000")
        val cpu = reader().read().cpuGhz!!
        assertEquals(2.4f, cpu.value, 0.001f)
        assertEquals(0.75f, cpu.fraction!!, 0.001f)
    }

    @Test fun gpuClockIsFoundOnAdrenoAndMali() {
        file("class/devfreq/soc-gpubus/cur_freq", "1")
        file("class/devfreq/13000000.mali/cur_freq", "400000000")
        file("class/devfreq/13000000.mali/max_freq", "800000000")
        assertEquals(Reading(400f, 800f), reader().read().gpuMhz)
        file("class/kgsl/kgsl-3d0/gpuclk", "475000000")
        assertEquals(Reading(475f, null), reader().read().gpuMhz)
    }

    @Test fun clockUnitsAreToldApartByMagnitude() {
        assertEquals(475f, DeviceMetricsReader.toMhz(475_000_000), 0f)
        assertEquals(475f, DeviceMetricsReader.toMhz(475_000), 0f)
        assertEquals(475f, DeviceMetricsReader.toMhz(475), 0f)
    }

    @Test fun batteryCurrentIsReadInEitherUnitAndDirection() {
        assertEquals(1_500_000L, DeviceMetricsReader.toMicroAmps(-1_500_000))
        assertEquals(1_500_000L, DeviceMetricsReader.toMicroAmps(1_500))
    }

    @Test fun powerAndTimeLeftComeFromTheBattery() {
        val metrics = reader({ BatterySample(1_500_000, 4_000, 3_000_000, discharging = true) }).read()
        assertEquals(6f, metrics.batteryWatts!!.value, 0.001f)
        assertEquals(120, metrics.batteryMinutesLeft)
    }

    @Test fun chargingHasNoTimeLeftAndABriefSpikeBarelyMovesIt() {
        var sample = BatterySample(1_000_000, 4_000, 4_000_000, discharging = true)
        val reader = reader({ sample })
        assertEquals(240, reader.read().batteryMinutesLeft)
        sample = sample.copy(microAmps = 2_000_000)
        assertEquals(218, reader.read().batteryMinutesLeft)
        sample = sample.copy(discharging = false)
        assertNull(reader.read().batteryMinutesLeft)
    }

    @Test fun memoryIsUsedOutOfTotal() {
        val gb = 1024L * 1024 * 1024
        assertEquals(Reading(3f, 12f), reader(memory = 3 * gb to 12 * gb).read().ramGb)
    }
}
