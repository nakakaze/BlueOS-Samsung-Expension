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
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The characters on this phone: Blue-chan comes with the app, everything else is a copy of the user's own files. */
final class Library {
    static final String BLUECHAN = "bluechan";
    static final String ARONA = "arona";
    static final String PLANA = "plana";
    private static final String TAG = "BlueOSApp";

    private static Map<String, String> names;

    private Library() {}

    static File root(Context context) {
        return new File(context.getFilesDir(), "scenes");
    }

    static File dir(Context context, String id) {
        return new File(root(context), id);
    }

    static boolean isFigure(String id) {
        return BLUECHAN.equals(id) || ARONA.equals(id) || PLANA.equals(id);
    }

    static boolean has(Context context, String id) {
        return BLUECHAN.equals(id) || mainSkeleton(dir(context, id)) != null;
    }

    /** The ids of all copied scenes. */
    static List<String> copied(Context context) {
        List<String> out = new ArrayList<>();
        File[] dirs = root(context).listFiles(File::isDirectory);
        if (dirs != null) for (File d : dirs) if (!d.getName().startsWith(".") && mainSkeleton(d) != null) out.add(d.getName());
        return out;
    }

    static void delete(File f) {
        File[] inside = f.listFiles();
        if (inside != null) for (File i : inside) delete(i);
        if (f.exists() && !f.delete()) Log.w(TAG, "can't delete " + f.getName());
    }

    /** The scene's own skeleton (not the room's, see {@link #roomNames}). */
    static File mainSkeleton(File dir) {
        File other = null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        List<String> rooms = roomNames(dir.getName());
        for (File f : files) {
            String base = skeletonBase(f.getName());
            if (base == null || !atlas(f).isFile()) continue;
            if (base.equalsIgnoreCase(dir.getName())) return f;
            if (!rooms.contains(base.toLowerCase(Locale.ROOT))) other = f;
        }
        return other;
    }

    /** Some lobbies keep the room in a second skeleton, drawn first with the same camera. */
    static File roomSkeleton(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        List<String> rooms = roomNames(dir.getName());
        for (File f : files) {
            String base = skeletonBase(f.getName());
            if (base != null && rooms.contains(base.toLowerCase(Locale.ROOT)) && atlas(f).isFile()) return f;
        }
        return null;
    }

    static File atlas(File skeleton) {
        return new File(skeleton.getParentFile(), skeletonBase(skeleton.getName()) + ".atlas");
    }

    /** «Airi_home.skel» → «Airi_home», anything else → null. */
    static String skeletonBase(String file) {
        return file.toLowerCase(Locale.ROOT).endsWith(".skel") ? file.substring(0, file.length() - 5) : null;
    }

    /** The game names a room Hoshino_home_background, akari_bg or CH0060BG_home. */
    static List<String> roomNames(String lobby) {
        String low = lobby.toLowerCase(Locale.ROOT);
        String base = low.endsWith("_home") ? low.substring(0, low.length() - 5) : low;
        return List.of(low + "_background", base + "_bg", base + "bg_home");
    }

    static boolean isRoom(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        return low.endsWith("_background") || low.endsWith("_bg") || low.endsWith("bg_home");
    }

    static boolean isLobby(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith("_home") && !isRoom(name);
    }

    /** «Aru_newyear_home» → «arunewyear»: whose voice lines, and the key of her name. */
    static String voiceKey(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        if (low.endsWith("_home")) low = low.substring(0, low.length() - 5);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < low.length(); i++) if (Character.isLetterOrDigit(low.charAt(i))) out.append(low.charAt(i));
        return out.toString();
    }

    /** Any letter case, no leading zeros: a lobby asks for «Nonomi_MemorialLobby_01», the file is «…_1». */
    static String soundName(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("_0+(\\d)", "_$1");
    }

    /** Her name: «CH0058_home» → «Hifumi (Swimsuit)». */
    static String title(Context context, String id) {
        if (BLUECHAN.equals(id)) return "Blue-chan";
        if (ARONA.equals(id)) return "Arona";
        if (PLANA.equals(id)) return "Plana";
        String known = names(context).get(voiceKey(id));
        if (known != null) return known;
        return (isLobby(id) ? id.substring(0, id.length() - 5) : id).replace('_', ' ');
    }

    private static synchronized Map<String, String> names(Context context) {
        if (names == null) {
            Map<String, String> read = new HashMap<>();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    context.getAssets().open("lobby-names.tsv"), StandardCharsets.UTF_8))) {
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    int tab = line.indexOf('\t');
                    if (tab > 0) read.put(line.substring(0, tab), line.substring(tab + 1));
                }
            } catch (IOException e) {
                Log.w(TAG, "no lobby names", e);
            }
            names = read;
        }
        return names;
    }
}
