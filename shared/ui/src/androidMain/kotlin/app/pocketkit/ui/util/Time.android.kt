package app.pocketkit.ui.util

import java.time.Instant
import java.time.ZoneId

actual object PlatformTime {
    actual fun now(): Long = System.currentTimeMillis()
    actual fun parts(epochMs: Long): TimeParts {
        val t = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        return TimeParts(t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute, t.dayOfWeek.value, t.toLocalDate().toEpochDay())
    }
}
