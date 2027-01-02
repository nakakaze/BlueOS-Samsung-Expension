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
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;

/** One character on the whole screen: try her, choose the part of the picture, make her the wallpaper. */
public final class PreviewActivity extends Activity {
    static final String ID = "id";

    private String id;
    private SceneView view;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        id = getIntent().getStringExtra(ID);
        if (id == null) {
            finish();
            return;
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0D1626);
        view = new SceneView(this);
        root.addView(view);
        TextView loading = Ui.text(this, getString(R.string.loading), 15, R.color.on_accent);
        root.addView(loading, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(controls(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);

        new Thread(() -> {
            Scene scene = null;
            try {
                scene = Scene.load(getApplicationContext(), id);
            } catch (IOException e) {
                Log.e("BlueOSApp", "Can't load " + id, e);
            }
            Scene loaded = scene;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (loaded == null) {
                    Toast.makeText(this, R.string.cant_read, Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                loading.setVisibility(View.GONE);
                view.show(loaded);
            });
        }, "BlueOSScene").start();
    }

    private View controls() {
        LinearLayout outer = new LinearLayout(this);
        outer.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.round(this, getColor(R.color.panel), 28));
        int gap = Ui.dp(this, 16);
        panel.setPadding(gap, gap, gap, gap);
        panel.setClickable(true);
        panel.addView(Ui.text(this, Library.title(this, id), 20, R.color.text));

        LinearLayout sliders = new LinearLayout(this);
        sliders.setOrientation(LinearLayout.VERTICAL);
        sliders.setVisibility(View.GONE);
        sliders.addView(slider(R.string.position, "pan:" + id, -100, 100));
        sliders.addView(slider(R.string.zoom, "zoom:" + id, 0, 80));
        panel.addView(sliders);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, Ui.dp(this, 12), 0, 0);
        buttons.addView(Ui.button(this, R.string.adjust, false, v ->
                sliders.setVisibility(sliders.getVisibility() == View.GONE ? View.VISIBLE : View.GONE)));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wide.leftMargin = Ui.dp(this, 10);
        buttons.addView(Ui.button(this, R.string.use, true, v -> use()), wide);
        panel.addView(buttons);
        outer.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.keepClearOfBars(outer, false);
        return outer;
    }

    private View slider(int label, String key, int min, int max) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, 0);
        row.addView(Ui.text(this, getString(label), 14, R.color.text_soft),
                new LinearLayout.LayoutParams(Ui.dp(this, 80), ViewGroup.LayoutParams.WRAP_CONTENT));
        SeekBar bar = new SeekBar(this);
        bar.setContentDescription(getString(label));
        bar.setMax(max - min);
        bar.setProgress(Prefs.of(this).getInt(key, 0) - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int value, boolean byUser) {
                if (!byUser) return;
                Prefs.of(PreviewActivity.this).edit().putInt(key, value + min).apply();
                view.readSettings();
            }

            @Override public void onStartTrackingTouch(SeekBar b) {}

            @Override public void onStopTrackingTouch(SeekBar b) {}
        });
        row.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void use() {
        Prefs.of(this).edit().putString(Prefs.ACTIVE, id).apply();
        if (Ui.isSet(this)) Toast.makeText(this, R.string.done, Toast.LENGTH_SHORT).show();
        else Ui.openSystemPreview(this);
    }
}
