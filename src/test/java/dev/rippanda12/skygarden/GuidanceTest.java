package dev.rippanda12.skygarden;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GuidanceTest {
    private static GreenhouseScanner.Slot[][] grid(String soil) {
        var g = new GreenhouseScanner.Slot[10][10];
        for (int r = 0; r < 10; r++) for (int c = 0; c < 10; c++) g[r][c] = new GreenhouseScanner.Slot(false, soil, null, -1, null);
        return g;
    }

    private static Guidance.Task find(List<Guidance.Task> t, Guidance.Kind k, String item) {
        return t.stream().filter(x -> x.kind() == k && x.item().equals(item)).findFirst().orElse(null);
    }

    @Test void plantClearAndSoilTasks() {
        var g = grid("farmland");
        g[0][0] = new GreenhouseScanner.Slot(false, "farmland", "SEEDS", 7, null);      // wanted wheat: done
        g[0][2] = new GreenhouseScanner.Slot(false, "farmland", "CARROT", 3, null);     // on a spot: clear
        String[][] plant = new String[10][10], slot = new String[10][10];
        plant[0][0] = "SEEDS";
        plant[0][1] = "SEEDS";
        plant[1][0] = "NETHER_STALK";   // needs soul sand: soil task
        slot[0][2] = "ASHWREATH";       // needs soul sand too
        var t = Guidance.tasks(new Planner.Plan(5, plant, slot), g);

        var wheat = find(t, Guidance.Kind.PLANT, "SEEDS");
        assertEquals(1, wheat.done());
        assertEquals(2, wheat.total());
        assertEquals("gfs SEEDS 1", Guidance.gfs(wheat));
        assertEquals(1, find(t, Guidance.Kind.CLEAR, "CARROT").total());
        assertEquals(2, find(t, Guidance.Kind.SOIL, "soul_sand").total());
        assertNull(find(t, Guidance.Kind.SOIL, "farmland"));
    }

    @Test void finishedPlantHasNoCommand() {
        var g = grid("farmland");
        g[0][0] = new GreenhouseScanner.Slot(false, "farmland", "SEEDS", 7, null);
        String[][] plant = new String[10][10];
        plant[0][0] = "SEEDS";
        var t = Guidance.tasks(new Planner.Plan(5, plant, new String[10][10]), g);
        assertNull(Guidance.gfs(find(t, Guidance.Kind.PLANT, "SEEDS")));
    }
}
