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
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Her voice: the lines copied with her, or Blue-chan's own ones from the app. Silent unless {@link #on}. */
final class Voice {
    private static final String TAG = "BlueOSApp";
    private static final String OWN = "voice";

    private final Context context;
    private final Scene scene;
    private MediaPlayer player;
    boolean on;
    /** The wallpaper keeps quiet while the phone is on silent or vibrate. */
    boolean followRinger;

    Voice(Context context, Scene scene) {
        this.context = context;
        this.scene = scene;
    }

    boolean speaking() {
        return player != null;
    }

    /** A line by the name the lobby asks for (Airi_MemorialLobby_1_1). */
    void say(String name) {
        if (!allowed() || name == null || name.isEmpty() || scene.dir == null) return;
        String want = Library.soundName(name);
        for (File f : files()) if (want.equals(Library.soundName(base(f.getName())))) {
            start(f, null);
            return;
        }
        Log.i(TAG, "no voice file " + name);
    }

    /** Any line she would say to a tap. */
    void sayAny() {
        if (!allowed() || speaking()) return;
        List<File> copied = new ArrayList<>();
        List<String> own = new ArrayList<>();
        if (scene.dir == null) {
            try {
                String[] all = context.getAssets().list(OWN);
                if (all != null) for (String n : all) if (n.startsWith("tap_")) own.add(n);
            } catch (IOException e) {
                Log.w(TAG, "no own voice", e);
            }
            if (!own.isEmpty()) start(null, OWN + "/" + own.get((int) (Math.random() * own.size())));
            return;
        }
        List<File> all = files();
        for (File f : all) if (f.getName().matches("(Work_(In|Talk|Sit_Exit|Watch_Exit)|Academy_Talk|MultiFloorRaid_Idle)_.*")) copied.add(f);
        if (copied.isEmpty()) copied = all;
        if (!copied.isEmpty()) start(copied.get((int) (Math.random() * copied.size())), null);
    }

    void stop() {
        if (player == null) return;
        player.release();
        player = null;
    }

    private boolean allowed() {
        if (!on) return false;
        AudioManager audio = context.getSystemService(AudioManager.class);
        if (followRinger && audio.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return false;
        return speaking() || !audio.isMusicActive();             // the user's own music wins
    }

    private List<File> files() {
        List<File> out = new ArrayList<>();
        File[] all = new File(scene.dir, OWN).listFiles(File::isFile);
        if (all != null) out.addAll(List.of(all));
        return out;
    }

    private static String base(String file) {
        int dot = file.lastIndexOf('.');
        return dot < 0 ? file : file.substring(0, dot);
    }

    private void start(File file, String asset) {
        stop();
        MediaPlayer p = new MediaPlayer();
        try {
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            if (file != null) {
                p.setDataSource(file.getPath());
            } else {
                try (AssetFileDescriptor fd = context.getAssets().openFd(asset)) {
                    p.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                }
            }
            p.setOnCompletionListener(done -> {
                if (player == done) stop();
            });
            p.prepare();
            p.start();
            player = p;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "can't play " + (file != null ? file.getName() : asset), e);
            p.release();
        }
    }
}
