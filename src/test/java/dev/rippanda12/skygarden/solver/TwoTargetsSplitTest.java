package dev.rippanda12.skygarden.solver;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TwoTargetsSplitTest {
    @Test void twoMaximizeTargetsBothGetSpots() {
        List<Integer> cells = new ArrayList<>();
        for (int i = 0; i < 100; i++) cells.add(i);
        var req = new Solution.Request(cells, List.of(new Solution.Target("dustgrain", true, 0),
                new Solution.Target("scourroot", true, 0)), List.of(), Map.of(), 6, 4);
        var r = GreenhouseSolver.solve(req);
        long dust = r.mutations().stream().filter(p -> p.name().equals("dustgrain")).count();
        long scour = r.mutations().stream().filter(p -> p.name().equals("scourroot")).count();
        System.out.println("dustgrain=" + dust + " scourroot=" + scour);
        assertTrue(dust > 0 && scour > 0);
        assertTrue(Math.abs(dust - scour) <= Math.max(dust, scour) / 2 + 1);
    }
}
