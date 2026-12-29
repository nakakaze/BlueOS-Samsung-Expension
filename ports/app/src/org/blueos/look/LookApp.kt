/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.look

import android.app.Application
import android.app.WallpaperManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File

class LookApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Settings.init(base)
        Look.init(base)
    }

    override fun onCreate() {
        super.onCreate()
        BatteryWidget.watch(this)
        // the clock without a card: dark or light text by the wallpaper
        WallpaperManager.getInstance(this).addOnColorsChangedListener(
            { _, _ -> ClockHalo().refresh(this) }, Handler(Looper.getMainLooper()))
    }
}

/** Where Blue-chan's files are: the BlueOS library reads plain files, so they are unpacked from the apk once. */
object Look {
    /** Takes the place of /data/misc/blueos (BlueOSMedia.ADDED). */
    lateinit var mediaDir: String
        private set

    /** The wallpaper's own voice switch: off until the user wants her to speak on the home screen. */
    const val WALLPAPER_VOICE = "look_wallpaper_voice"

    fun init(context: Context) {
        val root = File(context.filesDir, "blueos")
        mediaDir = root.path
        val done = File(root, ".version")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (done.isFile && done.readText() == version) return
        root.deleteRecursively()
        copy(context, "blueos", root)
        done.writeText(version)
    }

    private fun copy(context: Context, asset: String, to: File) {
        val children = context.assets.list(asset).orEmpty()
        if (children.isEmpty()) {
            to.parentFile?.mkdirs()
            context.assets.open(asset).use { i -> to.outputStream().use { i.copyTo(it) } }
        } else children.forEach { copy(context, "$asset/$it", File(to, it)) }
    }
}
