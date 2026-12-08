package dev.rippanda12.skygarden.plan;

import dev.rippanda12.skygarden.solver.Solution;
import dev.rippanda12.skygarden.solver.SolverData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.Set;

/** The plan being edited: target, user edits and the last solve result. Names are SkyShards ids. */
public final class PlanDraft {
    public int plot = -1;
    public TargetSpec target;
    /** More mutations grown in the same greenhouse at once (an ingredient step sharing a plot). */
    public List<TargetSpec> extraTargets = new ArrayList<>();
    public boolean keepPlanted = true;
    /** cell → plant the user insists on (painted or locked). */
    public Map<Integer, String> userLocks = new LinkedHashMap<>();
    /** Cells the solver may not use. */
    public Set<Integer> blocked = new TreeSet<>();
    /** Planted cells the user will dig up: their crop is not kept. Not saved with the plan. */
    public Set<Integer> freed = new TreeSet<>();
    /** Keep at least this many different crops (SkyShards "Unique crops"); 0 = off. */
    public int uniqueCrops;
    public ResultSpec result;
    /** The saved plan this draft was opened from or last saved to, or null. */
    public String savedPlanId;

    /**
     * Builds a solver request. Cells are the unlocked ones minus blocked; each usable cell gets at most
     * one lock: the user's, else (when keepPlanted) what is planted now. Unknown or multi-cell names
     * are dropped, since the solver rejects them.
     */
    public Solution.Request toRequest(boolean[] unlocked, String[] now, double seconds, int threads) {
        if (!freed.isEmpty()) {
            now = now.clone();
            for (int c : freed) now[c] = null;
        }
        SolverData data = SolverData.get();
        List<Integer> cells = new ArrayList<>();
        List<Solution.Placement> locks = new ArrayList<>();
        for (int cell = 0; cell < unlocked.length; cell++) {
            if (!unlocked[cell] || blocked.contains(cell)) continue;
            cells.add(cell);
            String name = userLocks.get(cell);
            if (name == null && keepPlanted) name = now[cell];
            if (name == null || !known(data, name) || data.sizeOf(name) != 1) continue;
            locks.add(new Solution.Placement(name, cell, 1, true));
        }
        List<Solution.Target> ts = new ArrayList<>();
        for (TargetSpec t : targets()) ts.add(new Solution.Target(t.mutation(), t.maximize(), t.count()));
        return new Solution.Request(cells, ts, locks, Map.of(), seconds, threads, uniqueCrops);
    }

    /** The main target then the extra ones. */
    public List<TargetSpec> targets() {
        List<TargetSpec> out = new ArrayList<>();
        out.add(target);
        if (extraTargets != null) out.addAll(extraTargets);
        return out;
    }

    private static boolean known(SolverData data, String name) {
        return data.crops.containsKey(name) || data.mutations.containsKey(name);
    }

    public PlanVersion toVersion() {
        List<LockSpec> locks = new ArrayList<>();
        userLocks.forEach((cell, name) -> locks.add(new LockSpec(name, cell)));
        return new PlanVersion(System.currentTimeMillis(), target, keepPlanted, locks, new ArrayList<>(blocked), result,
                uniqueCrops, new ArrayList<>(freed), new ArrayList<>(extraTargets));
    }

    public static PlanDraft from(SavedPlan p) {
        PlanDraft d = new PlanDraft();
        PlanVersion v = p.latest();
        d.plot = p.greenhousePlot;
        d.savedPlanId = p.id;
        d.target = v.target();
        d.keepPlanted = v.keepPlanted();
        if (v.userLocks() != null) for (LockSpec l : v.userLocks()) d.userLocks.put(l.cell(), l.name());
        if (v.blocked() != null) d.blocked.addAll(v.blocked());
        d.result = v.result();
        d.uniqueCrops = v.uniqueCrops() == null ? 0 : v.uniqueCrops();
        if (v.freed() != null) d.freed.addAll(v.freed());
        if (v.extraTargets() != null) d.extraTargets.addAll(v.extraTargets());
        return d;
    }

    public static ResultSpec toResult(Solution.Result r) {
        List<PlacementSpec> plants = new ArrayList<>(), spots = new ArrayList<>();
        for (Solution.Placement p : r.placements()) plants.add(new PlacementSpec(p.name(), p.position(), p.size(), p.locked()));
        for (Solution.Placement p : r.mutations()) spots.add(new PlacementSpec(p.name(), p.position(), p.size(), false));
        return new ResultSpec(r.status(), r.mutations().size(), plants, spots);
    }
}
