/*
 * SPDX-FileCopyrightText: 2026 GDmio (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

import android.app.WallpaperColors;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.util.Log;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.esotericsoftware.spine.Animation;
import com.esotericsoftware.spine.BlendMode;
import com.esotericsoftware.spine.Bone;
import com.esotericsoftware.spine.Skeleton;
import com.esotericsoftware.spine.SkeletonBinary;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.Slot;
import com.esotericsoftware.spine.android.AndroidAtlasAttachmentLoader;
import com.esotericsoftware.spine.android.AndroidSkeletonDrawable;
import com.esotericsoftware.spine.android.AndroidTexture;
import com.esotericsoftware.spine.android.AndroidTextureAtlas;
import com.esotericsoftware.spine.android.SkeletonRenderer;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * A loaded character: a figure in front of the sky (Blue-chan, Arona, Plana) or a whole lobby. Pictures and skeleton
 * are shared by everyone who shows it (30 to 50 MB); how she moves is in {@link Player}. After BlueOSLobby (libs/arona).
 */
final class Scene {
    private static final String TAG = "BlueOSApp";

    final String id;
    final boolean figure;
    /** Her voice lines are here (null: in the app itself, {@link Voice}). */
    final File dir;
    final AndroidTextureAtlas atlas;
    final SkeletonData data;
    final AndroidTextureAtlas roomAtlas;
    final SkeletonData roomData;
    final String idle;
    final String roomIdle;

    /** A figure: her box in Spine units (y up), measured over all her animations (Character.kt). */
    final RectF box = new RectF();
    /** A lobby: everything it draws, and the biggest part it paints completely — the camera never leaves that. */
    final RectF bounds = new RectF();
    final RectF safe = new RectF();
    float focusX;
    float focusY;
    boolean hasFocus;
    WallpaperColors colors = new WallpaperColors(
            Color.valueOf(0xFF1478E0), Color.valueOf(0xFF5FB2FF), Color.valueOf(0xFFFFFFFF));

    private static WeakReference<Scene> last = new WeakReference<>(null);

    /** Not on the main thread: it takes up to a second. Throws if her files can't be read. */
    static synchronized Scene load(Context context, String id) throws IOException {
        Scene known = last.get();
        if (known != null && known.id.equals(id) && Library.has(context, id)) return known;
        try {
            Scene scene = new Scene(context, id);
            last = new WeakReference<>(scene);
            return scene;
        } catch (RuntimeException | OutOfMemoryError e) {
            throw new IOException("can't read " + id, e);
        }
    }

    /** Its files were deleted or copied again. */
    static synchronized void forget(String id) {
        Scene known = last.get();
        if (known != null && known.id.equals(id)) last = new WeakReference<>(null);
    }

    private Scene(Context context, String id) throws IOException {
        this.id = id;
        figure = Library.isFigure(id);
        if (Library.BLUECHAN.equals(id)) {
            dir = null;
            AndroidSkeletonDrawable own = AndroidSkeletonDrawable.fromAsset("bluechan.atlas", "bluechan.skel", context);
            atlas = own.getAtlas();
            data = own.getSkeletonData();
            roomAtlas = null;
            roomData = null;
            box.set(-176f, -9f, -176f + 356f, -9f + 1005f);
        } else {
            dir = Library.dir(context, id);
            File skeleton = Library.mainSkeleton(dir);
            if (skeleton == null) throw new IOException("no skeleton for " + id);
            atlas = atlas(skeleton);
            data = data(skeleton, atlas);
            File room = figure ? null : Library.roomSkeleton(dir);
            roomAtlas = room == null ? null : atlas(room);
            roomData = room == null ? null : data(room, roomAtlas);
            if (Library.PLANA.equals(id)) box.set(-620f, -848f, -620f + 1154f, -848f + 2216f);
            else box.set(-510f, -795f, -510f + 1011f, -795f + 2128f);
        }
        idle = idleOf(data);
        roomIdle = roomData == null ? null : idleOf(roomData);
        if (!figure) measure();
    }

    private static AndroidTextureAtlas atlas(File skeleton) {
        AndroidTextureAtlas out = AndroidTextureAtlas.fromFile(Library.atlas(skeleton));
        // spine-android 4.2.12 draws «multiply» like normal: shadows came out as a pale film
        for (AndroidTexture t : out.getTextures()) {
            android.graphics.Paint p = t.getPaint(BlendMode.multiply);
            if (p != null) p.setBlendMode(android.graphics.BlendMode.MULTIPLY);
        }
        return out;
    }

    private static SkeletonData data(File skeleton, AndroidTextureAtlas atlas) {
        return new SkeletonBinary(new AndroidAtlasAttachmentLoader(atlas)).readSkeletonData(new FileHandle(skeleton));
    }

    private static String idleOf(SkeletonData data) {
        for (String n : new String[] {"Idle_01", "Idle_00", "Idle", "idle"}) if (data.findAnimation(n) != null) return n;
        String first = null;
        for (Animation a : data.getAnimations()) {
            String n = a.getName();
            if (n.indexOf('/') >= 0) continue;                  // the artists' own folders
            String low = n.toLowerCase(Locale.ROOT);
            if (low.contains("idle") && !low.contains("touch") && !low.contains("start") && !low.endsWith("_r")) return n;
            if (first == null) first = n;
        }
        return first;
    }

    static String boneNamed(SkeletonData data, String name) {
        for (com.esotericsoftware.spine.BoneData b : data.getBones()) if (b.getName().equalsIgnoreCase(name)) return b.getName();
        return null;
    }

    /** Sets the skeleton to one moment of an animation, from its setup pose. */
    private static void pose(Skeleton skeleton, String animation, float time) {
        skeleton.setToSetupPose();
        Animation a = animation == null ? null : skeleton.getData().findAnimation(animation);
        if (a != null) a.apply(skeleton, 0f, time, false, null, 1f, Animation.MixBlend.setup, Animation.MixDirection.in);
        skeleton.updateWorldTransform(Skeleton.Physics.reset);
    }

    private void measure() {
        RectF her = boundsOf(data, idle);
        if (her == null) her = new RectF(data.getX(), data.getY(), data.getX() + data.getWidth(), data.getY() + data.getHeight());
        bounds.set(her);
        focusX = her.centerX();
        focusY = her.centerY();
        Skeleton probe = new Skeleton(data);
        pose(probe, idle, 0f);
        Bone head = bone(probe, "Touch_Point");
        Bone eyes = bone(probe, "Touch_Eye");
        if (head == null) head = eyes;
        if (eyes == null) eyes = head;
        if (eyes != null) {
            focusX = head.getWorldX();
            focusY = eyes.getWorldY();
            hasFocus = true;
        }
        if (roomData != null) {
            RectF room = boundsOf(roomData, roomIdle);
            if (room != null) bounds.union(room);
        }
        try {
            paint(her);
        } catch (RuntimeException e) {
            Log.w(TAG, "can't measure " + id, e);
        }
        Log.i(TAG, id + ": scene " + bounds.toShortString() + ", painted " + safe.toShortString() + ", idle " + idle);
    }

    private static Bone bone(Skeleton skeleton, String name) {
        String real = boneNamed(skeleton.getData(), name);
        return real == null ? null : skeleton.findBone(real);
    }

    /** Around everything visible during the idle animation. */
    private static RectF boundsOf(SkeletonData data, String animation) {
        Skeleton skeleton = new Skeleton(data);
        Animation a = animation == null ? null : data.findAnimation(animation);
        float duration = a == null ? 0f : a.getDuration();
        Vector2 at = new Vector2();
        Vector2 size = new Vector2();
        FloatArray temp = new FloatArray();
        RectF out = null;
        for (int i = 0; i <= 6; i++) {
            pose(skeleton, animation, duration * i / 6f);
            for (Slot s : skeleton.getSlots()) if (s.getColor().a < 0.02f) s.setAttachment(null);
            skeleton.getBounds(at, size, temp);
            if (!(size.x > 0f) || Float.isInfinite(at.x) || Float.isNaN(at.x)) continue;
            if (out == null) out = new RectF(at.x, at.y, at.x + size.x, at.y + size.y);
            else out.union(at.x, at.y, at.x + size.x, at.y + size.y);
        }
        return out;
    }

    /** Draws the idle pose very small: where is the picture complete, and which colours has it? */
    private void paint(RectF her) {
        if (bounds.width() <= 0f || bounds.height() <= 0f) return;
        int cols = 192;
        int rows = Math.max(16, Math.min(512, (int) (cols * bounds.height() / bounds.width())));
        Bitmap small = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        canvas.scale(cols / bounds.width(), -rows / bounds.height());
        canvas.translate(-bounds.left, -bounds.bottom);
        SkeletonRenderer renderer = new SkeletonRenderer();
        if (roomData != null) {
            Skeleton room = new Skeleton(roomData);
            pose(room, roomIdle, 0f);
            renderer.renderToCanvas(canvas, renderer.render(room));
        }
        Skeleton skeleton = new Skeleton(data);
        pose(skeleton, idle, 0f);
        renderer.renderToCanvas(canvas, renderer.render(skeleton));

        int[] pixels = new int[cols * rows];
        small.getPixels(pixels, 0, cols, 0, 0, cols, rows);
        int[] cells = Painted.around(pixels, cols, rows,
                (int) ((focusX - bounds.left) / bounds.width() * cols),
                (int) ((bounds.bottom - focusY) / bounds.height() * rows));
        float sx = bounds.width() / cols;
        float sy = bounds.height() / rows;
        float area = (cells[2] - cells[0]) * sx * (cells[3] - cells[1]) * sy;
        // a scene on black has hardly any complete part: then all of it is shown. A usual room is about 3600 x 2400.
        if (area >= Math.min(her.width() * her.height(), 3600f * 2400f) / 5f) {
            // half a cell in: the cells at the edge are only partly painted
            safe.set(bounds.left + (cells[0] + .5f) * sx, bounds.bottom - (cells[3] - .5f) * sy,
                    bounds.left + (cells[2] - .5f) * sx, bounds.bottom - (cells[1] + .5f) * sy);
            Bitmap part = Bitmap.createBitmap(small, cells[0], cells[1], cells[2] - cells[0], cells[3] - cells[1]);
            colors = WallpaperColors.fromBitmap(part);
        }
    }
}
