package dev.rippanda12.skygarden;

import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.plan.TargetSpec;
import dev.rippanda12.skygarden.solver.GreenhouseSolver;
import dev.rippanda12.skygarden.solver.Solution;
import dev.rippanda12.skygarden.solver.SolverData;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Rough, never-shown layouts that answer "how many of each ingredient for a full greenhouse":
 * the goal is solved as many-as-fit on one empty greenhouse, then each mutation ingredient is
 * solved for exactly the count that layout uses, and so on down. Runs quietly in the background.
 */
public final class Estimates {
    private static final double SECONDS = 6;
    /** goal → (ingredient → how many to have, summed over the tree). */
    private static final Map<String, Map<String, Integer>> done = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> pending = new ConcurrentHashMap<>();

    private Estimates() {}

    /** Totals for a goal, or null while still working it out (starts the work on first ask). */
    public static Map<String, Integer> totals(String goal, int plot) {
        Map<String, Integer> r = done.get(goal);
        if (r != null) return r;
        if (pending.putIfAbsent(goal, true) == null) start(goal, plot);
        return null;
    }

    /** How many of one mutation the goal's layout plants (for an ingredient plan's target), or 0. */
    public static int need(String goal, String mutation) {
        Map<String, Integer> r = done.get(goal);
        return r == null ? 0 : r.getOrDefault(mutation, 0);
    }

    private static void start(String goal, int plot) {
        boolean[] unlocked = new boolean[100];
        var level = Minecraft.getInstance().level;
        var scan = level == null ? null : GreenhouseScanner.cached(level, plot);
        if (scan != null) unlocked = Planner.unlocked(scan);
        else java.util.Arrays.fill(unlocked, true);
        boolean[] cells = unlocked;
        Thread.ofVirtual().name("skygarden-estimate").start(() -> {
            Map<String, Integer> totals = new LinkedHashMap<>();
            try {
                walk(goal, 0, cells, totals, 0);
            } catch (Throwable t) {
                SkyGarden.LOGGER.debug("Estimate for {} failed", goal, t);
            }
            done.put(goal, totals);
            pending.remove(goal);
            Minecraft.getInstance().execute(Estimates::refreshScreen);
        });
    }

    /** Solves mutation m (count 0 = as many as fit) and adds what its layout plants to totals. */
    private static void walk(String m, int count, boolean[] cells, Map<String, Integer> totals, int depth) {
        if (depth > 6) return;
        PlanDraft d = new PlanDraft();
        d.target = new TargetSpec(m, count <= 0, Math.max(0, count));
        d.keepPlanted = false;
        Solution.Request req = d.toRequest(cells, new String[100], SECONDS,
                Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
        Solution.Result res = GreenhouseSolver.solve(req, new AtomicBoolean());
        Map<String, Integer> used = new HashMap<>();
        for (Solution.Placement p : res.placements()) used.merge(p.name(), 1, Integer::sum);
        SolverData data = SolverData.get();
        for (var e : used.entrySet()) {
            totals.merge(e.getKey(), e.getValue(), Integer::sum);
            if (data.mutations.containsKey(e.getKey())) walk(e.getKey(), e.getValue(), cells, totals, depth + 1);
        }
    }

    private static void refreshScreen() {
        if (Minecraft.getInstance().gui.screen() instanceof dev.rippanda12.skygarden.gui.PlannerScreen ps) ps.refreshNeed();
    }
}
