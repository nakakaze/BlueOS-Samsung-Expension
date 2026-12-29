/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.look

import android.app.Presentation
import android.app.WallpaperColors
import android.content.res.Configuration
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.service.wallpaper.WallpaperService
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.WindowManager

/**
 * BlueOS draws her in SystemUI's and the launcher's windows. An app has neither, so the wallpaper's surface becomes a
 * private virtual display with a window of our own: the views run in it unchanged, hardware accelerated.
 */
class LookWallpaper : WallpaperService() {
    private val engines = mutableSetOf<E>()

    override fun onCreateEngine(): Engine = E()

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        engines.forEach { it.themeChanged() }
    }

    inner class E : Engine() {
        private var display: VirtualDisplay? = null
        private var window: StageWindow? = null
        private var dark = StageView.dark(this@LookWallpaper)

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            engines += this
            setTouchEventsEnabled(true)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            val d = display
            if (d == null) open(holder, w, h)
            else {
                d.resize(w, h, resources.configuration.densityDpi)
                d.surface = holder.surface
            }
        }

        private fun open(holder: SurfaceHolder, w: Int, h: Int) {
            val d = getSystemService(DisplayManager::class.java).createVirtualDisplay(
                "BlueOSLook", w, h, resources.configuration.densityDpi, holder.surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY) ?: return
            display = d
            window = StageWindow(d.display).also { it.show(); it.stage.show(isVisible) }
        }

        private fun close() {
            window?.stage?.show(false)
            window?.dismiss()
            window = null
            display?.release()
            display = null
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            close()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            engines -= this
            close()
            super.onDestroy()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            window?.stage?.show(visible)
        }

        override fun onTouchEvent(e: MotionEvent) {
            window?.stage?.dispatchTouchEvent(e)
        }

        /** The system palette follows the wallpaper: BlueOS blue, unless the user picked another one. */
        override fun onComputeColors(): WallpaperColors {
            val c = StageView.colors(this@LookWallpaper)
            return WallpaperColors(Color.valueOf(0xFF2D7BFF.toInt()), Color.valueOf(c[1]), Color.valueOf(c[2]),
                if (dark) WallpaperColors.HINT_SUPPORTS_DARK_THEME else WallpaperColors.HINT_SUPPORTS_DARK_TEXT)
        }

        fun themeChanged() {
            val now = StageView.dark(this@LookWallpaper)
            if (now == dark) return
            dark = now
            val h = surfaceHolder
            if (display != null) {
                val size = h.surfaceFrame
                close()
                open(h, size.width(), size.height())
            }
            notifyColorsChanged()
        }
    }

    private inner class StageWindow(display: Display) : Presentation(this@LookWallpaper, display) {
        lateinit var stage: StageView
            private set

        override fun onCreate(state: Bundle?) {
            super.onCreate(state)
            window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window?.setBackgroundDrawable(null)
            stage = StageView(context) {
                Settings.Secure.getInt(contentResolver, Look.WALLPAPER_VOICE, 0) == 0
            }
            setContentView(stage)
        }
    }
}
