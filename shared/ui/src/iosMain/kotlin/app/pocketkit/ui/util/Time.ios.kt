package app.pocketkit.ui.util

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitWeekday
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970

actual object PlatformTime {
    actual fun now(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
    actual fun parts(epochMs: Long): TimeParts {
        val date = NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0)
        val calendar = NSCalendar.currentCalendar
        val units = NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or NSCalendarUnitMinute or NSCalendarUnitWeekday
        val c = calendar.components(units, date)
        val offsetSeconds = NSTimeZone.localTimeZone.secondsFromGMTForDate(date)
        val epochDay = Math.floorDiv(epochMs / 1000 + offsetSeconds, 86_400L)
        // NSCalendar weekday: 1 = Sunday. Convert to ISO: 1 = Monday.
        val iso = ((c.weekday.toInt() + 5) % 7) + 1
        return TimeParts(c.year.toInt(), c.month.toInt(), c.day.toInt(), c.hour.toInt(), c.minute.toInt(), iso, epochDay)
    }
}

private object Math {
    fun floorDiv(a: Long, b: Long): Long {
        val q = a / b
        return if ((a % b != 0L) && ((a xor b) < 0)) q - 1 else q
    }
}
