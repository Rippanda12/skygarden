// SPDX-License-Identifier: AGPL-3.0-only
// Port of SkyShards solver/unique_crops.py (see resources/assets/skygarden/solver/LICENSE).
package dev.rippanda12.skygarden.solver;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.Literal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** "Unique crops": keep at least N different crop groups on the grid (+2.5% growth and yield each). */
public final class UniqueCrops {
    public static final List<List<String>> GROUPS = List.of(
            List.of("wheat"), List.of("potato"), List.of("carrot"), List.of("pumpkin"), List.of("melon"),
            List.of("cocoa_beans"), List.of("sugar_cane"), List.of("cactus"), List.of("nether_wart"),
            List.of("wild_rose"), List.of("red_mushroom", "brown_mushroom"), List.of("sunflower", "moonflower"));
    public static final int MAX = GROUPS.size();
    private static final Map<String, Integer> GROUP_OF = new HashMap<>();

    static {
        for (int i = 0; i < GROUPS.size(); i++) for (String n : GROUPS.get(i)) GROUP_OF.put(n, i);
    }

    private UniqueCrops() {}

    public record Plan(int requested, int target, Set<Integer> lockedGroups, List<Integer> openGroups,
                       List<String> candidates) {
        public boolean enabled() { return target > 0; }

        /** True when the locks alone do not reach the target. */
        public boolean needsModel() { return target > lockedGroups.size(); }
    }

    public static final Plan NONE = new Plan(0, 0, Set.of(), List.of(), List.of());

    public static Integer groupOf(String name) {
        return GROUP_OF.get(name);
    }

    public static Plan plan(int requested, List<Solution.Placement> locks, int numCells) {
        if (requested <= 0) return NONE;
        Set<Integer> locked = new TreeSet<>();
        int lockedCells = 0;
        for (Solution.Placement l : locks) {
            Integer g = groupOf(l.name());
            if (g != null) locked.add(g);
            lockedCells += l.size() * l.size();
        }
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < MAX; i++) if (!locked.contains(i)) open.add(i);
        int free = Math.max(0, numCells - lockedCells);
        int target = Math.min(Math.min(requested, MAX), locked.size() + Math.min(open.size(), free));
        List<String> cands = new ArrayList<>();
        if (target > locked.size()) for (int g : open) cands.addAll(GROUPS.get(g));
        return new Plan(requested, target, locked, open, cands);
    }

    /** Gives every candidate crop a variable at every valid position. */
    static void addFillerPositions(CpModel model, Plan plan, Map<String, Map<Integer, BoolVar>> cropVars,
                                   Map<String, List<Integer>> valid) {
        if (!plan.needsModel()) return;
        for (String name : plan.candidates()) {
            Map<Integer, BoolVar> vars = cropVars.computeIfAbsent(name, k -> new java.util.LinkedHashMap<>());
            for (int pos : valid.getOrDefault(name, List.of()))
                vars.computeIfAbsent(pos, p -> model.newBoolVar(name + "_" + p));
        }
    }

    /** Requires at least plan.target groups. False when it cannot fit. */
    static boolean addConstraint(CpModel model, Plan plan, Map<String, Map<Integer, BoolVar>> cropVars) {
        if (!plan.needsModel()) return true;
        int need = plan.target() - plan.lockedGroups().size();
        List<BoolVar> have = new ArrayList<>();
        for (int g : plan.openGroups()) {
            List<Literal> lits = new ArrayList<>();
            for (String n : GROUPS.get(g)) lits.addAll(cropVars.getOrDefault(n, Map.of()).values());
            if (lits.isEmpty()) continue;
            BoolVar h = model.newBoolVar("unique_group_" + g);
            model.addBoolOr(lits).onlyEnforceIf(h);
            have.add(h);
        }
        if (have.size() < need) return false;
        model.addGreaterOrEqual(LinearExpr.sum(have.toArray(new BoolVar[0])), need);
        return true;
    }

    public static Set<Integer> covered(List<Solution.Placement> placements) {
        Set<Integer> out = new TreeSet<>();
        for (Solution.Placement p : placements) {
            Integer g = groupOf(p.name());
            if (g != null) out.add(g);
        }
        return out;
    }
}
