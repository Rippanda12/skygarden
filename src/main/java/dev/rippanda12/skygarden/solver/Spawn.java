// SPDX-License-Identifier: AGPL-3.0-only
// Ported from SkyShards-Solver solver/spawn.py.
package dev.rippanda12.skygarden.solver;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Spawn-weight maths: multiplicity, marginal rates and exact layout scoring. */
public final class Spawn {
    public static final int BLANK_FILL_TO = 100;
    public static final int RATE_SCALE = 10_000;
    public static final int MULTIPLICITY_SEARCH_CAP = 3;

    /** Mutations whose weight grows with extra copies of one ingredient. */
    private record Quirk(String scalingCrop, int fullWeightCount) {}

    private static final Map<String, Quirk> QUIRKS = Map.of("ashwreath", new Quirk("nether_wart", 4));

    private Spawn() {}

    /** (crop, base count) driving the weight past the minimum, or null. */
    static SolverData.Req scalingRequirement(SolverData.Mutation m) {
        Quirk q = QUIRKS.get(m.name());
        if (q == null) return null;
        for (SolverData.Req r : m.requirements()) if (r.crop().equals(q.scalingCrop())) return r;
        return null;
    }

    static int fullWeightMultiplicity(SolverData.Mutation m) {
        SolverData.Req s = scalingRequirement(m);
        if (s == null) return 1;
        return Math.max(1, QUIRKS.get(m.name()).fullWeightCount() - s.count() + 1);
    }

    static int maxMultiplicity(SolverData.Mutation m, int ring) {
        SolverData.Req s = scalingRequirement(m);
        if (s == null || s.count() <= 0) return 1;
        int required = m.requirements().stream().mapToInt(SolverData.Req::count).sum();
        int room = ring - required;
        if (room < 0) return 0;
        return Math.max(0, Math.min(room + 1, fullWeightMultiplicity(m)));
    }

    static int solverMultiplicityCap(SolverData.Mutation m, int ring) {
        return Math.min(maxMultiplicity(m, ring), MULTIPLICITY_SEARCH_CAP);
    }

    static double effectiveWeight(SolverData.Mutation m, int k) {
        double w = m.spawnWeight();
        if (w <= 0 || k <= 0) return 0;
        SolverData.Req s = scalingRequirement(m);
        if (s == null) return w;
        int full = QUIRKS.get(m.name()).fullWeightCount();
        if (full <= 0) return w;
        return Math.min(w, w * (s.count() + k - 1) / full);
    }

    /** Scaled marginal gain of each multiplicity unit (sole-candidate case). */
    static int[] marginalRates(SolverData.Mutation m, int kMax) {
        int[] scaled = new int[Math.max(kMax, 0) + 1];
        for (int k = 1; k < scaled.length; k++)
            scaled[k] = (int) Math.min(RATE_SCALE, Math.floor(RATE_SCALE * effectiveWeight(m, k) / BLANK_FILL_TO));
        int[] out = new int[scaled.length - 1];
        for (int k = 1; k < scaled.length; k++) out[k - 1] = scaled[k] - scaled[k - 1];
        return out;
    }

    static int multiplicity(SolverData.Mutation m, Map<String, Integer> adj) {
        if (m.requiresZeroAdjacent()) {
            for (int v : adj.values()) if (v > 0) return 0;
            return 1;
        }
        if ("all_positive_crop_effects".equals(m.special())) return 0; // effects model not ported
        if (m.requirements().isEmpty()) return 0;
        for (SolverData.Req r : m.requirements()) if (adj.getOrDefault(r.crop(), 0) < r.count()) return 0;
        SolverData.Req s = scalingRequirement(m);
        if (s == null) return 1;
        int k = adj.getOrDefault(s.crop(), 0) - s.count() + 1;
        return Math.max(1, Math.min(k, fullWeightMultiplicity(m)));
    }

    static List<SolverData.Mutation> candidates(Set<String> placed, Collection<SolverData.Mutation> all) {
        List<SolverData.Mutation> out = new ArrayList<>();
        for (SolverData.Mutation m : all) {
            if (m.spawnWeight() <= 0) continue;
            if (m.special() != null && !m.requiresZeroAdjacent()) continue;
            if (m.requirements().isEmpty() && !m.requiresZeroAdjacent()) continue;
            boolean ok = true;
            for (SolverData.Req r : m.requirements()) if (!placed.contains(r.crop())) ok = false;
            if (ok) out.add(m);
        }
        return out;
    }

    /** Expected spawns per tick per mutation for a finished layout (spawn.py score_layout). */
    public static Map<String, Double> scoreLayout(Set<Integer> cellSet, List<Solution.Placement> placements,
                                                  List<Solution.Placement> slots, SolverData data) {
        Map<Integer, String> owner = new HashMap<>();
        for (Solution.Placement p : placements)
            for (int c : Grid.cropCells(p.position(), p.size())) owner.put(c, p.name());
        List<SolverData.Mutation> cands = candidates(Set.copyOf(owner.values()), data.mutations.values());
        Map<String, Double> rates = new LinkedHashMap<>();
        for (Solution.Placement slot : slots) {
            SolverData.Mutation target = data.mutations.get(slot.name());
            if (target == null) continue;
            Map<String, Integer> counts = new HashMap<>();
            for (int c : Grid.adjacent(slot.position(), slot.size(), cellSet)) {
                String o = owner.get(c);
                if (o != null) counts.merge(o, 1, Integer::sum);
            }
            List<SolverData.Mutation> pool = new ArrayList<>(cands);
            if (!pool.contains(target)) pool.add(target);
            double sum = 0, mine = 0;
            for (SolverData.Mutation m : pool) {
                int k = multiplicity(m, counts);
                if (k <= 0) continue;
                double w = effectiveWeight(m, k);
                if (w <= 0) continue;
                sum += w;
                if (m == target) mine = w;
            }
            double p = sum == 0 ? 0 : mine / Math.max(BLANK_FILL_TO, sum);
            if (p > 0) rates.merge(target.name(), p, Double::sum);
        }
        return rates;
    }
}
