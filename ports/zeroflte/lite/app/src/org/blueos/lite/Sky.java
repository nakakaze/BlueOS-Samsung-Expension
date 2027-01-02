/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.lite;

/** The colours behind Blue-chan: top, bottom, halo (ARGB). */
final class Sky {
    private Sky() {}

    static int[] at(int hour) {
        if (hour >= 6 && hour < 9) return new int[] {0xFF8FC7FF, 0xFFFFE9DC, 0x99FFFFFF};
        if (hour >= 9 && hour < 17) return new int[] {0xFF5FB2FF, 0xFFEAF6FF, 0xB3FFFFFF};
        if (hour >= 17 && hour < 21) return new int[] {0xFF4C6FC4, 0xFFFFC9B0, 0x99FFFFFF};
        return new int[] {0xFF0D1626, 0xFF27466F, 0x665FB2FF};
    }
}
