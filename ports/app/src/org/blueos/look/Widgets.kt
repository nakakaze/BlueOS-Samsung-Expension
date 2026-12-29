/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.look

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import org.blueos.arona.BlueOSSettings as K

/** BlueOS' widgets, adapted from its Clock and SystemUI: same layouts, only what an ordinary app may read. */
abstract class LookWidget : AppWidgetProvider() {
    abstract fun views(context: Context): RemoteViews?

    override fun onUpdate(context: Context, wm: AppWidgetManager, ids: IntArray) {
        val rv = views(context) ?: return
        ids.forEach { wm.updateAppWidget(it, rv) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action?.startsWith("android.appwidget.") != true) refresh(context)
    }

    fun refresh(context: Context) {
        val wm = AppWidgetManager.getInstance(context)
        onUpdate(context, wm, wm.getAppWidgetIds(ComponentName(context, javaClass)))
    }

    protected fun layout(context: Context, id: Int) = RemoteViews(context.packageName, id).apply {
        val transparency = K.int(context.contentResolver, K.WIDGET_TRANSPARENCY).coerceIn(0, 100)
        setInt(R.id.blueos_widget_bg, "setImageAlpha", (255 * (100 - transparency) + 50) / 100)
    }

    protected fun open(context: Context, intent: Intent): PendingIntent =
        PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    protected fun nextAlarm(context: Context): String? =
        context.getSystemService(AlarmManager::class.java).nextAlarmClock?.let {
            DateFormat.format(pattern(if (DateFormat.is24HourFormat(context)) "EHm" else "Ehma"), it.triggerTime).toString()
        }

    protected fun pattern(skeleton: String): String = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)

    companion object {
        val all get() = listOf(ClockHalo(), ClockCard(), ClockTile(), SummaryWidget(), BatteryWidget())

        fun wallpaperWantsDarkText(context: Context): Boolean =
            WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                ?.let { it.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 } ?: false
    }
}

abstract class ClockWidget : LookWidget() {
    protected fun clock(context: Context, id: Int, alarmFits: Boolean = true) = layout(context, id).apply {
        setOnClickPendingIntent(android.R.id.background, open(context, Intent(AlarmClock.ACTION_SHOW_ALARMS)))
        val date = pattern("EEEMMMd")
        setCharSequence(R.id.blueos_date, "setFormat12Hour", date)
        setCharSequence(R.id.blueos_date, "setFormat24Hour", date)
        val next = if (alarmFits) nextAlarm(context) else null
        val visible = if (next == null) View.GONE else View.VISIBLE
        setViewVisibility(R.id.blueos_alarm_icon, visible)
        setViewVisibility(R.id.blueos_next_alarm, visible)
        setTextViewText(R.id.blueos_next_alarm, next)
    }
}

class ClockCard : ClockWidget() {
    // One UI's rows are lower than BlueOS' (about 100 dp): the date only where it isn't cut off
    override fun views(context: Context) = RemoteViews(mapOf(
        SizeF(90f, 60f) to clock(context, R.layout.blueos_clock_widget_card, alarmFits = false).apply {
            setViewVisibility(R.id.blueos_date, View.GONE)
        },
        SizeF(90f, 118f) to clock(context, R.layout.blueos_clock_widget_card, alarmFits = false),
        SizeF(176f, 118f) to clock(context, R.layout.blueos_clock_widget_card),
        SizeF(300f, 60f) to clock(context, R.layout.blueos_clock_widget_card_wide)))
}

class ClockHalo : ClockWidget() {
    override fun views(context: Context) = clock(context,
        if (wallpaperWantsDarkText(context)) R.layout.blueos_clock_widget_halo_dark_text
        else R.layout.blueos_clock_widget_halo_light_text)
}

class ClockTile : ClockWidget() {
    override fun views(context: Context) = RemoteViews(mapOf(
        SizeF(90f, 90f) to tile(context, 30f),
        SizeF(90f, 140f) to tile(context, 40f),
        SizeF(90f, 180f) to tile(context, 56f)))

    private fun tile(context: Context, sp: Float) = clock(context, R.layout.blueos_clock_widget_tile).apply {
        setTextViewTextSize(R.id.blueos_hours, TypedValue.COMPLEX_UNIT_SP, sp)
        setTextViewTextSize(R.id.blueos_minutes, TypedValue.COMPLEX_UNIT_SP, sp)
    }
}

/** The greeting, the date and the next alarm. */
class SummaryWidget : LookWidget() {
    override fun views(context: Context): RemoteViews {
        schedule(context)
        return RemoteViews(mapOf(
            SizeF(180f, 40f) to build(context, twoLines = true),
            SizeF(330f, 40f) to build(context, twoLines = false)))
    }

    private fun build(context: Context, twoLines: Boolean) =
        layout(context, R.layout.blueos_summary_widget_light_text).apply {
            setViewVisibility(R.id.blueos_widget_bg, View.VISIBLE)
            // resources, so the launcher resolves them in its own theme
            for (id in intArrayOf(R.id.blueos_summary_greeting, R.id.blueos_summary_date, R.id.blueos_summary_next))
                setColorStateList(id, "setTextColor", R.color.blueos_widget_on_surface)
            for (id in intArrayOf(R.id.blueos_summary_sensei, R.id.blueos_summary_sensei_below))
                setColorStateList(id, "setTextColor", R.color.blueos_widget_primary)
            setColorStateList(R.id.blueos_summary_icon, "setImageTintList", R.color.blueos_widget_primary)

            val name = K.userName(context.contentResolver, context.getString(R.string.blueos_summary_sensei))
            setTextViewText(R.id.blueos_summary_greeting, context.getString(greeting()))
            setTextViewText(R.id.blueos_summary_sensei, name)
            setTextViewText(R.id.blueos_summary_sensei_below, name)
            setViewVisibility(R.id.blueos_summary_sensei, if (twoLines) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.blueos_summary_sensei_below, if (twoLines) View.VISIBLE else View.GONE)
            val date = pattern("EEEMMMd")
            setCharSequence(R.id.blueos_summary_date, "setFormat12Hour", date)
            setCharSequence(R.id.blueos_summary_date, "setFormat24Hour", date)
            val next = nextAlarm(context)
            val visible = if (next == null) View.GONE else View.VISIBLE
            setImageViewResource(R.id.blueos_summary_icon, R.drawable.blueos_ic_alarm)
            setViewVisibility(R.id.blueos_summary_icon, visible)
            setViewVisibility(R.id.blueos_summary_next, visible)
            setTextViewText(R.id.blueos_summary_next, next)
            setOnClickPendingIntent(android.R.id.background, open(context, Intent(context, MainActivity::class.java)))
        }

    private fun greeting() = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5 until 12 -> R.string.blueos_summary_morning
        in 12 until 17 -> R.string.blueos_summary_day
        in 17 until 23 -> R.string.blueos_summary_evening
        else -> R.string.blueos_summary_night
    }

    /** Redraw when the greeting changes. Inexact, doesn't wake the phone. */
    private fun schedule(context: Context) {
        val now = System.currentTimeMillis()
        val at = listOf(5, 12, 17, 23, 29).map { hour ->
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 1)
                add(Calendar.HOUR_OF_DAY, hour)
            }.timeInMillis
        }.first { it > now }
        context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, at, refreshIntent(context))
    }

    override fun onDisabled(context: Context) =
        context.getSystemService(AlarmManager::class.java).cancel(refreshIntent(context))

    private fun refreshIntent(context: Context) = PendingIntent.getBroadcast(context, 0,
        Intent(context, SummaryWidget::class.java).setAction("org.blueos.look.REFRESH"), PendingIntent.FLAG_IMMUTABLE)
}

/**
 * The charge as a ring. Android gives battery changes only to running apps: live while the wallpaper keeps us running,
 * else every 30 minutes. Headphones are left out: their charge needs a hidden API.
 */
class BatteryWidget : LookWidget() {
    override fun views(context: Context): RemoteViews? {
        val i = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val status = if (plugged) charging(context, level) else null
        return RemoteViews(mapOf(
            SizeF(40f, 40f) to R.layout.blueos_battery_widget_small,
            SizeF(110f, 40f) to R.layout.blueos_battery_widget_medium,
            SizeF(110f, 160f) to R.layout.blueos_battery_widget_large,
        ).mapValues { (_, id) ->
            layout(context, id).apply {
                setProgressBar(R.id.blueos_battery_ring, 100, level, false)
                setTextViewText(R.id.blueos_battery_level, NumberFormat.getPercentInstance().format(level / 100.0))
                setViewVisibility(R.id.blueos_battery_charging, if (plugged) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.blueos_battery_status, if (status != null) View.VISIBLE else View.GONE)
                setTextViewText(R.id.blueos_battery_status, status)
                setViewVisibility(R.id.blueos_headset, View.GONE)
                setOnClickPendingIntent(android.R.id.background, open(context, Intent(Intent.ACTION_POWER_USAGE_SUMMARY)))
            }
        })
    }

    private fun charging(context: Context, level: Int): String? {
        if (level >= 100) return context.getString(R.string.blueos_battery_widget_full)
        val left = context.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining()
        if (left <= 0) return null
        val minutes = (left + 59_999) / 60_000
        return context.getString(R.string.blueos_battery_widget_full_in, "%d:%02d".format(minutes / 60, minutes % 60))
    }

    companion object {
        private var last = ""

        fun watch(app: Context) {
            app.registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    val now = "${i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)}/${i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)}"
                    if (now == last) return                      // it also fires for voltage and temperature
                    last = now
                    BatteryWidget().refresh(c)
                }
            }, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
    }
}
