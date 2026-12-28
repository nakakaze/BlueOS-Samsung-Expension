/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.lite;

import android.app.WallpaperColors;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.MotionEvent;
import android.view.SurfaceHolder;

import com.esotericsoftware.spine.android.AndroidSkeletonDrawable;
import com.esotericsoftware.spine.android.SkeletonRenderer;

/** Blue-chan as a live wallpaper: a sky that follows the time of day, her halo and herself. */
public final class BlueChanWallpaper extends WallpaperService {
    private static final String TAG = "BlueOSLite";
    /** The Exynos 7420 draws this on a 1440x2560 screen: calm when nobody touches her, smoother under a finger. */
    private static final long IDLE_FRAME_MS = 50;
    private static final long TOUCH_FRAME_MS = 25;
    private static final long SMOOTH_AFTER_TOUCH_MS = 1500;

    @Override
    public Engine onCreateEngine() {
        return new BlueEngine();
    }

    private final class BlueEngine extends Engine {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final SkeletonRenderer renderer = new SkeletonRenderer();
        private final Paint sky = new Paint();
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Runnable frame = this::drawFrame;
        private AndroidSkeletonDrawable figure;
        private BlueChanPose pose;
        private boolean visible;
        private boolean failed;
        private int width;
        private int height;
        private int skyHour = -1;
        private long lastFrame;
        private long smoothUntil;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            setTouchEventsEnabled(true);
            setOffsetNotificationsEnabled(false);
            halo.setStyle(Paint.Style.STROKE);
            new Thread(this::load, "BlueOSLiteLoad").start();
        }

        /** Off the main thread. If it fails, the sky stays: a wallpaper that crashes would take the home screen along. */
        private void load() {
            try {
                AndroidSkeletonDrawable loaded = AndroidSkeletonDrawable.fromAsset(
                        "bluechan.atlas", "bluechan.skel", BlueChanWallpaper.this);
                handler.post(() -> {
                    figure = loaded;
                    pose = new BlueChanPose(loaded.getSkeleton(), loaded.getAnimationState());
                    drawFrame();
                });
            } catch (Throwable t) {
                Log.e(TAG, "Can't load Blue-chan", t);
            }
        }

        @Override
        public void onVisibilityChanged(boolean nowVisible) {
            visible = nowVisible;
            lastFrame = 0;
            if (visible) {
                drawFrame();
            } else {
                handler.removeCallbacks(frame);
                if (pose != null) pose.end();
            }
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int w, int h) {
            width = w;
            height = h;
            skyHour = -1;
            failed = false;
            drawFrame();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            width = 0;
            handler.removeCallbacks(frame);
        }

        @Override
        public void onDestroy() {
            handler.removeCallbacksAndMessages(null);
            super.onDestroy();
        }

        @Override
        public void onTouchEvent(MotionEvent event) {
            if (pose == null || height == 0) return;
            float x = BlueChanPose.LEFT + (event.getX() - figureLeft()) / scale();
            float y = BlueChanPose.BOTTOM + (figureBottom() - event.getY()) / scale();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pose.begin(x, y);
                    break;
                case MotionEvent.ACTION_MOVE:
                    pose.moveTo(x, y);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    pose.end();
                    break;
                default:
                    return;
            }
            boolean wasCalm = SystemClock.uptimeMillis() > smoothUntil;
            smoothUntil = SystemClock.uptimeMillis() + SMOOTH_AFTER_TOUCH_MS;
            if (wasCalm) drawFrame();
        }

        /** The system's colours (Android 13 takes them from the wallpaper). */
        @Override
        public WallpaperColors onComputeColors() {
            return new WallpaperColors(Color.valueOf(0xFF1478E0), Color.valueOf(0xFF5FB2FF), Color.valueOf(0xFFFFFFFF));
        }

        private float scale() {
            return height * 0.62f / BlueChanPose.HEIGHT;
        }

        private float figureLeft() {
            return (width - BlueChanPose.WIDTH * scale()) / 2f;
        }

        /** Above the row of icons at the bottom. */
        private float figureBottom() {
            return height * 0.86f;
        }

        private void drawFrame() {
            handler.removeCallbacks(frame);
            if (width == 0 || height == 0 || failed) return;
            long now = SystemClock.uptimeMillis();
            if (pose != null) pose.step(lastFrame == 0 ? 0f : Math.min((now - lastFrame) / 1000f, 0.05f));
            lastFrame = now;

            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockHardwareCanvas();
                if (canvas != null) draw(canvas);
            } catch (RuntimeException e) {
                failed = true;
                Log.e(TAG, "Can't draw", e);
            } finally {
                if (canvas != null) holder.unlockCanvasAndPost(canvas);
            }
            if (visible && pose != null && !failed && !getSystemService(PowerManager.class).isPowerSaveMode()) {
                handler.postDelayed(frame, now < smoothUntil || pose.mode() != BlueChanPose.NONE
                        ? TOUCH_FRAME_MS : IDLE_FRAME_MS);
            }
        }

        private void draw(Canvas canvas) {
            int hour = java.time.LocalTime.now().getHour();
            if (hour != skyHour) {
                skyHour = hour;
                int[] colours = Sky.at(hour);
                sky.setShader(new LinearGradient(0f, 0f, 0f, height, colours[0], colours[1], Shader.TileMode.CLAMP));
                halo.setColor(colours[2]);
            }
            canvas.drawPaint(sky);
            float centre = width / 2f;
            float top = figureBottom() - scale() * BlueChanPose.HEIGHT * 0.78f;
            halo.setStrokeWidth(width * 0.012f);
            canvas.drawCircle(centre, top, width * 0.40f, halo);
            halo.setStrokeWidth(width * 0.004f);
            canvas.drawCircle(centre, top, width * 0.45f, halo);
            if (figure == null) return;
            canvas.save();
            canvas.translate(figureLeft(), figureBottom());
            canvas.scale(scale(), -scale());
            canvas.translate(-BlueChanPose.LEFT, -BlueChanPose.BOTTOM);
            renderer.renderToCanvas(canvas, renderer.render(figure.getSkeleton()));
            canvas.restore();
        }
    }
}
