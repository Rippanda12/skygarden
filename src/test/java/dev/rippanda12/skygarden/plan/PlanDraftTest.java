package dev.rippanda12.skygarden.plan;

import dev.rippanda12.skygarden.solver.Solution;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlanDraftTest {
    private static boolean[] unlocked() {
        boolean[] u = new boolean[100];
        Arrays.fill(u, true);
        return u;
    }

    private static PlanDraft draft() {
        PlanDraft d = new PlanDraft();
        d.plot = 5;
        d.target = new TargetSpec("coalroot", true, 0);
        d.keepPlanted = false;
        return d;
    }

    private static Solution.Placement lockAt(Solution.Request r, int cell) {
        return r.locks().stream().filter(l -> l.position() == cell).findFirst().orElse(null);
    }

    @Test void blockedCellsExcluded() {
        PlanDraft d = draft();
        d.blocked.add(12);
        Solution.Request r = d.toRequest(unlocked(), new String[100], 30, 1);
        assertFalse(r.cells().contains(12));
        assertEquals(99, r.cells().size());
    }

    @Test void userLockOnLockedCellDropped() {
        PlanDraft d = draft();
        d.userLocks.put(7, "scourroot");
        boolean[] u = unlocked();
        u[7] = false;
        assertTrue(d.toRequest(u, new String[100], 30, 1).locks().isEmpty());
    }

    @Test void userLockOnBlockedCellDropped() {
        PlanDraft d = draft();
        d.userLocks.put(7, "scourroot");
        d.blocked.add(7);
        assertTrue(d.toRequest(unlocked(), new String[100], 30, 1).locks().isEmpty());
    }

    @Test void duplicateLockOnCellDropped() {
        PlanDraft d = draft();
        d.keepPlanted = true;
        d.userLocks.put(3, "scourroot");
        String[] now = new String[100];
        now[3] = "ashwreath";
        Solution.Request r = d.toRequest(unlocked(), now, 30, 1);
        assertEquals(1, r.locks().stream().filter(l -> l.position() == 3).count());
    }

    @Test void keepPlantedAddsNowCrops() {
        PlanDraft d = draft();
        d.keepPlanted = true;
        String[] now = new String[100];
        now[40] = "wheat";
        assertEquals("wheat", lockAt(d.toRequest(unlocked(), now, 30, 1), 40).name());
        d.keepPlanted = false;
        assertNull(lockAt(d.toRequest(unlocked(), now, 30, 1), 40));
    }

    @Test void userLockWinsOverNow() {
        PlanDraft d = draft();
        d.keepPlanted = true;
        d.userLocks.put(3, "scourroot");
        String[] now = new String[100];
        now[3] = "ashwreath";
        assertEquals("scourroot", lockAt(d.toRequest(unlocked(), now, 30, 1), 3).name());
    }

    @Test void unknownNamesIgnored() {
        PlanDraft d = draft();
        d.keepPlanted = true;
        d.userLocks.put(1, "not_a_crop");
        String[] now = new String[100];
        now[2] = "also_not_a_crop";
        assertTrue(d.toRequest(unlocked(), now, 30, 1).locks().isEmpty());
    }

    @Test void requestCarriesTarget() {
        Solution.Request r = draft().toRequest(unlocked(), new String[100], 12, 2);
        assertEquals(List.of(new Solution.Target("coalroot", true, 0)), r.targets());
        assertEquals(12, r.timeLimitSeconds());
        assertEquals(2, r.threads());
    }

    @Test void versionRoundTrip() {
        PlanDraft d = draft();
        d.userLocks.put(3, "scourroot");
        d.blocked.add(9);
        PlanStore s = PlanStore.load(java.nio.file.Path.of("unused-" + System.nanoTime() + ".json"));
        SavedPlan p = s.create("x", 5, d.toVersion());
        PlanDraft back = PlanDraft.from(p);
        assertEquals(d.target, back.target);
        assertEquals(d.userLocks, back.userLocks);
        assertEquals(d.blocked, back.blocked);
        assertEquals(5, back.plot);
        assertEquals(p.id, back.savedPlanId);
    }

    @Test void freedCropIsNotKept() {
        PlanDraft d = new PlanDraft();
        d.target = new TargetSpec("coalroot", true, 0);
        String[] now = new String[100];
        now[11] = "wheat";
        d.freed.add(11);
        assertNull(lockAt(d.toRequest(unlocked(), now, 30, 1), 11));
    }
}
