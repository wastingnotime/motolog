package org.wastingnotime.motolog.domain.ride

/** Timestamp-based windows. Invalid evidence resets continuity; missing GPS is never idle. */
object AutomaticDetection {
    const val VERSION = "auto-v2-configurable-duration"
    data class Settings(val startSeconds: Int = 15, val stopSeconds: Int = 300) {
        init {
            require(startSeconds in 1..120)
            require(stopSeconds in 1..3600)
        }
        // Snapshot the applied settings with each armed checkpoint and automatic ride.
        val checkpointVersion get() = "$VERSION|$startSeconds|$stopSeconds"
    }
    fun settingsFromVersion(version: String): Settings? {
        if (version == "auto-v1-start6-15s-4fix-6s-idle3-300s-10s") return Settings()
        val parts = version.split('|')
        if (parts.size != 3 || parts[0] != VERSION) return null
        return runCatching { Settings(parts[1].toInt(), parts[2].toInt()) }.getOrNull()
    }
    data class Window(val fixes: List<RideMetrics.Fix> = emptyList(), val idleSince: Long? = null)
    data class Result(val window: Window, val start: Boolean = false, val stop: Boolean = false)
    fun reduce(window: Window, fix: RideMetrics.Fix, recording: Boolean, settings: Settings = Settings()): Result {
        if (RideMetrics.rejection(fix) != null) return Result(Window())
        val last = window.fixes.lastOrNull()
        if (last != null && last.clockEpoch == fix.clockEpoch && fix.elapsed <= last.elapsed) return Result(Window())
        val continuous = last != null && RideMetrics.pair(last, fix).reason == null &&
            fix.elapsed - last.elapsed <= if (recording) 10_000 else 6_000
        if (recording) {
            val since = if (fix.speed!! <= 3.0 / 3.6)
                if (continuous) window.idleSince ?: fix.elapsed else fix.elapsed else null
            return Result(Window(listOf(fix), since), stop = since != null && fix.elapsed - since >= settings.stopSeconds * 1000L)
        }
        if (fix.speed!! < 6.0 / 3.6) return Result(Window())
        // More than 256 deliveries inside the configured window is outside requested cadence.
        // Reset safely rather than grow unbounded or discard committed candidate evidence.
        val fixes = if (continuous && window.fixes.size < 256) window.fixes + fix else listOf(fix)
        return Result(Window(fixes), start = fixes.size >= 4 && fix.elapsed - fixes.first().elapsed >= settings.startSeconds * 1000L)
    }
}
