/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

import android.app.Activity;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.TextView;
import android.widget.Toast;

/** What both screens share. */
final class Ui {
    private Ui() {}

    static int dp(Context context, float v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable round(Context context, int colour, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(context, radius));
        return d;
    }

    static TextView text(Context context, CharSequence text, float sp, int colour) {
        TextView t = new TextView(context);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(context.getColor(colour));
        return t;
    }

    static TextView button(Context context, int text, boolean strong, View.OnClickListener click) {
        TextView t = text(context, context.getString(text), 15, strong ? R.color.on_accent : R.color.accent);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setPadding(dp(context, 18), dp(context, 13), dp(context, 18), dp(context, 13));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080),
                round(context, context.getColor(strong ? R.color.accent : R.color.soft), 24), null));
        t.setOnClickListener(click);
        return t;
    }

    /** From Android 15 on the app is drawn under the status and navigation bars. */
    static void keepClearOfBars(View view, boolean top) {
        int left = view.getPaddingLeft();
        int above = view.getPaddingTop();
        int right = view.getPaddingRight();
        int below = view.getPaddingBottom();
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            int l;
            int t;
            int r;
            int b;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
                l = i.left;
                t = i.top;
                r = i.right;
                b = i.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft();
                t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight();
                b = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left + l, above + (top ? t : 0), right + r, below + b);
            return insets;
        });
    }

    /** Our wallpaper is on the home or lock screen already: a new choice shows up there by itself. */
    static boolean isSet(Context context) {
        WallpaperManager manager = WallpaperManager.getInstance(context);
        if (ours(context, manager.getWallpaperInfo())) return true;
        return Build.VERSION.SDK_INT >= 34 && ours(context, manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK));
    }

    private static boolean ours(Context context, WallpaperInfo info) {
        return info != null && context.getPackageName().equals(info.getPackageName());
    }

    /** The system's own preview with its «Set» button: only the user can set a live wallpaper. */
    static void openSystemPreview(Activity activity) {
        try {
            activity.startActivity(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(activity, SceneWallpaper.class)));
        } catch (ActivityNotFoundException | SecurityException e) {
            try {
                activity.startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (ActivityNotFoundException | SecurityException none) {
                Toast.makeText(activity, R.string.no_live_wallpapers, Toast.LENGTH_LONG).show();
            }
        }
    }
}
