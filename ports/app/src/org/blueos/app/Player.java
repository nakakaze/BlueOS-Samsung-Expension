/*
 * SPDX-FileCopyrightText: 2026 GDmio (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import com.badlogic.gdx.math.Vector2;
import com.esotericsoftware.spine.Animation;
import com.esotericsoftware.spine.AnimationState;
import com.esotericsoftware.spine.Bone;
import com.esotericsoftware.spine.BoneData;
import com.esotericsoftware.spine.Event;
import com.esotericsoftware.spine.Skeleton;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.Slot;
import com.esotericsoftware.spine.android.AndroidSkeletonDrawable;
import com.esotericsoftware.spine.android.SkeletonRenderer;
import com.esotericsoftware.spine.attachments.Attachment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * She moves: greeting, idle, blinking, looking at a finger, a pat on the head, one of her lines on a tap. One per
 * place that shows her, main thread only. After BlueOSLobbyView and AronaView (libs/arona).
 */
final class Player {
    private static final int NONE = 0;
    private static final int LOOK = 1;
    private static final int PAT = 2;

    // tracks: 0 idle and greeting, then the small extras, over them looking / patting, her lines, the blink
    private static final int TRACK_EXTRAS = 1;
    private static final int TRACK_LOOK = 20;
    private static final int TRACK_TALK = 22;
    private static final int TRACK_BLINK = 24;

    /** Where a figure's face is, from her feet up: the halo behind her is around it. */
    private static final float FACE = 0.78f;

    final Scene scene;
    final Voice voice;
    private final Skeleton skeleton;
    private final AnimationState state;
    private final AndroidSkeletonDrawable room;
    private final SkeletonRenderer renderer = new SkeletonRenderer();
    private final String intro;
    private final List<String> talks = new ArrayList<>();
    private final Map<String, String> mouths = new HashMap<>();
    private final List<String> extras = new ArrayList<>();
    private final float[] extraWait;
    private final String blink;
    private float blinkWait = 2f;
    private final String eyeBone;
    private final String headBone;
    private final String eyeKey;
    private final String headKey;
    private final Vector2 eyeOffset = new Vector2();
    private final Vector2 headOffset = new Vector2();
    private final Vector2 tmp = new Vector2();
    private int mode = NONE;
    /** A finger came down during her greeting: she turns to it afterwards. */
    private boolean pending;
    private float targetX;
    private float targetY;

    // a figure has no animation for her lines: her mouth pictures are switched while the voice plays
    private Slot mouthSlot;
    private Attachment mouthRest;
    private final List<Attachment> mouthOpen = new ArrayList<>();
    private float mouthWait;

    // camera: centre and size in Spine units (y up)
    private float camX;
    private float camY;
    private float camW = 1f;
    private float camH = 1f;
    private final Paint sky = new Paint();
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int skyHour = -1;
    private int skyHeight;

    Player(Context context, Scene scene) {
        this.scene = scene;
        voice = new Voice(context, scene);
        AndroidSkeletonDrawable own = new AndroidSkeletonDrawable(scene.atlas, scene.data);
        own.getAnimationStateData().setDefaultMix(0.2f);
        skeleton = own.getSkeleton();
        state = own.getAnimationState();
        SkeletonData data = scene.data;

        String greeting = null;
        String blinking = null;
        for (Animation a : data.getAnimations()) {
            String n = a.getName();
            if (n.indexOf('/') >= 0) continue;                  // the artists' own folders
            String low = n.toLowerCase(Locale.ROOT);
            if (n.equals("Start_" + scene.idle) || (greeting == null && low.startsWith("start_idle"))) greeting = n;
            if (low.equals("eye_close_01") || (blinking == null && low.startsWith("eye_close"))) blinking = n;
            if (scene.figure) continue;
            if (n.matches("Talk_\\d+_A")) talks.add(n);
            else if (low.endsWith("_r") && !n.equals(scene.idle)) extras.add(n);
        }
        intro = scene.figure ? null : greeting;
        blink = blinking;
        for (String talk : talks) {                             // the mouth of a line: Talk_01_M, or in a folder
            String m = talk.substring(0, talk.length() - 1) + "M";
            for (Animation a : data.getAnimations()) {
                if (a.getName().equals(m) || a.getName().toLowerCase(Locale.ROOT).endsWith("/" + m.toLowerCase(Locale.ROOT))) {
                    mouths.put(talk, a.getName());
                    break;
                }
            }
        }
        extraWait = new float[extras.size()];
        for (int i = 0; i < extraWait.length; i++) extraWait[i] = 1f + (float) Math.random() * 4f;

        // the touch rig: anchors, and the bones that go toward the finger (some are misspelled: Touch_Point_Kye)
        eyeBone = Scene.boneNamed(data, "Touch_Eye");
        headBone = Scene.boneNamed(data, "Touch_Point");
        eyeKey = key(data, "touch_eye");
        headKey = key(data, "touch_point");

        if (scene.figure) findMouth();
        state.addListener(new AnimationState.AnimationStateAdapter() {
            @Override
            public void event(AnimationState.TrackEntry entry, Event event) {
                // the lobby says when a line starts and which file it is
                if ("Talk".equals(event.getData().getName())) voice.say(event.getString());
            }
        });
        if (scene.roomData == null) {
            room = null;
        } else {
            room = new AndroidSkeletonDrawable(scene.roomAtlas, scene.roomData);
            if (scene.roomIdle != null) room.getAnimationState().setAnimation(0, scene.roomIdle, true);
        }
        halo.setStyle(Paint.Style.STROKE);
        enter(false);
    }

    private static String key(SkeletonData data, String prefix) {
        String near = null;
        for (BoneData b : data.getBones()) {
            String low = b.getName().toLowerCase(Locale.ROOT);
            if (low.equals(prefix + "_key")) return b.getName();
            if (near == null && low.startsWith(prefix + "_k")) near = b.getName();
        }
        return near;
    }

    /** She comes on the screen: her greeting (if wanted and if she has one), then the idle loop. */
    void enter(boolean greet) {
        mode = NONE;
        pending = false;
        state.clearTracks();
        skeleton.setToSetupPose();
        if (greet && intro != null) {
            state.setAnimation(0, intro, false);
            if (scene.idle != null) state.addAnimation(0, scene.idle, true, 0f);
        } else if (scene.idle != null) {
            state.setAnimation(0, scene.idle, true);
        }
        step(0f);
    }

    /** She is off the screen. */
    void quiet() {
        up();
        voice.stop();
    }

    boolean touched() {
        return mode != NONE || pending;
    }

    private boolean greeting() {
        AnimationState.TrackEntry e = intro == null ? null : state.getCurrent(0);
        if (e == null) return false;
        return e.getAnimation().getName().equals(intro)
                || (e.getMixingFrom() != null && e.getMixingFrom().getAnimation().getName().equals(intro));
    }

    // ------------------------------------------------------------ touches, in pixels of the last drawn picture

    void down(float px, float py, int width, int height) {
        move(px, py, width, height);
        begin();
    }

    void move(float px, float py, int width, int height) {
        targetX = camX + (px / width - 0.5f) * camW;
        targetY = camY - (py / height - 0.5f) * camH;
    }

    private void begin() {
        // during the greeting her eyes may be closed: looking at the finger then showed half an eye
        if (greeting()) {
            pending = true;
            return;
        }
        Bone head = headBone == null ? null : skeleton.findBone(headBone);
        float reach = !scene.figure ? 260f : Library.BLUECHAN.equals(scene.id) ? 123f : 260f;
        boolean pat = headKey != null && head != null
                && Math.hypot(targetX - head.getWorldX(), targetY - head.getWorldY()) < reach;
        if (!pat && eyeBone == null && eyeKey == null) return;
        mode = pat ? PAT : LOOK;
        String n = pat ? "Pat_01" : "Look_01";
        if (state.getCurrent(TRACK_BLINK) != null) state.setEmptyAnimation(TRACK_BLINK, 0f);
        play(TRACK_LOOK, n + "_A", true);
        play(TRACK_LOOK + 1, n + "_M", true);
    }

    /** The finger is gone. */
    void up() {
        pending = false;
        if (mode == NONE) return;
        String n = mode == PAT ? "PatEnd_01" : "LookEnd_01";
        mode = NONE;
        play(TRACK_LOOK, n + "_A", false);
        play(TRACK_LOOK + 1, n + "_M", false);
        state.addEmptyAnimation(TRACK_LOOK, 0.2f, 0f);
        state.addEmptyAnimation(TRACK_LOOK + 1, 0.2f, 0f);
    }

    /** A short tap: one of her lines. */
    void talk() {
        if (greeting()) return;
        if (scene.figure) {
            voice.sayAny();
            return;
        }
        if (talks.isEmpty() || state.getCurrent(TRACK_TALK) != null) return;
        String line = talks.get((int) (Math.random() * talks.size()));
        state.setAnimation(TRACK_TALK, line, false);
        state.addEmptyAnimation(TRACK_TALK, 0.3f, 0f);
        String mouth = mouths.get(line);
        if (mouth == null) return;
        state.setAnimation(TRACK_TALK + 1, mouth, false);
        state.addEmptyAnimation(TRACK_TALK + 1, 0.3f, 0f);
    }

    private void play(int track, String name, boolean loop) {
        if (skeleton.getData().findAnimation(name) != null) state.setAnimation(track, name, loop);
        else state.setEmptyAnimation(track, 0.1f);
    }

    // ------------------------------------------------------------ animation

    void step(float dt) {
        if (pending && !greeting()) {
            pending = false;
            begin();
        }
        if (!greeting()) nowAndThen(dt);
        state.update(dt);
        state.apply(skeleton);
        speak(dt);
        skeleton.update(dt);
        skeleton.updateWorldTransform(Skeleton.Physics.update);
        follow(dt);
        if (room != null) {
            room.getAnimationState().update(dt);
            room.getAnimationState().apply(room.getSkeleton());
            room.getSkeleton().update(dt);
            room.getSkeleton().updateWorldTransform(Skeleton.Physics.update);
        }
    }

    /** As the game does: an ear twitch, light, snow… after a short random pause, and a blink every 2.5 to 6 s. */
    private void nowAndThen(float dt) {
        for (int i = 0; i < extras.size() && TRACK_EXTRAS + i < TRACK_LOOK; i++) {
            int track = TRACK_EXTRAS + i;
            if (state.getCurrent(track) != null) continue;
            extraWait[i] -= dt;
            if (extraWait[i] > 0f) continue;
            state.setAnimation(track, extras.get(i), false).setMixDuration(0.3f);
            state.addEmptyAnimation(track, 0.3f, 0f);
            extraWait[i] = 1f + (float) Math.random() * 5f;
        }
        if (blink == null || mode != NONE || state.getCurrent(TRACK_BLINK) != null) return;
        blinkWait -= dt;
        if (blinkWait > 0f) return;
        state.setAnimation(TRACK_BLINK, blink, false);
        state.addEmptyAnimation(TRACK_BLINK, 0.1f, 0f);
        blinkWait = 2.5f + (float) Math.random() * 3.5f;
    }

    /** The rig's two key bones go toward the finger, after the animations. */
    private void follow(float dt) {
        if (eyeKey == null && headKey == null) return;
        float dx = 0f;
        float dy = 0f;
        boolean pat = mode == PAT;
        if (mode != NONE) {
            String name = pat || eyeBone == null ? headBone : eyeBone;
            Bone anchor = name == null ? null : skeleton.findBone(name);
            if (anchor != null) {
                dx = targetX - anchor.getWorldX();
                dy = targetY - anchor.getWorldY();
                float limit = pat ? 120f : 160f;
                float length = (float) Math.hypot(dx, dy);
                if (length > limit) {
                    dx *= limit / length;
                    dy *= limit / length;
                }
                if (pat) dy *= 0.35f;
            }
        }
        float k = 1f - (float) Math.exp(-dt * (mode == NONE ? 3.5f : 10f));
        eyeOffset.add(((mode == LOOK ? dx : 0f) - eyeOffset.x) * k, ((mode == LOOK ? dy : 0f) - eyeOffset.y) * k);
        headOffset.add(((pat ? dx : 0f) - headOffset.x) * k, ((pat ? dy : 0f) - headOffset.y) * k);
        moveKey(eyeKey, eyeOffset);
        moveKey(headKey, headOffset);
        skeleton.updateWorldTransform(Skeleton.Physics.pose);
    }

    private void moveKey(String name, Vector2 offset) {
        Bone bone = name == null ? null : skeleton.findBone(name);
        Bone parent = bone == null ? null : bone.getParent();
        if (parent == null) return;
        tmp.set(parent.getWorldX() + offset.x, parent.getWorldY() + offset.y);
        parent.worldToLocal(tmp);
        bone.setPosition(tmp.x, tmp.y);
    }

    private void findMouth() {
        String[] open = Library.PLANA.equals(scene.id)
                ? new String[] {"Mouth_04", "Mouth_05", "Mouth_08"} : new String[] {"Mouse_04", "Mouse_13", "Mouse_03"};
        String prefix = open[0].substring(0, open[0].length() - 2);
        for (Slot s : skeleton.getSlots()) {
            if (s.getAttachment() == null || !s.getAttachment().getName().startsWith(prefix)) continue;
            mouthSlot = s;
            for (String n : open) {
                Attachment a = skeleton.getAttachment(s.getData().getIndex(), n);
                if (a != null) mouthOpen.add(a);
            }
            return;
        }
    }

    private void speak(float dt) {
        if (mouthSlot == null || mouthOpen.isEmpty()) return;
        Attachment now = mouthSlot.getAttachment();
        if (!mouthOpen.contains(now)) mouthRest = now;
        mouthWait -= dt;
        if (!voice.speaking()) {
            if (now != mouthRest && mouthRest != null) mouthSlot.setAttachment(mouthRest);
        } else if (mouthWait <= 0f) {
            mouthWait = 0.09f;
            int n = (int) (Math.random() * (mouthOpen.size() + 1));
            mouthSlot.setAttachment(n == mouthOpen.size() ? mouthRest : mouthOpen.get(n));
        }
    }

    // ------------------------------------------------------------ drawing

    void draw(Canvas canvas, int width, int height, float zoom, float pan) {
        if (scene.figure) frameFigure(width, height, zoom, pan);
        else frameLobby(width, height, zoom, pan);
        if (scene.figure) drawSky(canvas, width, height);
        else canvas.drawColor(Color.BLACK);
        float scale = width / camW;
        canvas.save();
        canvas.translate(width / 2f, height / 2f);
        canvas.scale(scale, -scale);
        canvas.translate(-camX, -camY);
        if (room != null) renderer.renderToCanvas(canvas, renderer.render(room.getSkeleton()));
        renderer.renderToCanvas(canvas, renderer.render(skeleton));
        canvas.restore();
    }

    /** She stands above the row of icons at the bottom; closer, her face stays where it is. */
    private void frameFigure(int width, int height, float zoom, float pan) {
        float whole = Math.min(height * 0.62f / scene.box.height(), width * 1.05f / scene.box.width());
        camW = width / (whole * zoom);
        camH = height / (whole * zoom);
        camX = scene.box.centerX() - pan * 0.3f * camW;
        float face = scene.box.height() * FACE;
        float faceOnScreen = 0.86f - face * whole / height;
        camY = scene.box.top + face + (faceOnScreen - 0.5f) * camH;     // y up: «top» is the lower edge, her feet
    }

    /**
     * The picture fills the screen and never leaves what the scene really paints: as much of it as the screen's shape
     * allows, around her face.
     */
    private void frameLobby(int width, int height, float zoom, float pan) {
        RectF r = scene.safe.width() > 0f ? scene.safe : scene.bounds;
        float aspect = (float) width / height;
        camW = Math.min(r.width(), r.height() * aspect) / zoom;
        camH = camW / aspect;
        float sideways = Math.max(0f, (r.width() - camW) / 2f);
        camX = clamp(scene.focusX + pan * sideways, r.centerX() - sideways, r.centerX() + sideways);
        float up = Math.max(0f, (r.height() - camH) / 2f);
        camY = r.centerY();
        if (scene.hasFocus) camY = clamp(scene.focusY - camH * 0.12f, r.centerY() - up, r.centerY() + up);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private void drawSky(Canvas canvas, int width, int height) {
        int hour = java.time.LocalTime.now().getHour();
        if (hour != skyHour || height != skyHeight) {
            skyHour = hour;
            skyHeight = height;
            int[] colours = Sky.at(hour);
            sky.setShader(new LinearGradient(0f, 0f, 0f, height, colours[0], colours[1], Shader.TileMode.CLAMP));
            halo.setColor(colours[2]);
        }
        canvas.drawPaint(sky);
        float scale = width / camW;
        float x = width / 2f + (scene.box.centerX() - camX) * scale;
        float y = height / 2f - (scene.box.top + scene.box.height() * FACE - camY) * scale;
        halo.setStrokeWidth(width * 0.012f);
        canvas.drawCircle(x, y, width * 0.40f, halo);
        halo.setStrokeWidth(width * 0.004f);
        canvas.drawCircle(x, y, width * 0.45f, halo);
    }
}
