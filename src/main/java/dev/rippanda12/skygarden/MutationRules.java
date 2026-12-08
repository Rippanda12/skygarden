package dev.rippanda12.skygarden;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which mutations could spread into a slot, ported from skymutations.eu's layout checker:
 * a mutation of size WxH needs every cell empty and unlocked, and among the cells touching that
 * block (8-neighbourhood, each cell counted once) at least N of each required crop.
 */
public final class MutationRules {
    public record Possible(Mutations.Mutation mutation, boolean soilOk) {}

    private MutationRules() {}

    public static List<Possible> possibleAt(GreenhouseScanner.Slot[][] g, int row, int col) {
        List<Possible> out = new ArrayList<>();
        if (!g[row][col].empty()) return out;
        for (Mutations.Mutation m : Mutations.all()) {
            if (m.special()) continue;
            // Try every placement of the WxH block that covers this slot.
            placements:
            for (int r0 = row - m.height() + 1; r0 <= row; r0++) {
                for (int c0 = col - m.width() + 1; c0 <= col; c0++) {
                    if (fits(g, m, r0, c0)) {
                        out.add(new Possible(m, m.allowsSoil(g[row][col].soil())));
                        break placements;
                    }
                }
            }
        }
        return out;
    }

    /**
     * True when the mutation already planted at (row, col) has its recipe met by what surrounds it,
     * i.e. it is in a spot where it could have formed.
     */
    public static boolean satisfiedAt(GreenhouseScanner.Slot[][] g, int row, int col) {
        Mutations.Mutation m = Mutations.get(g[row][col].crop());
        if (m == null || m.special()) return false;
        for (int r0 = row - m.height() + 1; r0 <= row; r0++)
            for (int c0 = col - m.width() + 1; c0 <= col; c0++)
                if (fits(g, m, r0, c0)) return true;
        return false;
    }

    private static boolean fits(GreenhouseScanner.Slot[][] g, Mutations.Mutation m, int r0, int c0) {
        int n = g.length;
        if (r0 < 0 || c0 < 0 || r0 + m.height() > n || c0 + m.width() > n) return false;
        for (int r = r0; r < r0 + m.height(); r++)
            for (int c = c0; c < c0 + m.width(); c++)
                if (!g[r][c].empty() && !m.id().equals(g[r][c].crop())) return false;

        Map<String, Integer> around = new HashMap<>();
        int neighbours = 0;
        for (int r = r0 - 1; r <= r0 + m.height(); r++) {
            for (int c = c0 - 1; c <= c0 + m.width(); c++) {
                boolean inside = r >= r0 && r < r0 + m.height() && c >= c0 && c < c0 + m.width();
                if (inside || r < 0 || c < 0 || r >= n || c >= n) continue;
                String crop = g[r][c].crop();
                if (crop == null) continue;
                neighbours++;
                around.merge(crop, 1, Integer::sum);
            }
        }
        if (m.lonely()) return neighbours == 0;
        if (m.reqs().isEmpty()) return false;
        for (Mutations.Req req : m.reqs())
            if (around.getOrDefault(req.item(), 0) < req.count()) return false;
        return true;
    }
}
