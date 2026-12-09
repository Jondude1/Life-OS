package com.jondude.lifeos.hub

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.util.TimeZone

data class Event(
    val id: Long,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String,
    val calendar: String,
)

/**
 * Google Calendar, read and written through the phone's own calendar sync, so no extra sign-in is needed:
 * the Google account already on the phone is the source of truth.
 */
object CalendarRepo {
    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun events(ctx: Context, from: Long, to: Long): List<Event> {
        if (!hasPermission(ctx)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
        )
        val out = mutableListOf<Event>()
        try {
            ctx.contentResolver.query(uri, proj, "${CalendarContract.Instances.VISIBLE} = 1", null,
                "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val allDay = c.getInt(4) == 1
                    var start = c.getLong(2)
                    var end = c.getLong(3)
                    if (allDay) {
                        // All-day instances are stored in UTC midnight; shift them to local midnight.
                        val off = TimeZone.getDefault().getOffset(start)
                        start -= off; end -= off
                    }
                    out += Event(c.getLong(0), c.getString(1) ?: "(no title)", start, end, allDay,
                        c.getString(5) ?: "", c.getString(6) ?: "")
                }
            }
        } catch (_: SecurityException) {}
        return out.filter { it.end > from && it.start < to }
    }

    data class Target(val id: Long, val account: String, val name: String)

    /** The calendar new events go into: the primary calendar of the Google account on the phone. */
    fun target(ctx: Context): Target? {
        if (!hasPermission(ctx)) return null
        val proj = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.ACCOUNT_TYPE,
        )
        val all = mutableListOf<Pair<Target, Int>>()
        try {
            ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj,
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}",
                null, null)?.use { c ->
                while (c.moveToNext()) {
                    val google = c.getString(4) == "com.google"
                    val primary = c.getInt(3) == 1
                    val score = (if (google) 2 else 0) + (if (primary) 1 else 0)
                    all += Target(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "") to score
                }
            }
        } catch (_: SecurityException) {}
        return all.maxByOrNull { it.second }?.first
    }

    /** Adds an event with a reminder; returns its id, or null if there's no calendar to write to. */
    fun addEvent(ctx: Context, title: String, start: Long, minutes: Int, reminderMin: Int = 10): Long? {
        val cal = target(ctx) ?: return null
        val v = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, cal.id)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, start + minutes.coerceAtLeast(5) * 60_000L)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 1)
        }
        val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: return null
        val id = ContentUris.parseId(uri)
        try {
            ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, id)
                put(CalendarContract.Reminders.MINUTES, reminderMin)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            })
        } catch (_: Exception) {}
        return id
    }

    fun deleteEvent(ctx: Context, id: Long) {
        try {
            ctx.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null)
        } catch (_: Exception) {}
    }
}
