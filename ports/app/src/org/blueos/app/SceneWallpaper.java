/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

import android.app.WallpaperColors;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.ViewConfiguration;

import java.io.IOException;

/** The chosen character as a live wallpaper, on the home screen and on the lock screen. */
public final class SceneWallpaper extends WallpaperService {
    private static final String TAG = "BlueOSApp";
    private static final long SMOOTH_AFTER_TOUCH_MS = 1500;
    /** Long enough to see whether the tap opened an app. */
    private static final long TALK_DELAY_MS = 300;
    private static final long GREET_AGAIN_MS = 3_600_000;

    @Override
    public Engine onCreateEngine() {
        return new SceneEngine();
    }

    private final class SceneEngine extends Engine implements Choreographer.FrameCallback,
            SharedPreferences.OnSharedPreferenceChangeListener {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable talk = this::talk;
        private final Context context = SceneWallpaper.this;
        private Player player;
        private String wanted;
        private boolean visible;
        private boolean destroyed;
        private boolean failed;
        private boolean smooth;
        private float zoom = 1f;
        private float pan;
        private int width;
        private int height;
        private long lastFrame;
        private long smoothUntil;
        private long hiddenAt;
        private float downX;
        private float downY;
        private boolean moved;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            setTouchEventsEnabled(true);
            setOffsetNotificationsEnabled(false);
            Prefs.of(context).registerOnSharedPreferenceChangeListener(this);
            show(Prefs.active(context));
        }

        @Override
        public void onDestroy() {
            destroyed = true;
            Prefs.of(context).unregisterOnSharedPreferenceChangeListener(this);
            pause();
            player = null;
            super.onDestroy();
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
            String active = Prefs.active(context);
            if (!active.equals(wanted)) show(active);
            else if (player != null) readSettings();
        }

        /** Off the main thread. If it fails Blue-chan stays: a wallpaper that crashes takes the home screen along. */
        private void show(String id) {
            wanted = id;
            new Thread(() -> {
                Scene loaded = null;
                try {
                    loaded = Scene.load(context, id);
                } catch (IOException e) {
                    Log.e(TAG, "Can't load " + id, e);
                    try {
                        loaded = Scene.load(context, Library.BLUECHAN);
                    } catch (IOException none) {
                        Log.e(TAG, "Can't load Blue-chan", none);
                    }
                }
                Scene scene = loaded;
                handler.post(() -> {
                    if (destroyed || scene == null || !id.equals(wanted)) return;
                    if (player != null) player.quiet();
                    player = new Player(context, scene);
                    failed = false;
                    readSettings();
                    if (visible) player.enter(!isPreview());
                    notifyColorsChanged();
                    resume();
                });
            }, "BlueOSScene").start();
        }

        private void readSettings() {
            SharedPreferences prefs = Prefs.of(context);
            smooth = prefs.getBoolean(Prefs.SMOOTH, false);
            zoom = Prefs.zoom(context, player.scene.id);
            pan = Prefs.pan(context, player.scene.id);
            player.voice.on = prefs.getBoolean(Prefs.VOICE, false);
            player.voice.followRinger = true;
            if (!player.voice.on) player.voice.stop();
            if (!visible) drawFrame();
        }

        @Override
        public void onVisibilityChanged(boolean nowVisible) {
            visible = nowVisible;
            long now = SystemClock.elapsedRealtime();
            if (!visible) {
                hiddenAt = now;
                pause();
                return;
            }
            if (player != null && hiddenAt != 0 && now - hiddenAt > GREET_AGAIN_MS) player.enter(true);
            resume();
        }

        private void talk() {
            if (visible && player != null) player.talk();
        }

        private void resume() {
            Choreographer.getInstance().removeFrameCallback(this);
            lastFrame = 0;
            drawFrame();
            if (visible && player != null && !failed) Choreographer.getInstance().postFrameCallback(this);
        }

        private void pause() {
            Choreographer.getInstance().removeFrameCallback(this);
            handler.removeCallbacks(talk);
            if (player != null) player.quiet();
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int w, int h) {
            width = w;
            height = h;
            failed = false;
            resume();
        }

        @Override
        public void onSurfaceRedrawNeeded(SurfaceHolder holder) {
            drawFrame();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            width = 0;
            pause();
        }

        @Override
        public WallpaperColors onComputeColors() {
            return player == null ? null : player.scene.colors;
        }

        @Override
        public void onTouchEvent(MotionEvent event) {
            if (player == null || width == 0) return;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    handler.removeCallbacks(talk);
                    downX = event.getX();
                    downY = event.getY();
                    moved = false;
                    player.down(downX, downY, width, height);
                    break;
                case MotionEvent.ACTION_MOVE:
                    int slop = ViewConfiguration.get(context).getScaledTouchSlop();
                    if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) moved = true;
                    player.move(event.getX(), event.getY(), width, height);
                    break;
                case MotionEvent.ACTION_UP:
                    player.up();
                    if (!moved && event.getEventTime() - event.getDownTime() < 300) handler.postDelayed(talk, TALK_DELAY_MS);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    player.up();
                    break;
                default:
                    return;
            }
            boolean wasCalm = SystemClock.uptimeMillis() > smoothUntil;
            smoothUntil = SystemClock.uptimeMillis() + SMOOTH_AFTER_TOUCH_MS;
            if (wasCalm && visible && !failed) {                 // power saving had stopped her
                Choreographer.getInstance().removeFrameCallback(this);
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        @Override
        public void doFrame(long nanos) {
            if (!visible || failed || player == null) return;
            long now = SystemClock.uptimeMillis();
            boolean lively = now < smoothUntil || player.touched() || player.voice.speaking();
            long interval = smooth || lively ? 16 : 33;
            if (lastFrame == 0 || now - lastFrame >= interval - 2) drawFrame();
            if (!lively && getSystemService(PowerManager.class).isPowerSaveMode()) {
                lastFrame = 0;
                return;
            }
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void drawFrame() {
            if (player == null || width == 0 || height == 0 || failed) return;
            long now = SystemClock.uptimeMillis();
            Canvas canvas = null;
            SurfaceHolder holder = getSurfaceHolder();
            try {
                player.step(lastFrame == 0 ? 0f : Math.min((now - lastFrame) / 1000f, 0.05f));
                canvas = holder.lockHardwareCanvas();
                if (canvas != null) player.draw(canvas, width, height, zoom, pan);
            } catch (RuntimeException e) {
                failed = true;
                Log.e(TAG, "Can't draw " + player.scene.id, e);
            } finally {
                if (canvas != null) holder.unlockCanvasAndPost(canvas);
            }
            lastFrame = now;
        }
    }
}
