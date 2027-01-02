/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.lite;

import com.badlogic.gdx.math.Vector2;
import com.esotericsoftware.spine.AnimationState;
import com.esotericsoftware.spine.Bone;
import com.esotericsoftware.spine.Skeleton;

/**
 * How Blue-chan moves: a short version of AronaView (libs/arona) without anything of Android 17. She breathes and
 * blinks, looks at a finger and enjoys a pat on the head. Only Spine classes here, so it can be tried on a computer.
 */
final class BlueChanPose {
    static final int NONE = 0;
    static final int LOOK = 1;
    static final int PAT = 2;

    /** Her size in Spine units (y up), measured over all her animations: see Character.BLUECHAN. */
    static final float LEFT = -176f;
    static final float BOTTOM = -9f;
    static final float WIDTH = 356f;
    static final float HEIGHT = 1005f;

    private static final int TRACK_BLINK = 3;
    private static final float HEAD_RADIUS = 123f;

    private final Skeleton skeleton;
    private final AnimationState state;
    private final Vector2 eye = new Vector2();
    private final Vector2 point = new Vector2();
    private final Vector2 tmp = new Vector2();
    private int mode = NONE;
    private float targetX;
    private float targetY;
    private float nextBlink = 3f;

    BlueChanPose(Skeleton skeleton, AnimationState state) {
        this.skeleton = skeleton;
        this.state = state;
        play(0, "Idle_01", true);
        step(0f);
    }

    int mode() {
        return mode;
    }

    /** A finger went down at (x, y) in Spine units. */
    void begin(float x, float y) {
        Bone head = skeleton.findBone("Touch_Point");
        boolean pat = head != null && Math.hypot(x - head.getWorldX(), y - head.getWorldY()) < HEAD_RADIUS;
        mode = pat ? PAT : LOOK;
        moveTo(x, y);
        state.setEmptyAnimation(TRACK_BLINK, 0f);
        play(1, pat ? "Pat_01_A" : "Look_01_A", true);
        play(2, pat ? "Pat_01_M" : "Look_01_M", true);
    }

    void moveTo(float x, float y) {
        targetX = x;
        targetY = y;
    }

    void end() {
        if (mode == NONE) return;
        boolean pat = mode == PAT;
        play(1, pat ? "PatEnd_01_A" : "LookEnd_01_A", false);
        play(2, pat ? "PatEnd_01_M" : "LookEnd_01_M", false);
        state.addEmptyAnimation(1, 0.2f, 0f);
        state.addEmptyAnimation(2, 0.2f, 0f);
        mode = NONE;
    }

    void step(float dt) {
        nextBlink -= dt;
        if (nextBlink <= 0f) {
            nextBlink = 2.5f + (float) Math.random() * 3.5f;
            if (mode == NONE) {
                play(TRACK_BLINK, "Eye_Close_01", false);
                state.addEmptyAnimation(TRACK_BLINK, 0.05f, 0.05f);
            }
        }
        state.update(dt);
        state.apply(skeleton);
        skeleton.update(dt);
        skeleton.updateWorldTransform(Skeleton.Physics.update);

        // the rig's two «touch keys» go toward the finger, after the animations
        float ex = 0f;
        float ey = 0f;
        float px = 0f;
        float py = 0f;
        Bone anchor = mode == NONE ? null : skeleton.findBone(mode == PAT ? "Touch_Point" : "Touch_Eye");
        if (anchor != null) {
            float dx = targetX - anchor.getWorldX();
            float dy = targetY - anchor.getWorldY();
            float limit = mode == PAT ? 120f : 160f;
            float length = (float) Math.hypot(dx, dy);
            if (length > limit) {
                dx *= limit / length;
                dy *= limit / length;
            }
            if (mode == PAT) {
                px = dx;
                py = dy * 0.35f;
            } else {
                ex = dx;
                ey = dy;
            }
        }
        float k = 1f - (float) Math.exp(-dt * (mode == NONE ? 3.5f : 10f));
        eye.add((ex - eye.x) * k, (ey - eye.y) * k);
        point.add((px - point.x) * k, (py - point.y) * k);
        moveKey("Touch_Eye_Key", eye);
        moveKey("Touch_Point_Key", point);
        skeleton.updateWorldTransform(Skeleton.Physics.pose);
    }

    private void moveKey(String name, Vector2 offset) {
        Bone bone = skeleton.findBone(name);
        Bone parent = bone == null ? null : bone.getParent();
        if (parent == null) return;
        tmp.set(parent.getWorldX() + offset.x, parent.getWorldY() + offset.y);
        parent.worldToLocal(tmp);
        bone.setPosition(tmp.x, tmp.y);
    }

    private void play(int track, String name, boolean loop) {
        if (skeleton.getData().findAnimation(name) != null) state.setAnimation(track, name, loop);
        else state.setEmptyAnimation(track, 0.1f);
    }
}
