/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

import android.content.Context;
import android.content.SharedPreferences;

/** What the user chose. The wallpaper and the app run in one process, so a change reaches the wallpaper at once. */
final class Prefs {
    static final String ACTIVE = "active";
    static final String VOICE = "voice";
    static final String SMOOTH = "smooth";
    static final String FOLDER = "folder";

    private Prefs() {}

    static SharedPreferences of(Context context) {
        return context.getSharedPreferences("blueos", Context.MODE_PRIVATE);
    }

    static String active(Context context) {
        return of(context).getString(ACTIVE, Library.BLUECHAN);
    }

    /** How close the camera is, 1 to 1.8: every scene remembers its own. */
    static float zoom(Context context, String id) {
        return 1f + of(context).getInt("zoom:" + id, 0) / 100f;
    }

    /** Where the camera looks, -1 (left) to 1 (right). */
    static float pan(Context context, String id) {
        return of(context).getInt("pan:" + id, 0) / 100f;
    }
}
