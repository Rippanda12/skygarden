package dev.rippanda12.skygarden.plan;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlanDiffTest {
    private static boolean[] allUnlocked() {
        boolean[] u = new boolean[100];
        Arrays.fill(u, true);
        return u;
    }

    private static PlanDiff one(String now, String plant, String spot) {
        String[] n = new String[100], p = new String[100], s = new String[100];
        n[0] = now;
        p[0] = plant;
        s[0] = spot;
        return PlanDiff.of(allUnlocked(), n, p, s);
    }

    @Test void keepWhenSame() {
        PlanDiff d = one("scourroot", "scourroot", null);
        assertEquals(CellState.KEEP, d.cells()[0]);
        assertEquals(1, d.keep());
    }

    @Test void plantWhenEmpty() {
        PlanDiff d = one(null, "scourroot", null);
        assertEquals(CellState.PLANT, d.cells()[0]);
        assertEquals(1, d.plant());
    }

    @Test void clearWhenDifferent() {
        PlanDiff d = one("wheat", "scourroot", null);
        assertEquals(CellState.CLEAR, d.cells()[0]);
        assertEquals(1, d.clear());
    }

    @Test void spotEmptyIsSpot() {
        PlanDiff d = one(null, null, "coalroot");
        assertEquals(CellState.SPOT, d.cells()[0]);
        assertEquals(1, d.spots());
    }

    @Test void spotOccupiedByOtherIsClear() {
        assertEquals(CellState.CLEAR, one("wheat", null, "coalroot").cells()[0]);
    }

    @Test void spotWithTargetIsMutation() {
        PlanDiff d = one("coalroot", null, "coalroot");
        assertEquals(CellState.MUTATION, d.cells()[0]);
        assertEquals(1, d.spots());
    }

    @Test void unlockedFalseIsLocked() {
        boolean[] u = allUnlocked();
        u[0] = false;
        String[] n = new String[100], p = new String[100], s = new String[100];
        p[0] = "wheat";
        assertEquals(CellState.LOCKED, PlanDiff.of(u, n, p, s).cells()[0]);
    }

    @Test void idleWhenNotInPlan() {
        assertEquals(CellState.IDLE, one("wheat", null, null).cells()[0]);
        assertEquals(CellState.EMPTY, one(null, null, null).cells()[1]);
    }

    @Test void countsAddUp() {
        String[] n = new String[100], p = new String[100], s = new String[100];
        n[0] = "a"; p[0] = "a";             // keep
        n[1] = "a"; p[1] = "a";             // keep
        p[2] = "b";                         // plant
        n[3] = "x"; p[3] = "b";             // clear
        s[4] = "m";                         // spot
        n[5] = "m"; s[5] = "m";             // mutation
        n[6] = "x"; s[6] = "m";             // clear
        PlanDiff d = PlanDiff.of(allUnlocked(), n, p, s);
        assertEquals(2, d.keep());
        assertEquals(1, d.plant());
        assertEquals(2, d.clear());
        assertEquals(2, d.spots());
    }
}
