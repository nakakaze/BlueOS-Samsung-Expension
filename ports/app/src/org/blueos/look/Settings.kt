/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.look

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

/**
 * Stands in for android.provider.Settings in the BlueOS library (build.sh swaps the import): on BlueOS the switches
 * live in Settings.Secure, which an ordinary app may not write. Here they are the app's own preferences.
 */
object Settings {
    private const val AUTHORITY = "org.blueos.look.settings"
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences("blueos", Context.MODE_PRIVATE)
    }

    object Secure {
        fun getUriFor(key: String): Uri = Uri.parse("content://$AUTHORITY/$key")
        fun getString(cr: ContentResolver, key: String): String? = prefs.getString(key, null)
        fun getInt(cr: ContentResolver, key: String, def: Int): Int = getString(cr, key)?.toIntOrNull() ?: def
        fun putInt(cr: ContentResolver, key: String, value: Int): Boolean = putString(cr, key, value.toString())
        fun putString(cr: ContentResolver, key: String, value: String?): Boolean {
            prefs.edit().putString(key, value).apply()
            cr.notifyChange(getUriFor(key), null)
            return true
        }
    }
}

/** Holds no data: observers can only register on a uri whose provider exists. */
class SettingsProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
