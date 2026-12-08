// SPDX-License-Identifier: AGPL-3.0-only
// Ported from SkyShards-Solver solver/helpers.py.
package dev.rippanda12.skygarden.solver;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Cells are encoded as row * 10 + col (the greenhouse is at most 10x10). */
public final class Grid {
    public static final int N = 10;
    private static final int[][] ADJ = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}};

    private Grid() {}

    public static int cell(int r, int c) {
        return r * N + c;
    }

    public static int row(int cell) {
        return cell / N;
    }

    public static int col(int cell) {
        return cell % N;
    }

    /** Cells covered by a size x size plant whose top-left is pos; -1 entries if off-grid. */
    public static List<Integer> cropCells(int pos, int size) {
        List<Integer> out = new ArrayList<>(size * size);
        int r = row(pos), c = col(pos);
        for (int dr = 0; dr < size; dr++)
            for (int dc = 0; dc < size; dc++) {
                int rr = r + dr, cc = c + dc;
                out.add(rr < N && cc < N ? cell(rr, cc) : -1);
            }
        return out;
    }

    public static boolean canPlace(int pos, int size, Set<Integer> cellSet) {
        for (int c : cropCells(pos, size)) if (c < 0 || !cellSet.contains(c)) return false;
        return true;
    }

    public static List<Integer> validPlacements(List<Integer> cells, int size) {
        Set<Integer> set = Set.copyOf(cells);
        List<Integer> out = new ArrayList<>();
        for (int c : cells) if (canPlace(c, size, set)) out.add(c);
        return out;
    }

    /** Cells 8-adjacent to a plant of the given size at pos, inside cellSet. */
    public static Set<Integer> adjacent(int pos, int size, Set<Integer> cellSet) {
        Set<Integer> own = new LinkedHashSet<>(cropCells(pos, size));
        Set<Integer> out = new LinkedHashSet<>();
        for (int mc : own) {
            if (mc < 0) continue;
            for (int[] d : ADJ) {
                int r = row(mc) + d[0], c = col(mc) + d[1];
                if (r < 0 || c < 0 || r >= N || c >= N) continue;
                int a = cell(r, c);
                if (!own.contains(a) && cellSet.contains(a)) out.add(a);
            }
        }
        return out;
    }
}
