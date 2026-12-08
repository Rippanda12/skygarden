package dev.rippanda12.skygarden.solver;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertTrue;

class GreenhouseSolverCancelTest {
    @Test void cancelStopsQuickly() throws Exception {
        GreenhouseSolver.loadNatives(); // one-time ~10 s unpack; not what this test measures
        List<Integer> cells = new ArrayList<>();
        for (int i = 0; i < 100; i++) cells.add(i);
        var req = new Solution.Request(cells, List.of(new Solution.Target("coalroot", true, 0)),
                List.of(), Map.of(), 60, 2);
        AtomicBoolean cancel = new AtomicBoolean();
        Thread t = new Thread(() -> {
            try { Thread.sleep(500); } catch (InterruptedException ignored) { }
            cancel.set(true);
        });
        long start = System.nanoTime();
        t.start();
        Solution.Result r = GreenhouseSolver.solve(req, cancel);
        double secs = (System.nanoTime() - start) / 1e9;
        assertTrue(secs < 5, "took " + secs + "s, status " + r.status());
    }
}
