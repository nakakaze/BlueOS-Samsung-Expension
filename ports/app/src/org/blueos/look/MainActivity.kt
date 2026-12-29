/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.look

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.blueos.arona.BlueOSSettings as K

/** Blue-chan to play with, and the way to the wallpaper and the widgets. */
class MainActivity : Activity() {
    private lateinit var stage: StageView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        stage = StageView(this) { false }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(dp(8), 0, dp(8), dp(8)) }
        fun button(text: Int, action: () -> Unit) = bar.addView(Button(this).apply {
            setText(text); isAllCaps = false; maxLines = 1
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        button(R.string.wallpaper, ::setWallpaper)
        button(R.string.widgets, ::addWidget)
        button(R.string.settings, ::settings)
        setContentView(FrameLayout(this).apply {
            addView(stage)
            addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
            setOnApplyWindowInsetsListener { _, insets ->
                bar.setPadding(dp(8), 0, dp(8), dp(8) + insets.getInsets(WindowInsets.Type.systemBars()).bottom)
                insets
            }
        })
    }

    override fun onStart() { super.onStart(); stage.show(true) }
    override fun onStop() { stage.show(false); super.onStop() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun setWallpaper() {
        try {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, LookWallpaper::class.java)))
        } catch (e: ActivityNotFoundException) {
            try { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
            catch (e: ActivityNotFoundException) { toast(R.string.no_live_wallpapers) }
        }
    }

    private fun addWidget() {
        val names = arrayOf(R.string.blueos_clock_widget_halo, R.string.blueos_clock_widget_card, R.string.blueos_clock_widget_tile,
            R.string.blueos_summary_widget, R.string.blueos_battery_widget).map(::getString).toTypedArray()
        AlertDialog.Builder(this).setTitle(R.string.widgets).setItems(names) { _, i ->
            val wm = AppWidgetManager.getInstance(this)
            if (!wm.isRequestPinAppWidgetSupported ||
                !wm.requestPinAppWidget(ComponentName(this, LookWidget.all[i].javaClass), null, null)) toast(R.string.pin_by_hand)
        }.show()
    }

    private fun settings() {
        val cr = contentResolver
        val name = EditText(this).apply { setHint(R.string.name_hint); setText(K.userName(cr, "")); isSingleLine = true }
        val voice = CheckBox(this).apply { setText(R.string.voice); isChecked = K.int(cr, K.ARONA_VOICE) == 0 }
        val wall = CheckBox(this).apply { setText(R.string.wallpaper_voice); isChecked = Settings.Secure.getInt(cr, Look.WALLPAPER_VOICE, 0) != 0 }
        val credit = TextView(this).apply {
            setText(R.string.credit)
            Linkify.addLinks(this, Linkify.WEB_URLS)
            movementMethod = LinkMovementMethod.getInstance()
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), 0)
            listOf<View>(name, voice, wall, credit).forEach(::addView)
        }
        AlertDialog.Builder(this).setTitle(R.string.settings).setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                Settings.Secure.putString(cr, K.USER_NAME, name.text.toString())
                Settings.Secure.putInt(cr, K.ARONA_VOICE, if (voice.isChecked) 0 else 2)
                Settings.Secure.putInt(cr, Look.WALLPAPER_VOICE, if (wall.isChecked) 1 else 0)
                LookWidget.all.forEach { it.refresh(this) }
            }.show()
    }

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_LONG).show()
}
