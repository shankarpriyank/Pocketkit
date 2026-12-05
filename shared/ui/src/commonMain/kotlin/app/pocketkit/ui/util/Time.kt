package app.pocketkit.ui.util

/** Local wall-clock parts of an instant, from the platform's time zone. */
data class TimeParts(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val dayOfWeek: Int, val epochDay: Long)

expect object PlatformTime {
    fun now(): Long
    fun parts(epochMs: Long): TimeParts
}

private val weekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** "2 hours ago", "yesterday", "Monday", "12 Nov", as the Home screen's Recent list writes it. */
fun relativeTime(epochMs: Long, now: Long = PlatformTime.now()): String {
    val then = PlatformTime.parts(epochMs)
    val today = PlatformTime.parts(now)
    val diffMin = (now - epochMs) / 60_000
    return when {
        then.epochDay == today.epochDay -> when {
            diffMin < 1 -> "just now"
            diffMin < 60 -> if (diffMin == 1L) "1 minute ago" else "$diffMin minutes ago"
            else -> (diffMin / 60).let { if (it == 1L) "1 hour ago" else "$it hours ago" }
        }
        then.epochDay == today.epochDay - 1 -> "yesterday"
        today.epochDay - then.epochDay < 7 -> weekdays[then.dayOfWeek - 1]
        then.year == today.year -> "${then.day} ${months[then.month - 1]}"
        else -> "${then.day} ${months[then.month - 1]} ${then.year}"
    }
}

/** "Today", "Yesterday", "Monday", "12 Nov": group headings on the Recent screen. */
fun dayHeading(epochMs: Long, now: Long = PlatformTime.now()): String {
    val then = PlatformTime.parts(epochMs)
    val today = PlatformTime.parts(now)
    return when {
        then.epochDay == today.epochDay -> "Today"
        then.epochDay == today.epochDay - 1 -> "Yesterday"
        today.epochDay - then.epochDay < 7 -> weekdays[then.dayOfWeek - 1]
        then.year == today.year -> "${then.day} ${months[then.month - 1]}"
        else -> "${then.day} ${months[then.month - 1]} ${then.year}"
    }
}

/** "10:42". */
fun clockTime(epochMs: Long): String {
    val p = PlatformTime.parts(epochMs)
    return "${p.hour.toString().padStart(2, '0')}:${p.minute.toString().padStart(2, '0')}"
}

fun epochDayOf(epochMs: Long): Long = PlatformTime.parts(epochMs).epochDay
