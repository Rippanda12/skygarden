package dev.rippanda12.skygarden.plan;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlanStoreTest {
    @TempDir Path dir;

    private static PlanVersion version(String mutation, int spots) {
        return new PlanVersion(System.currentTimeMillis(), new TargetSpec(mutation, true, 0), false,
                List.of(new LockSpec("scourroot", 23)), List.of(45),
                new ResultSpec("OPTIMAL", spots, List.of(new PlacementSpec("scourroot", 23, 1, true)), List.of()));
    }

    @Test void roundTrip() throws Exception {
        Path f = dir.resolve("p.json");
        PlanStore s = PlanStore.load(f);
        s.create("Coalroot max", 5, version("coalroot", 12));
        s.save();
        PlanStore r = PlanStore.load(f);
        assertEquals(1, r.plans().size());
        SavedPlan p = r.plans().get(0);
        assertEquals("Coalroot max", p.name);
        assertEquals(5, p.greenhousePlot);
        assertEquals(1, p.versions.size());
        assertEquals(12, p.latest().result().spots());
        assertEquals(23, p.latest().userLocks().get(0).cell());
    }

    @Test void addVersionKeepsHistory() {
        PlanStore s = PlanStore.load(dir.resolve("p.json"));
        SavedPlan p = s.create("a", 5, version("coalroot", 1));
        s.addVersion(p.id, version("coalroot", 2));
        assertEquals(2, p.versions.size());
        assertEquals(2, p.latest().result().spots());
    }

    @Test void commitReplacesActive() {
        PlanStore s = PlanStore.load(dir.resolve("p.json"));
        SavedPlan a = s.create("a", 5, version("coalroot", 1));
        SavedPlan b = s.create("b", 5, version("coalroot", 1));
        s.commit(a.id);
        s.commit(b.id);
        assertEquals(b.id, s.active(5).orElseThrow().id);
    }

    @Test void deleteClearsActive() {
        PlanStore s = PlanStore.load(dir.resolve("p.json"));
        SavedPlan a = s.create("a", 5, version("coalroot", 1));
        s.commit(a.id);
        s.delete(a.id);
        assertTrue(s.active(5).isEmpty());
        assertTrue(s.plans().isEmpty());
    }

    @Test void restoreAppendsCopy() {
        PlanStore s = PlanStore.load(dir.resolve("p.json"));
        SavedPlan p = s.create("a", 5, version("coalroot", 1));
        s.addVersion(p.id, version("chocoberry", 2));
        s.restore(p.id, 0);
        assertEquals(3, p.versions.size());
        assertEquals("coalroot", p.latest().target().mutation());
    }

    @Test void missingFileIsEmpty() {
        assertTrue(PlanStore.load(dir.resolve("nope.json")).plans().isEmpty());
    }

    @Test void corruptFileIsEmpty() throws Exception {
        Path f = dir.resolve("p.json");
        Files.writeString(f, "{not json");
        assertTrue(PlanStore.load(f).plans().isEmpty());
    }

    @Test void saveIsAtomic() throws Exception {
        Path f = dir.resolve("p.json");
        PlanStore s = PlanStore.load(f);
        s.create("a", 5, version("coalroot", 1));
        s.save();
        try (var files = Files.list(dir)) {
            assertTrue(files.noneMatch(x -> x.toString().endsWith(".tmp")));
        }
        assertTrue(Files.exists(f));
    }

    @Test void fileForIsPerProfile() {
        assertEquals(dir.resolve("skygarden/plans/abc.json"), PlanStore.fileFor(dir, "abc"));
    }
}
