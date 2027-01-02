/*
 * SPDX-FileCopyrightText: 2026 GDmio (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

/** Plain arithmetic, so it can be tried on a computer. */
final class Painted {
    private Painted() {}

    /**
     * The largest completely painted rectangle that holds the cell (col, row) — her face — as left, top, right, bottom
     * (right and bottom not included). Per row, the painted run above each column is a histogram; from her column it
     * grows toward the higher side while it still reaches up to her row.
     */
    static int[] around(int[] argb, int cols, int rows, int col, int row) {
        int fc = Math.max(0, Math.min(cols - 1, col));
        int fr = Math.max(0, Math.min(rows - 1, row));
        int[] run = new int[cols];
        int[] best = new int[4];
        int bestArea = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) run[c] = (argb[r * cols + c] >>> 24) >= 200 ? run[c] + 1 : 0;
            int need = r - fr + 1;
            if (r < fr || run[fc] < need) continue;
            int left = fc;
            int right = fc;
            int height = run[fc];
            while (true) {
                int area = height * (right - left + 1);
                if (area > bestArea) {
                    bestArea = area;
                    best = new int[] {left, r + 1 - height, right + 1, r + 1};
                }
                int onLeft = left > 0 ? run[left - 1] : -1;
                int onRight = right < cols - 1 ? run[right + 1] : -1;
                int next = Math.max(onLeft, onRight);
                if (next < need) break;
                if (onLeft >= onRight) left--;
                else right++;
                height = Math.min(height, next);
            }
        }
        return best;
    }
}
