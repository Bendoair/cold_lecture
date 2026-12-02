package dev.coldlecture.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Battery comes from the OS the app runs on:
 * - Linux: /sys/class/power_supply (system batteries only, not mice/headsets).
 * - Windows: a PowerShell Win32_Battery query.
 * - Anything else: no battery reading (clock only).
 */
class DesktopDeviceStatus : DeviceStatus {
    private val os = System.getProperty("os.name").orEmpty().lowercase()

    override fun timeOfDay(): TimeOfDay = LocalTime.now().let { TimeOfDay(it.hour, it.minute) }

    override suspend fun batteryPercent(): Int? = withContext(Dispatchers.IO) {
        runCatching {
            when {
                os.contains("linux") -> linuxBattery()
                os.contains("windows") -> windowsBattery()
                else -> null
            }
        }.getOrNull()
    }

    private fun linuxBattery(): Int? {
        val supplies = File("/sys/class/power_supply").listFiles() ?: return null
        val levels = supplies
            .filter { File(it, "type").readOrNull() == "Battery" }
            // Peripheral batteries (wireless mouse, headset…) report scope "Device".
            .filter { File(it, "scope").readOrNull() != "Device" }
            .mapNotNull { File(it, "capacity").readOrNull()?.toIntOrNull() }
        if (levels.isEmpty()) return null
        return levels.average().roundToInt().coerceIn(0, 100)
    }

    private fun windowsBattery(): Int? {
        val process = ProcessBuilder(
            "powershell", "-NoProfile", "-NonInteractive", "-Command",
            "(Get-CimInstance -ClassName Win32_Battery | Measure-Object -Property EstimatedChargeRemaining -Average).Average",
        ).redirectErrorStream(true).start()
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return null
        }
        // Empty output on machines without a battery → null.
        val output = process.inputStream.bufferedReader().readText().trim()
        return output.replace(',', '.').toDoubleOrNull()?.roundToInt()?.coerceIn(0, 100)
    }

    private fun File.readOrNull(): String? = runCatching { readText().trim() }.getOrNull()
}
