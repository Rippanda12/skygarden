package dev.rippanda12.skygarden.plan;

import dev.rippanda12.skygarden.solver.SolverData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * A chain of plans: grow the mutations a target needs first (deepest ingredient first), then the target.
 * Ingredients at the same depth don't need each other, so they grow at the same time: one plan per
 * greenhouse, and when there are more ingredients than greenhouses a plan grows several at once.
 */
public final class PlanChain {
    public String id = UUID.randomUUID().toString();
    public List<PlanDraft> steps = new ArrayList<>();
    public int index;

    public static PlanChain build(PlanDraft last, List<Integer> greenhouses) {
        return build(last, greenhouses, Set.of());
    }

    /** As build, but mutations in have are already owned: no step for them or their ingredients. */
    public static PlanChain build(PlanDraft last, List<Integer> greenhouses, Set<String> have) {
        SolverData data = SolverData.get();
        Map<String, Integer> depth = new LinkedHashMap<>();
        walk(data, last.target.mutation(), 0, depth, have);
        depth.remove(last.target.mutation());
        Map<Integer, List<String>> levels = new TreeMap<>(java.util.Comparator.reverseOrder());
        depth.forEach((m, d) -> levels.computeIfAbsent(d, k -> new ArrayList<>()).add(m));

        // Other greenhouses first, the goal's own greenhouse last (it's torn up for the goal anyway).
        List<Integer> plots = new ArrayList<>(greenhouses);
        plots.remove(Integer.valueOf(last.plot));
        plots.add(last.plot);

        PlanChain c = new PlanChain();
        for (List<String> level : levels.values()) {
            int n = Math.min(plots.size(), level.size());
            List<PlanDraft> group = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                PlanDraft d = new PlanDraft();
                d.plot = plots.get(i);
                d.keepPlanted = false;
                group.add(d);
            }
            for (int i = 0; i < level.size(); i++) {
                PlanDraft d = group.get(i % n);
                TargetSpec t = new TargetSpec(level.get(i), true, 0);
                if (d.target == null) d.target = t;
                else d.extraTargets.add(t);
            }
            c.steps.addAll(group);
        }
        c.steps.add(last);
        c.refreshCounts(c.steps.size() - 1);
        return c;
    }

    private static void walk(SolverData data, String m, int d, Map<String, Integer> depth, Set<String> have) {
        if (d > 0 && have.contains(m)) return;
        if (depth.getOrDefault(m, -1) >= d) return;
        depth.put(m, d);
        SolverData.Mutation def = data.mutations.get(m);
        if (def == null) return;
        for (SolverData.Req r : def.requirements())
            if (data.mutations.containsKey(r.crop())) walk(data, r.crop(), d + 1, depth, have);
    }

    /** After step i is solved: earlier steps growing its ingredients aim for exactly what it plants. */
    public void refreshCounts(int i) {
        PlanDraft done = steps.get(i);
        if (done.result == null) return;
        Map<String, Integer> need = new LinkedHashMap<>();
        for (PlacementSpec p : done.result.placements()) need.merge(p.name(), 1, Integer::sum);
        for (int j = 0; j < i; j++) {
            PlanDraft s = steps.get(j);
            boolean changed = false;
            Integer n = need.get(s.target.mutation());
            if (n != null && n > 0 && (s.target.maximize() || s.target.count() != n)) {
                s.target = new TargetSpec(s.target.mutation(), false, n);
                changed = true;
            }
            for (int k = 0; k < s.extraTargets.size(); k++) {
                TargetSpec t = s.extraTargets.get(k);
                Integer m = need.get(t.mutation());
                if (m != null && m > 0 && (t.maximize() || t.count() != m)) {
                    s.extraTargets.set(k, new TargetSpec(t.mutation(), false, m));
                    changed = true;
                }
            }
            if (changed) s.result = null;
        }
    }

    /** Earlier steps that grow an ingredient of step k. */
    public List<Integer> dependsOn(int k) {
        SolverData data = SolverData.get();
        java.util.Set<String> ingredients = new java.util.HashSet<>();
        for (TargetSpec t : steps.get(k).targets()) {
            var m = data.mutations.get(t.mutation());
            if (m != null) for (SolverData.Req r : m.requirements()) ingredients.add(r.crop());
        }
        List<Integer> out = new ArrayList<>();
        for (int j = 0; j < k; j++)
            for (TargetSpec t : steps.get(j).targets())
                if (ingredients.contains(t.mutation())) { out.add(j); break; }
        return out;
    }

    public PlanDraft current() {
        return steps.get(index);
    }

    /** Drops a step ("I already have it"). The final step can't be removed. */
    public void remove(int i) {
        if (steps.size() <= 1 || i == steps.size() - 1) return;
        steps.remove(i);
        if (index >= steps.size()) index = steps.size() - 1;
    }
}
