package com.example.simulation

import com.example.core.astronomy.OrbitalMechanics

enum class TimeSpeedPreset(val label: String, val multiplier: Double) {
    PAUSE("Paused", 0.0),
    REALTIME("1× Real", 1.0),
    FAST_100("100×", 100.0),
    FAST_10K("10k×", 10_000.0),
    DAY_PER_SEC("1 day/s", 86_400.0),
    MONTH_PER_SEC("1 mo/s", 2_592_000.0),
    YEAR_PER_SEC("1 yr/s", 31_557_600.0),
    REV_DAY("-1 day/s", -86_400.0),
    REV_YEAR("-1 yr/s", -31_557_600.0)
}

/**
 * Frame-rate-independent simulation clock advancing J2000 days using real wall-clock delta seconds.
 */
class SimulationClock {
    @Volatile
    var j2000Days: Double = OrbitalMechanics.currentJ2000Days()
        private set

    @Volatile
    var timeScale: Double = 1.0

    @Volatile
    var isPaused: Boolean = false

    fun step(deltaRealSeconds: Double) {
        if (isPaused || timeScale == 0.0) return
        val dt = deltaRealSeconds.coerceIn(0.0, 0.1)
        j2000Days += (dt * timeScale) / 86_400.0
    }

    fun setPreset(preset: TimeSpeedPreset) {
        if (preset == TimeSpeedPreset.PAUSE) {
            isPaused = true
        } else {
            isPaused = false
            timeScale = preset.multiplier
        }
    }

    fun togglePause(): Boolean {
        isPaused = !isPaused
        return isPaused
    }

    fun resetToPresent() {
        j2000Days = OrbitalMechanics.currentJ2000Days()
    }

    fun jumpByDays(days: Double) {
        j2000Days += days
    }
}
