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
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** The same picture as the wallpaper's, inside the app: to try her before she gets the home screen. */
final class SceneView extends View implements Choreographer.FrameCallback {
    private Player player;
    private float zoom = 1f;
    private float pan;
    private long lastFrame;
    private boolean running;
    private float downX;
    private float downY;
    private boolean moved;

    SceneView(Context context) {
        super(context);
    }

    void show(Scene scene) {
        if (player != null) player.quiet();
        player = new Player(getContext(), scene);
        readSettings();
        player.enter(true);
        update();
        invalidate();
    }

    void readSettings() {
        if (player == null) return;
        SharedPreferences prefs = Prefs.of(getContext());
        zoom = Prefs.zoom(getContext(), player.scene.id);
        pan = Prefs.pan(getContext(), player.scene.id);
        player.voice.on = prefs.getBoolean(Prefs.VOICE, false);
        if (!player.voice.on) player.voice.stop();
        invalidate();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        update();
    }

    private void update() {
        boolean run = player != null && isAttachedToWindow() && isShown();
        if (run == running) return;
        running = run;
        lastFrame = 0;
        if (run) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            Choreographer.getInstance().removeFrameCallback(this);
            if (player != null) player.quiet();
        }
    }

    @Override
    public void doFrame(long nanos) {
        if (!running) return;
        long now = SystemClock.uptimeMillis();
        if (lastFrame == 0 || now - lastFrame >= 14) {
            player.step(lastFrame == 0 ? 0f : Math.min((now - lastFrame) / 1000f, 0.05f));
            lastFrame = now;
            invalidate();
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (player != null) player.draw(canvas, getWidth(), getHeight(), zoom, pan);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (player == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                moved = false;
                player.down(downX, downY, getWidth(), getHeight());
                break;
            case MotionEvent.ACTION_MOVE:
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) moved = true;
                player.move(event.getX(), event.getY(), getWidth(), getHeight());
                break;
            case MotionEvent.ACTION_UP:
                player.up();
                if (!moved && event.getEventTime() - event.getDownTime() < 300) performClick();
                break;
            case MotionEvent.ACTION_CANCEL:
                player.up();
                break;
            default:
                break;
        }
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (player != null) player.talk();
        return true;
    }
}
