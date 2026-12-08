package dev.rippanda12.skygarden;

import dev.rippanda12.skygarden.plan.PlacementSpec;
import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.plan.ResultSpec;
import dev.rippanda12.skygarden.plan.TargetSpec;
import dev.rippanda12.skygarden.solver.Grid;
import dev.rippanda12.skygarden.solver.GreenhouseSolver;
import dev.rippanda12.skygarden.solver.Solution;
import dev.rippanda12.skygarden.solver.SolverData;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Runs the ported SkyShards solver for a {@link PlanDraft} on a background thread, and holds the
 * session draft (the plan being edited, kept until the game closes).
 */
public final class Planner {
    /** Our SkyBlock IDs to SkyShards names for vanilla crops; mutations are their lowercase ID. */
    private static final Map<String, String> TO_SOLVER = Map.ofEntries(
            Map.entry("SEEDS", "wheat"), Map.entry("CARROT", "carrot"), Map.entry("POTATO", "potato"),
            Map.entry("PUMPKIN_SEEDS", "pumpkin"), Map.entry("MELON_SEEDS", "melon"),
            Map.entry("INK_SACK-3", "cocoa_beans"), Map.entry("SUGAR_CANE", "sugar_cane"),
            Map.entry("CACTUS", "cactus"), Map.entry("NETHER_STALK", "nether_wart"),
            Map.entry("RED_MUSHROOM", "red_mushroom"), Map.entry("BROWN_MUSHROOM", "brown_mushroom"),
            Map.entry("MOONFLOWER", "moonflower"), Map.entry("DOUBLE_PLANT", "sunflower"),
            Map.entry("WILD_ROSE", "wild_rose"), Map.entry("FIRE", "fire"), Map.entry("DEAD_PLANT", "dead_plant"),
            Map.entry("FERMENTO", "fermento"));
    private static final Map<String, String> FROM_SOLVER = new HashMap<>();

    static {
        TO_SOLVER.forEach((k, v) -> FROM_SOLVER.put(v, k));
    }

    private static volatile PlanDraft session;
    private static volatile boolean running;

    private Planner() {}

    /** Unpacks OR-Tools in the background so the first solve doesn't wait ~10 s. */
    public static void preloadNatives() {
        Thread.ofVirtual().name("skygarden-ortools").start(() -> {
            try {
                GreenhouseSolver.loadNatives();
            } catch (Throwable t) {
                SkyGarden.LOGGER.warn("Could not preload OR-Tools", t);
            }
        });
    }

    private static volatile dev.rippanda12.skygarden.plan.PlanChain chain;

    /** The chain being edited, or null when the session draft is a single plan. */
    public static dev.rippanda12.skygarden.plan.PlanChain chain() {
        return chain;
    }

    public static void setChain(dev.rippanda12.skygarden.plan.PlanChain c) {
        chain = c;
        if (c != null) session = c.current();
    }

    /** Moves the chain to step i and makes it the session draft. */
    public static void chainStep(int i) {
        if (chain == null || i < 0 || i >= chain.steps.size()) return;
        chain.index = i;
        session = chain.current();
    }

    public static PlanDraft session() {
        return session;
    }

    public static void setSession(PlanDraft d) {
        if (chain != null && !chain.steps.contains(d)) chain = null;
        session = d;
    }

    public static boolean running() {
        return running;
    }

    public static String toSolver(String skyblockId) {
        if (skyblockId == null) return null;
        String v = TO_SOLVER.get(skyblockId);
        return v != null ? v : skyblockId.toLowerCase(Locale.ROOT);
    }

    public static String fromSolver(String name) {
        if (name == null) return null;
        String v = FROM_SOLVER.get(name);
        return v != null ? v : name.toUpperCase(Locale.ROOT);
    }

    /** Solver name for a user-typed mutation ("coalroot", "Do-not-eat-shroom"), or null. */
    public static String resolveMutation(String typed) {
        String key = Mutations.key(typed);
        for (String name : SolverData.get().mutations.keySet()) if (Mutations.key(name).equals(key)) return name;
        return null;
    }

    /** unlocked[cell] and now[cell] (SkyShards names) from a scan. */
    public static boolean[] unlocked(GreenhouseScanner.Slot[][] scan) {
        boolean[] out = new boolean[100];
        for (int r = 0; r < scan.length; r++)
            for (int c = 0; c < scan.length; c++) out[Grid.cell(r, c)] = !scan[r][c].locked();
        return out;
    }

    public static String[] now(GreenhouseScanner.Slot[][] scan) {
        String[] out = new String[100];
        for (int r = 0; r < scan.length; r++)
            for (int c = 0; c < scan.length; c++) out[Grid.cell(r, c)] = toSolver(scan[r][c].crop());
        return out;
    }

    /**
     * Solves the draft in the background. onDone runs on the render thread with the draft's result set
     * (also when cancelled with a partial layout). Returns the cancel handle, or null if a solve is running.
     */
    /** Live state of the running (or last) solve; null before the first layout is found. */
    private static volatile Solution.Progress progress;

    private static volatile long startedAt;

    /** Seconds since the current solve began. */
    public static int elapsed() {
        return (int) ((System.currentTimeMillis() - startedAt) / 1000);
    }

    public static Solution.Progress progress() {
        return progress;
    }

    public static AtomicBoolean solveDraft(PlanDraft d, boolean[] unlocked, String[] now, double seconds,
                                           Consumer<PlanDraft> onDone, Consumer<String> onError) {
        if (running) {
            onError.accept("A plan is already being calculated.");
            return null;
        }
        AtomicBoolean cancel = new AtomicBoolean();
        Solution.Request req;
        try {
            req = d.toRequest(unlocked, now, seconds, Math.max(1, Runtime.getRuntime().availableProcessors() - 2));
            Map<String, Long> owned = new java.util.HashMap<>();
            for (String m : dev.rippanda12.skygarden.solver.SolverData.get().mutations.keySet()) {
                long n = ItemCounts.have(m);
                if (n > 0) owned.put(m, n);
            }
            req = req.withOwned(owned);
        } catch (RuntimeException e) {
            onError.accept("Can't plan: " + e.getMessage());
            return null;
        }
        running = true;
        progress = null;
        startedAt = System.currentTimeMillis();
        final Solution.Request request = req;
        CompletableFuture.supplyAsync(() -> GreenhouseSolver.solve(request, cancel, p -> {
            progress = p;
            Minecraft.getInstance().execute(() -> { if (running) d.result = PlanDraft.toResult(p.best()); });
        })).whenComplete((res, err) ->
                Minecraft.getInstance().execute(() -> {
                    running = false;
                    if (err != null) {
                        SkyGarden.LOGGER.error("Greenhouse solve failed", err);
                        onError.accept("Planning failed: " + (err.getCause() != null ? err.getCause() : err));
                        return;
                    }
                    if (res.mutations().isEmpty()) {
                        onError.accept("No layout found (" + res.status() + ").");
                        return;
                    }
                    d.result = PlanDraft.toResult(res);
                    onDone.accept(d);
                }));
        return cancel;
    }

    /** /skygarden plan: plans into the session draft and shows it on the overlay. */
    public static void start(int plot, GreenhouseScanner.Slot[][] scan, String mutation, int count,
                             boolean keepPlanted, double seconds, Consumer<String> report) {
        PlanDraft d = new PlanDraft();
        d.plot = plot;
        d.target = new TargetSpec(mutation, count <= 0, Math.max(count, 0));
        d.keepPlanted = keepPlanted;
        report.accept("Planning " + mutation + (count > 0 ? " x" + count : " (max)") + "...");
        solveDraft(d, unlocked(scan), now(scan), seconds, done -> {
            session = done;
            ResultSpec r = done.result;
            report.accept(String.format("Plan ready: %d %s spots (%s). Overlay shows what to plant.", r.spots(),
                    GreenhouseOverlay.displayName(fromSolver(mutation)),
                    r.status().equals("OPTIMAL") ? "best possible" : "best found"));
        }, report);
    }

    /** What the overlay shows for a greenhouse: plant[r][c] and slot[r][c] as SkyBlock ids. */
    public record Plan(int plot, String[][] plant, String[][] slot) {}

    /** The plan to show on a greenhouse: the session draft if it is for that plot. */
    public static Plan current() {
        PlanDraft d = session;
        return d == null || d.result == null ? null : toPlan(d.plot, d.result);
    }

    /** What the overlay shows for a greenhouse: the open draft if it is for this plot, else the committed plan. */
    public static Plan forPlot(int plot) {
        Plan draft = current();
        if (draft != null && draft.plot() == plot) return draft;
        return PlanStores.current().flatMap(st -> st.active(plot))
                .map(sp -> sp.latest().result() == null ? null : toPlan(plot, sp.latest().result()))
                .orElse(null);
    }

    public static Plan toPlan(int plot, ResultSpec r) {
        String[][] plant = new String[10][10], slot = new String[10][10];
        for (PlacementSpec p : r.placements())
            for (int cell : Grid.cropCells(p.cell(), p.size()))
                if (cell >= 0) plant[Grid.row(cell)][Grid.col(cell)] = fromSolver(p.name());
        for (PlacementSpec p : r.mutations())
            for (int cell : Grid.cropCells(p.cell(), p.size()))
                if (cell >= 0) slot[Grid.row(cell)][Grid.col(cell)] = fromSolver(p.name());
        return new Plan(plot, plant, slot);
    }

    public static void clear() {
        session = null;
    }
}
