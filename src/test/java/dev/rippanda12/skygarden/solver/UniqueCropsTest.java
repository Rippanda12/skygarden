package dev.rippanda12.skygarden.solver;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UniqueCropsTest {
    private static List<Integer> all() {
        List<Integer> cells = new ArrayList<>();
        for (int i = 0; i < 100; i++) cells.add(i);
        return cells;
    }

    @Test void planClampsAndCountsLocks() {
        var p = UniqueCrops.plan(10, List.of(new Solution.Placement("wheat", 0, 1),
                new Solution.Placement("red_mushroom", 1, 1), new Solution.Placement("brown_mushroom", 2, 1)), 100);
        assertEquals(10, p.target());
        assertEquals(2, p.lockedGroups().size());
        assertFalse(p.candidates().contains("wheat"));
        assertFalse(p.candidates().contains("brown_mushroom"));
        assertEquals(12, UniqueCrops.plan(50, List.of(), 100).target());
        assertEquals(3, UniqueCrops.plan(10, List.of(), 3).target());
        assertFalse(UniqueCrops.plan(0, List.of(), 100).enabled());
    }

    @Test void solveReachesTenGroups() {
        GreenhouseSolver.loadNatives();
        var req = new Solution.Request(all(), List.of(new Solution.Target("coalroot", true, 0)),
                List.of(), Map.of(), 20, 4, 10);
        Solution.Result r = GreenhouseSolver.solve(req);
        assertTrue(r.status().equals("OPTIMAL") || r.status().equals("FEASIBLE"), r.status());
        assertTrue(UniqueCrops.covered(r.placements()).size() >= 10, "groups " + UniqueCrops.covered(r.placements()));
        assertFalse(r.mutations().isEmpty());
    }

    @Test void progressReportsImprovingLayouts() {
        GreenhouseSolver.loadNatives();
        var seen = new java.util.ArrayList<Solution.Progress>();
        var req = new Solution.Request(all(), List.of(new Solution.Target("coalroot", true, 0)), List.of(), Map.of(), 10, 4);
        Solution.Result r = GreenhouseSolver.solve(req, new java.util.concurrent.atomic.AtomicBoolean(), seen::add);
        assertFalse(seen.isEmpty());
        var last = seen.getLast();
        assertEquals(seen.size(), last.found());
        assertTrue(last.bound() >= last.bestScore() - 1e-9);
        assertTrue(last.bestScore() <= r.score() + 1e-6, last.bestScore() + " vs " + r.score());
        assertFalse(last.best().mutations().isEmpty());
    }
}
