package com.lydphonesync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import org.json.JSONArray
import org.json.JSONObject

/** Read-only snapshot of calendar definitions and events, including recurrence rules. */
object CalendarBackup {
    fun collect(context: Context): String {
        check(context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            "Calendar permission is not granted"
        }
        val calendars = JSONArray()
        val calendarIds = mutableSetOf<String>()
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.VISIBLE),
            null, null, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME + " COLLATE NOCASE ASC"
        )?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
            val name = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
            val type = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
            val visible = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.VISIBLE)
            while (cursor.moveToNext()) {
                val calendarId = cursor.getString(id) ?: continue
                calendarIds.add(calendarId)
                calendars.put(JSONObject()
                    .put("local_id", calendarId)
                    .put("name", cursor.getString(name) ?: "Calendar")
                    .put("account_type", cursor.getString(type) ?: "")
                    .put("visible", cursor.getInt(visible) != 0))
            }
        }

        val events = JSONArray()
        val fields = listOf(
            "local_id", "calendar_local_id", "title", "description", "location",
            "dtstart", "dtend", "timezone", "all_day", "rrule", "rdate", "exdate",
            "duration", "availability", "status"
        )
        val providerColumns = listOf(
            CalendarContract.Events._ID, CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE, CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.EVENT_LOCATION, CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND, CalendarContract.Events.EVENT_TIMEZONE,
            CalendarContract.Events.ALL_DAY, CalendarContract.Events.RRULE,
            CalendarContract.Events.RDATE, CalendarContract.Events.EXDATE,
            CalendarContract.Events.DURATION, CalendarContract.Events.AVAILABILITY,
            CalendarContract.Events.STATUS
        )
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI, providerColumns.toTypedArray(),
            null, null, CalendarContract.Events.DTSTART + " ASC"
        )?.use { cursor ->
            val indexes = providerColumns.map { cursor.getColumnIndexOrThrow(it) }
            while (cursor.moveToNext()) {
                val calendarId = cursor.getString(indexes[1]) ?: continue
                if (!calendarIds.contains(calendarId)) continue
                val event = JSONObject()
                fields.forEachIndexed { index, field ->
                    if (field == "all_day") event.put(field, cursor.getInt(indexes[index]) != 0)
                    else {
                        val value = cursor.getString(indexes[index])
                        event.put(field, value ?: JSONObject.NULL)
                    }
                }
                events.put(event)
            }
        }
        return JSONObject().put("format", 1).put("calendars", calendars)
            .put("events", events).toString()
    }
}
