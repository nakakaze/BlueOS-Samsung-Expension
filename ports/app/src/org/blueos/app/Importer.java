/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import com.badlogic.gdx.files.FileHandle;
import com.esotericsoftware.spine.Animation;
import com.esotericsoftware.spine.Event;
import com.esotericsoftware.spine.SkeletonBinary;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.Skin;
import com.esotericsoftware.spine.attachments.AttachmentLoader;
import com.esotericsoftware.spine.attachments.BoundingBoxAttachment;
import com.esotericsoftware.spine.attachments.ClippingAttachment;
import com.esotericsoftware.spine.attachments.MeshAttachment;
import com.esotericsoftware.spine.attachments.PathAttachment;
import com.esotericsoftware.spine.attachments.PointAttachment;
import com.esotericsoftware.spine.attachments.RegionAttachment;
import com.esotericsoftware.spine.attachments.Sequence;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds the characters in the folder the user picked and copies the chosen one into the app, nothing else. The folder
 * is the one the phone with BlueOS takes too (docs/ASSETS.md); its folders may be called anything, the files decide.
 * Everything here talks to the files app, so not on the main thread.
 */
final class Importer {
    /** One character in the picked folder. */
    static final class Found {
        final String id;
        private final List<String> dirs = new ArrayList<>();
        private String voiceDir;

        Found(String id, String dir) {
            this.id = id;
            dirs.add(dir);
        }
    }

    interface Progress {
        void copied(int files, int of);
    }

    private static final class Doc {
        String id;
        String name;
        boolean dir;
    }

    private static final int MAX_DEPTH = 4;
    /** A folder with more folders than this and no lobby in it: one per voice, nothing to look for. */
    private static final int MANY = 60;
    private static final long MAX_FILE = 64L << 20;

    private final ContentResolver resolver;
    private final Uri tree;
    private final Map<String, Found> found = new LinkedHashMap<>();
    private final Map<String, String> rooms = new HashMap<>();
    private final Map<String, String> voices = new HashMap<>();

    Importer(Context context, Uri tree) {
        resolver = context.getContentResolver();
        this.tree = tree;
    }

    /** Throws SecurityException or IOException when the folder is gone or no longer allowed. */
    List<Found> scan() throws IOException {
        walk(DocumentsContract.getTreeDocumentId(tree), null, 0);
        for (Found f : found.values()) {
            for (String name : Library.roomNames(f.id)) if (rooms.containsKey(name)) f.dirs.add(rooms.get(name));
        }
        return new ArrayList<>(found.values());
    }

    private List<Doc> list(String dir) throws IOException {
        List<Doc> out = new ArrayList<>();
        Uri uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir);
        try (Cursor c = resolver.query(uri, new String[] {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c == null) throw new IOException("the files app doesn't answer");
            while (c.moveToNext()) {
                Doc d = new Doc();
                d.id = c.getString(0);
                d.name = c.getString(1);
                d.dir = Document.MIME_TYPE_DIR.equals(c.getString(2));
                if (d.id != null && safe(d.name)) out.add(d);
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IOException("can't list a folder", e);
        }
        return out;
    }

    /** The name becomes a file name here: no way out of the folder. */
    static boolean safe(String name) {
        return name != null && !name.isEmpty() && !name.startsWith(".") && name.indexOf('/') < 0 && name.indexOf('\0') < 0;
    }

    private void walk(String dir, List<Doc> siblings, int depth) throws IOException {
        List<Doc> inside = list(dir);
        List<Doc> dirs = new ArrayList<>();
        boolean lobbies = false;
        for (Doc d : inside) {
            if (d.dir) {
                dirs.add(d);
                if (Library.isLobby(d.name)) lobbies = true;
                continue;
            }
            String base = Library.skeletonBase(d.name);
            if (base == null) continue;
            if (base.equalsIgnoreCase("arona_spr")) figure(Library.ARONA, dir, siblings);
            else if (base.equalsIgnoreCase("NP0035_spr")) figure(Library.PLANA, dir, siblings);
            else if (Library.isLobby(base)) found.putIfAbsent(base, new Found(base, dir));      // a single lobby was picked
        }
        if (lobbies) {
            for (Doc d : dirs) {
                if (Library.isLobby(d.name)) found.putIfAbsent(d.name, new Found(d.name, d.id));
                else if (Library.isRoom(d.name)) rooms.put(d.name.toLowerCase(Locale.ROOT), d.id);
                else for (Doc v : list(d.id)) if (v.dir) voices.put(Library.voiceKey(v.name), v.id);
            }
            return;
        }
        if (depth >= MAX_DEPTH || (depth > 0 && dirs.size() > MANY)) return;
        for (Doc d : dirs) walk(d.id, dirs, depth + 1);
    }

    private void figure(String id, String dir, List<Doc> siblings) {
        Found f = new Found(id, dir);
        if (siblings != null) for (Doc s : siblings) {
            String low = s.name.toLowerCase(Locale.ROOT);
            if (low.equals("голос") || low.equals("voice")) f.voiceDir = s.id;
        }
        found.putIfAbsent(id, f);
    }

    /** Copies one character. All or nothing: a half copied one never shows up. */
    void copy(Context context, Found what, Progress progress) throws IOException {
        File root = Library.root(context);
        File part = new File(root, ".part/" + what.id);
        Library.delete(new File(root, ".part"));
        if (!part.mkdirs()) throw new IOException("no space");
        try {
            List<Doc> model = new ArrayList<>();
            for (String dir : what.dirs) for (Doc d : list(dir)) if (!d.dir && isModel(d.name)) model.add(d);
            int done = 0;
            for (Doc d : model) {
                copy(d, new File(part, d.name));
                progress.copied(++done, model.size());
            }
            File skeleton = Library.mainSkeleton(part);
            if (skeleton == null) throw new IOException("the .skel or .atlas file is missing");
            checkPages(part);

            Set<String> voiceDirs = new LinkedHashSet<>();
            if (what.voiceDir != null) voiceDirs.add(what.voiceDir);
            if (!Library.isFigure(what.id)) for (String key : voiceKeys(what.id, skeleton)) {
                if (voices.containsKey(key)) voiceDirs.add(voices.get(key));
            }
            List<Doc> lines = new ArrayList<>();
            for (String dir : voiceDirs) for (Doc d : list(dir)) if (!d.dir && isSound(d.name)) lines.add(d);
            File voice = new File(part, "voice");
            if (!lines.isEmpty() && !voice.mkdir()) throw new IOException("no space");
            for (Doc d : lines) {
                copy(d, new File(voice, d.name));
                progress.copied(++done, model.size() + lines.size());
            }

            File target = Library.dir(context, what.id);
            Library.delete(target);
            if (!part.renameTo(target)) throw new IOException("can't finish the copy");
            Scene.forget(what.id);
        } catch (RuntimeException e) {                           // the files app, or a file that is no skeleton
            throw new IOException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
        } finally {
            Library.delete(new File(root, ".part"));
        }
    }

    private static boolean isModel(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        return low.endsWith(".skel") || low.endsWith(".atlas") || low.endsWith(".png");
    }

    private static boolean isSound(String name) {
        return name.toLowerCase(Locale.ROOT).matches(".*\\.(ogg|wav|mp3|m4a|opus|flac)");
    }

    private void copy(Doc from, File to) throws IOException {
        try (InputStream in = resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, from.id));
                OutputStream out = new FileOutputStream(to)) {
            if (in == null) throw new IOException("can't open " + from.name);
            byte[] buffer = new byte[1 << 16];
            long size = 0;
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                size += n;
                if (size > MAX_FILE) throw new IOException(from.name + " is too big");
                out.write(buffer, 0, n);
            }
        }
    }

    /** Every picture an atlas names has to be there. */
    private static void checkPages(File dir) throws IOException {
        File[] files = dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".atlas"));
        if (files != null) for (File atlas : files) {
            for (String line : new FileHandle(atlas).readString("UTF-8").split("\r?\n")) {
                String page = line.trim();
                if (page.endsWith(".png") && !new File(dir, page).isFile()) throw new IOException(page + " is missing");
            }
        }
    }

    /** Hers, and the ones her lines name: Mashiro_swimsuit_home says CH0061_MemorialLobby_1. */
    private static Set<String> voiceKeys(String id, File skeleton) {
        Set<String> out = new LinkedHashSet<>();
        out.add(Library.voiceKey(id));
        SkeletonData data = new SkeletonBinary(new NoPictures()).readSkeletonData(new FileHandle(skeleton));
        for (Animation a : data.getAnimations()) for (Animation.Timeline t : a.getTimelines()) {
            if (!(t instanceof Animation.EventTimeline)) continue;
            for (Event e : ((Animation.EventTimeline) t).getEvents()) {
                String line = "Talk".equals(e.getData().getName()) ? e.getString() : null;
                int end = line == null ? -1 : line.toLowerCase(Locale.ROOT).indexOf("_memoriallobby");
                if (end > 0) out.add(Library.voiceKey(line.substring(0, end)));
            }
        }
        return out;
    }

    /** Reads a skeleton for its animations only. */
    private static final class NoPictures implements AttachmentLoader {
        @Override public RegionAttachment newRegionAttachment(Skin s, String n, String p, Sequence q) { return new RegionAttachment(n); }
        @Override public MeshAttachment newMeshAttachment(Skin s, String n, String p, Sequence q) { return new MeshAttachment(n); }
        @Override public BoundingBoxAttachment newBoundingBoxAttachment(Skin s, String n) { return new BoundingBoxAttachment(n); }
        @Override public ClippingAttachment newClippingAttachment(Skin s, String n) { return new ClippingAttachment(n); }
        @Override public PathAttachment newPathAttachment(Skin s, String n) { return new PathAttachment(n); }
        @Override public PointAttachment newPointAttachment(Skin s, String n) { return new PointAttachment(n); }
    }
}
