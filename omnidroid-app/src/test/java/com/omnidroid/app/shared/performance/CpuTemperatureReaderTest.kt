package com.omnidroid.app.shared.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CpuTemperatureReaderTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun thermalTree(vararg zones: Pair<String, String?>): File {
        val root = temporary.newFolder("thermal")
        zones.forEachIndexed { index, (type, temp) ->
            val zone = File(root, "thermal_zone$index").apply { mkdirs() }
            File(zone, "type").writeText("$type\n")
            if (temp != null) File(zone, "temp").writeText("$temp\n")
        }
        // Cooling devices live beside the zones and must be ignored.
        File(root, "cooling_device0").apply { mkdirs() }.resolve("type").writeText("cpu-cluster0\n")
        return root
    }

    private fun reader(
        root: File,
        batteryTenths: Int? = null,
    ) = CpuTemperatureReader(root) { batteryTenths }

    @Test fun recognisesCpuZoneNamesFromCommonVendors() {
        listOf(
            "cpu-0-0-usr",
            "cpu-1-3",
            "cpuss-0",
            "cpu_thermal",
            "tsens_tz_sensor1",
            "mtktscpu",
            "soc_thermal",
            "BIG",
            "LITTLE",
            "MID",
        ).forEach { assertTrue(it, CpuTemperatureReader.isCpuZoneType(it)) }
    }

    @Test fun ignoresNonCpuZones() {
        listOf("battery", "gpuss-0", "skin-therm", "xo-therm", "pm8150b_tz", "cpu-cooling", "cpufreq", "", "  ")
            .forEach { assertFalse(it, CpuTemperatureReader.isCpuZoneType(it)) }
    }

    @Test fun convertsEachUnitTheKernelUses() {
        assertEquals(45.0f, CpuTemperatureReader.toCelsius(45_000)!!, 0.001f)
        assertEquals(45.5f, CpuTemperatureReader.toCelsius(4_550)!!, 0.001f)
        assertEquals(45.0f, CpuTemperatureReader.toCelsius(450)!!, 0.001f)
        assertEquals(45.0f, CpuTemperatureReader.toCelsius(45)!!, 0.001f)
    }

    @Test fun rejectsImplausibleValues() {
        assertNull(CpuTemperatureReader.toCelsius(0))
        assertNull(CpuTemperatureReader.toCelsius(-5_000))
        assertNull(CpuTemperatureReader.toCelsius(250_000))
        assertNull(CpuTemperatureReader.parseZoneTemperature("not a number"))
        assertEquals(52.0f, CpuTemperatureReader.parseZoneTemperature(" 52000\n")!!, 0.001f)
    }

    @Test fun picksTheHottestCpuZone() {
        val root =
            thermalTree(
                "battery" to "60000",
                "cpu-0-0-usr" to "41000",
                "cpu-1-0-usr" to "57500",
                "gpuss-0" to "70000",
                "cpuss-0" to "49000",
            )
        val reading = reader(root, batteryTenths = 300).read()
        assertEquals(TemperatureReading(57.5f, TemperatureSource.CPU), reading)
    }

    @Test fun skipsUnreadableAndOffCpuZones() {
        val root = thermalTree("cpu-0-0-usr" to null, "cpu-1-0-usr" to "0", "mtktscpu" to "48000")
        assertEquals(48.0f, reader(root).readCpu()!!, 0.001f)
    }

    @Test fun selectsZonesOnlyFromThermalZoneDirectories() {
        val root = thermalTree("cpu-0-0" to "40000", "battery" to "30000")
        assertEquals(listOf("thermal_zone0"), CpuTemperatureReader.findCpuZones(root).map { it.name })
    }

    @Test fun fallsBackToTheBatteryWhenNoCpuZoneReads() {
        val root = thermalTree("battery" to "38000", "cpu-0-0" to null)
        assertEquals(TemperatureReading(38.2f, TemperatureSource.BATTERY), reader(root, batteryTenths = 382).read())
    }

    @Test fun fallsBackToTheBatteryWhenTheThermalTreeIsMissing() {
        val missing = File(temporary.root, "no-such-dir")
        assertEquals(TemperatureReading(31.0f, TemperatureSource.BATTERY), reader(missing, batteryTenths = 310).read())
    }

    @Test fun readsNothingWhenNeitherSourceWorks() {
        val missing = File(temporary.root, "no-such-dir")
        assertNull(reader(missing).read())
        assertNull(reader(missing, batteryTenths = 0).read())
    }
}
