// SPDX-License-Identifier: AGPL-3.0-only
// Port of SkyShards-Solver (engine.py solve_generic, solver/constraints.py, solver/helpers.py)
// without the effects model and unique-crops mode, which are off by default there.
package dev.rippanda12.skygarden.solver;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.CpSolverSolutionCallback;
import com.google.ortools.sat.DecisionStrategyProto;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.IntVar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** CP-SAT greenhouse layout solver. */
public final class GreenhouseSolver {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("skygarden");
    private static boolean nativesLoaded;

    private GreenhouseSolver() {}

    public static synchronized void loadNatives() {
        if (nativesLoaded) return;
        try {
            Loader.loadNativeLibraries();
        } catch (Throwable t) {
            // Inside Minecraft the OR-Tools jar is nested in ours and its natives directory may not
            // be listable through the mod class loader; unpack them ourselves instead.
            extractAndLoad();
        }
        nativesLoaded = true;
    }

    private static void extractAndLoad() {
        String os = System.getProperty("os.name").toLowerCase();
        String arch = System.getProperty("os.arch").toLowerCase();
        String platform = (os.contains("mac") ? "darwin" : os.contains("win") ? "win32" : "linux") + "-"
                + (arch.contains("aarch64") || arch.contains("arm64") ? "aarch64" : "x86-64");
        String jni = System.mapLibraryName("jniortools");
        var url = GreenhouseSolver.class.getClassLoader().getResource("ortools-" + platform + "/" + jni);
        if (url == null) throw new IllegalStateException("OR-Tools natives for " + platform + " are not bundled in this build");
        try {
            java.nio.file.Path out = java.nio.file.Files.createTempDirectory("skygarden-ortools");
            java.net.URI uri = url.toURI();
            java.nio.file.FileSystem fs = null;
            java.nio.file.Path src;
            if ("jar".equals(uri.getScheme())) {
                try {
                    fs = java.nio.file.FileSystems.newFileSystem(uri, java.util.Map.of());
                } catch (java.nio.file.FileSystemAlreadyExistsException e) {
                    fs = java.nio.file.FileSystems.getFileSystem(uri);
                }
                src = fs.provider().getPath(uri).getParent();
            } else {
                src = java.nio.file.Path.of(uri).getParent();
            }
            try (var files = java.nio.file.Files.list(src)) {
                for (java.nio.file.Path f : files.toList())
                    java.nio.file.Files.copy(f, out.resolve(f.getFileName().toString()));
            }
            System.load(out.resolve(jni).toAbsolutePath().toString());
        } catch (Exception e) {
            throw new IllegalStateException("Could not load OR-Tools natives", e);
        }
    }

    /** A plant type the solver may place: a base crop or a mutation used as an ingredient. */
    private record PlantDef(String name, int size, int priority) {}

    public static Solution.Result solve(Solution.Request req) {
        return solve(req, new java.util.concurrent.atomic.AtomicBoolean());
    }

    /**
     * Solves; setting cancel stops the search early. A cancelled solve returns status "CANCELLED"
     * with the best layout found so far, or no layout if none was found yet.
     */
    public static Solution.Result solve(Solution.Request req, java.util.concurrent.atomic.AtomicBoolean cancel) {
        return solve(req, cancel, p -> { });
    }

    /** As solve(req, cancel), reporting each improving layout to onProgress (on the solver's thread). */
    public static Solution.Result solve(Solution.Request req, java.util.concurrent.atomic.AtomicBoolean cancel,
                                        java.util.function.Consumer<Solution.Progress> onProgress) {
        loadNatives();
        long start = System.nanoTime();
        SolverData data = SolverData.get();

        // ---- prepare_problem / get_required_mutations_and_crops
        Map<String, Integer> priorities = new HashMap<>(data.defaultPriorities);
        if (req.priorities() != null)
            req.priorities().forEach((k, v) -> { if (v >= 0 && v <= 100) priorities.put(k, v); });

        List<SolverData.Mutation> muts = new ArrayList<>();
        for (Solution.Target t : req.targets()) {
            SolverData.Mutation m = data.mutations.get(t.mutation());
            if (m == null) throw new IllegalArgumentException("Unknown mutation '" + t.mutation() + "' in targets");
            if (!muts.contains(m)) muts.add(m);
        }
        // Keep data.json order, as the Python does.
        muts.sort(Comparator.comparingInt(m -> new ArrayList<>(data.mutations.keySet()).indexOf(m.name())));

        Set<String> requiredCrops = new LinkedHashSet<>();
        Set<String> mutsAsCrops = new java.util.TreeSet<>();
        for (SolverData.Mutation m : muts)
            for (SolverData.Req r : m.requirements())
                (data.crops.containsKey(r.crop()) ? requiredCrops : mutsAsCrops).add(r.crop());
        List<PlantDef> plants = new ArrayList<>();
        for (SolverData.Crop c : data.crops.values())
            if (requiredCrops.contains(c.name())) plants.add(new PlantDef(c.name(), c.size(), priorities.getOrDefault(c.name(), 0)));
        for (String name : mutsAsCrops)
            plants.add(new PlantDef(name, data.mutations.get(name).size(), priorities.getOrDefault(name, 0)));
        UniqueCrops.Plan unique = UniqueCrops.plan(req.uniqueCrops(),
                req.locks() == null ? List.of() : req.locks(), req.cells().size());
        for (String n : unique.candidates()) {
            if (plants.stream().anyMatch(p -> p.name().equals(n))) continue;
            plants.add(new PlantDef(n, data.crops.get(n).size(), priorities.getOrDefault(n, 0)));
        }
        Map<String, PlantDef> plantDefs = new LinkedHashMap<>();
        for (PlantDef p : plants) plantDefs.put(p.name(), p);

        List<String> maximize = new ArrayList<>();
        Map<String, Integer> fixedCounts = new LinkedHashMap<>();
        for (Solution.Target t : req.targets()) {
            if (t.maximize()) maximize.add(t.mutation());
            else if (t.count() > 0) fixedCounts.put(t.mutation(), t.count());
            else throw new IllegalArgumentException("Target for '" + t.mutation() + "' must have count or maximize");
        }
        boolean hasMaximize = !maximize.isEmpty();

        List<Integer> cells = new ArrayList<>(req.cells());
        Set<Integer> cellSet = new LinkedHashSet<>(cells);

        // ---- locks
        List<Solution.Placement> locks = req.locks() == null ? List.of() : req.locks();
        Set<Integer> lockedCells = new HashSet<>();
        Map<String, List<Integer>> lockedPos = new HashMap<>();
        for (Solution.Placement l : locks) {
            if (data.sizeOf(l.name()) != l.size())
                throw new IllegalArgumentException("Lock '" + l.name() + "' has wrong size " + l.size());
            for (int c : Grid.cropCells(l.position(), l.size())) {
                if (c < 0 || !cellSet.contains(c)) throw new IllegalArgumentException("Lock '" + l.name() + "' is off the grid");
                if (!lockedCells.add(c)) throw new IllegalArgumentException("Locks overlap at cell " + c);
            }
            lockedPos.computeIfAbsent(l.name(), k -> new ArrayList<>()).add(l.position());
        }

        // ---- compute_crop_and_mutation_positions
        Map<String, List<Integer>> cropValid = new LinkedHashMap<>();
        Map<String, Map<Integer, Set<Integer>>> cropOcc = new LinkedHashMap<>();
        for (PlantDef p : plants) {
            List<Integer> valid = new ArrayList<>();
            for (int pos : Grid.validPlacements(cells, p.size()))
                if (disjoint(Grid.cropCells(pos, p.size()), lockedCells)) valid.add(pos);
            cropValid.put(p.name(), valid);
            Map<Integer, Set<Integer>> occ = new LinkedHashMap<>();
            for (int pos : valid) occ.put(pos, new LinkedHashSet<>(Grid.cropCells(pos, p.size())));
            for (int lp : lockedPos.getOrDefault(p.name(), List.of()))
                occ.put(lp, new LinkedHashSet<>(Grid.cropCells(lp, p.size())));
            cropOcc.put(p.name(), occ);
        }
        Map<String, Set<Integer>> coverable = new HashMap<>();
        cropOcc.forEach((n, occ) -> {
            Set<Integer> s = new HashSet<>();
            occ.values().forEach(s::addAll);
            coverable.put(n, s);
        });

        Map<String, List<Integer>> mutFeasible = new LinkedHashMap<>();
        Map<String, Set<Integer>> mutAllAdj = new HashMap<>();
        for (SolverData.Mutation m : muts) {
            Map<String, Integer> reqByCrop = new HashMap<>();
            Set<Integer> allReqCoverable = new HashSet<>();
            for (SolverData.Req r : m.requirements()) {
                reqByCrop.merge(r.crop(), r.count(), Math::max);
                allReqCoverable.addAll(coverable.getOrDefault(r.crop(), Set.of()));
            }
            int totalRequired = reqByCrop.values().stream().mapToInt(Integer::intValue).sum();
            List<Integer> feasible = new ArrayList<>();
            Set<Integer> adjAll = new HashSet<>();
            for (int pos : Grid.validPlacements(cells, m.size())) {
                if (!disjoint(Grid.cropCells(pos, m.size()), lockedCells)) continue;
                Set<Integer> adj = Grid.adjacent(pos, m.size(), cellSet);
                if (!m.requiresZeroAdjacent()) {
                    boolean ok = true;
                    for (SolverData.Req r : m.requirements()) {
                        Set<Integer> cov = coverable.get(r.crop());
                        if (cov == null || cov.isEmpty() || intersect(adj, cov) < r.count()) { ok = false; break; }
                    }
                    if (!ok || intersect(adj, allReqCoverable) < totalRequired) continue;
                }
                feasible.add(pos);
                adjAll.addAll(adj);
            }
            mutFeasible.put(m.name(), feasible);
            mutAllAdj.put(m.name(), adjAll);
        }

        CpModel model = new CpModel();

        // ---- create_decision_variables
        Map<String, Map<Integer, BoolVar>> cropVars = new LinkedHashMap<>();
        for (PlantDef p : plants) {
            Set<Integer> relevant = new HashSet<>();
            for (SolverData.Mutation m : muts)
                for (SolverData.Req r : m.requirements())
                    if (r.crop().equals(p.name())) relevant.addAll(mutAllAdj.getOrDefault(m.name(), Set.of()));
            Map<Integer, BoolVar> vars = new LinkedHashMap<>();
            for (int pos : cropValid.get(p.name()))
                if (!disjoint(cropOcc.get(p.name()).get(pos), relevant))
                    vars.put(pos, model.newBoolVar(p.name() + "_" + pos));
            cropVars.put(p.name(), vars);
        }
        UniqueCrops.addFillerPositions(model, unique, cropVars, cropValid);
        if (!UniqueCrops.addConstraint(model, unique, cropVars))
            return new Solution.Result("TOO_FEW_CELLS", List.of(), List.of(), 0, 0, Map.of(), seconds(start));
        Map<String, Map<Integer, BoolVar>> mutVars = new LinkedHashMap<>();
        for (SolverData.Mutation m : muts) {
            Map<Integer, BoolVar> vars = new LinkedHashMap<>();
            for (int pos : mutFeasible.get(m.name())) vars.put(pos, model.newBoolVar(m.name() + "_" + pos));
            mutVars.put(m.name(), vars);
        }

        // ---- create_multiplicity_chains
        Map<String, Map<Integer, List<BoolVar>>> chains = new HashMap<>();
        for (SolverData.Mutation m : muts) {
            if (m.requiresZeroAdjacent() || m.spawnWeight() <= 0) continue;
            Map<Integer, List<BoolVar>> perPos = new LinkedHashMap<>();
            for (var e : mutVars.get(m.name()).entrySet()) {
                int ring = Grid.adjacent(e.getKey(), m.size(), cellSet).size();
                int kMax = Spawn.solverMultiplicityCap(m, ring);
                if (kMax <= 1) continue;
                List<BoolVar> chain = new ArrayList<>();
                chain.add(e.getValue());
                for (int j = 2; j <= kMax; j++) chain.add(model.newBoolVar(m.name() + "_" + e.getKey() + "_k" + j));
                for (int i = 1; i < chain.size(); i++) model.addLessOrEqual(chain.get(i), chain.get(i - 1));
                perPos.put(e.getKey(), chain);
            }
            if (!perPos.isEmpty()) chains.put(m.name(), perPos);
        }

        // ---- cell usage: at most one plant per (unlocked) cell
        Map<Integer, List<BoolVar>> cellUsage = new LinkedHashMap<>();
        for (int c : cells) if (!lockedCells.contains(c)) cellUsage.put(c, new ArrayList<>());
        cropVars.forEach((n, vars) -> vars.forEach((pos, v) -> {
            for (int c : cropOcc.get(n).get(pos)) if (cellUsage.containsKey(c)) cellUsage.get(c).add(v);
        }));
        for (SolverData.Mutation m : muts)
            mutVars.get(m.name()).forEach((pos, v) -> {
                for (int c : Grid.cropCells(pos, m.size())) if (cellUsage.containsKey(c)) cellUsage.get(c).add(v);
            });
        cellUsage.values().forEach(vs -> { if (vs.size() > 1) model.addAtMostOne(vs.toArray(new Literal[0])); });

        // ---- add_mutation_eligibility_constraints
        Map<String, Map<Integer, List<Integer>>> cropCellIndex = new HashMap<>();
        cropVars.forEach((n, vars) -> {
            Map<Integer, List<Integer>> idx = new HashMap<>();
            for (int pos : vars.keySet())
                for (int c : cropOcc.get(n).get(pos)) idx.computeIfAbsent(c, k -> new ArrayList<>()).add(pos);
            cropCellIndex.put(n, idx);
        });
        for (SolverData.Mutation m : muts) {
            Map<Integer, List<BoolVar>> mChains = chains.getOrDefault(m.name(), Map.of());
            for (var e : mutVars.get(m.name()).entrySet()) {
                int pos = e.getKey();
                BoolVar ev = e.getValue();
                Set<Integer> adj = Grid.adjacent(pos, m.size(), cellSet);
                List<BoolVar> chain = mChains.get(pos);
                SolverData.Req scaling = chain != null ? Spawn.scalingRequirement(m) : null;

                if (m.requiresZeroAdjacent()) {
                    cropVars.forEach((n, vars) -> {
                        Set<Integer> near = new HashSet<>();
                        for (int c : adj) near.addAll(cropCellIndex.get(n).getOrDefault(c, List.of()));
                        for (int cp : near) model.addAtMostOne(new Literal[]{ev, vars.get(cp)});
                    });
                    outer:
                    for (Solution.Placement l : locks)
                        for (int c : Grid.cropCells(l.position(), l.size()))
                            if (adj.contains(c)) { model.addEquality(ev, 0); break outer; }
                    continue;
                }

                for (SolverData.Req r : m.requirements()) {
                    int fixed = 0;
                    for (Solution.Placement l : locks)
                        if (l.name().equals(r.crop())) fixed += intersect(new HashSet<>(Grid.cropCells(l.position(), l.size())), adj);
                    Map<Integer, Integer> overlap = new TreeMap<>();
                    Map<Integer, List<Integer>> idx = cropCellIndex.getOrDefault(r.crop(), Map.of());
                    for (int c : new java.util.TreeSet<>(adj))
                        for (int cp : idx.getOrDefault(c, List.of())) overlap.merge(cp, 1, Integer::sum);
                    Map<Integer, BoolVar> cvs = cropVars.getOrDefault(r.crop(), Map.of());

                    if (chain != null && scaling != null && r.crop().equals(scaling.crop())) {
                        // sum(overlap) + fixed >= (count - 1) * chain[0] + sum(chain)
                        LinearExprBuilder lhs = LinearExpr.newBuilder();
                        overlap.forEach((cp, n) -> lhs.addTerm(cvs.get(cp), n));
                        lhs.add(fixed);
                        LinearExprBuilder rhs = LinearExpr.newBuilder();
                        rhs.addTerm(chain.get(0), r.count() - 1);
                        for (BoolVar b : chain) rhs.addTerm(b, 1);
                        model.addGreaterOrEqual(lhs, rhs);
                        continue;
                    }
                    if (fixed >= r.count()) continue;
                    if (overlap.isEmpty()) {
                        model.addEquality(ev, 0);
                    } else {
                        LinearExprBuilder lhs = LinearExpr.newBuilder();
                        overlap.forEach((cp, n) -> lhs.addTerm(cvs.get(cp), n));
                        model.addGreaterOrEqual(lhs, r.count() - fixed).onlyEnforceIf(ev);
                    }
                }
            }
        }

        // ---- create_cell_used_vars
        Map<Integer, BoolVar> cellUsed = new LinkedHashMap<>();
        for (int c : cells) {
            List<BoolVar> vs = cellUsage.get(c);
            if (vs == null || vs.isEmpty()) continue;
            if (vs.size() == 1) cellUsed.put(c, vs.get(0));
            else {
                BoolVar u = model.newBoolVar("used_" + c);
                model.addMaxEquality(u, vs.toArray(new BoolVar[0]));
                cellUsed.put(c, u);
            }
        }

        // ---- build_objective: fixed counts, then score >> priority >> cells
        for (var e : fixedCounts.entrySet())
            model.addEquality(LinearExpr.sum(mutVars.get(e.getKey()).values().toArray(new BoolVar[0])), e.getValue());

        List<BoolVar> scoreVars = new ArrayList<>();
        List<Long> scoreCoefs = new ArrayList<>();
        Map<String, SolverData.Mutation> mutDefs = new HashMap<>();
        for (SolverData.Mutation m : muts) mutDefs.put(m.name(), m);
        for (String name : hasMaximize ? maximize : List.<String>of()) {
            SolverData.Mutation m = mutDefs.get(name);
            for (var e : mutVars.get(name).entrySet()) {
                List<BoolVar> chain = chains.getOrDefault(name, Map.of()).getOrDefault(e.getKey(), List.of(e.getValue()));
                int[] rates = rates(m, chain.size());
                for (int i = 0; i < chain.size(); i++) if (rates[i] != 0) { scoreVars.add(chain.get(i)); scoreCoefs.add((long) rates[i]); }
            }
        }
        for (String name : fixedCounts.keySet()) {
            SolverData.Mutation m = mutDefs.get(name);
            for (List<BoolVar> chain : chains.getOrDefault(name, Map.of()).values()) {
                if (chain.size() <= 1) continue;
                int[] rates = rates(m, chain.size());
                for (int i = 1; i < chain.size(); i++) if (rates[i] != 0) { scoreVars.add(chain.get(i)); scoreCoefs.add((long) rates[i]); }
            }
        }
        long divisor = 0;
        for (long c : scoreCoefs) divisor = gcd(divisor, c);
        if (divisor == 0) divisor = 1;

        int numCells = cells.size();
        long lowMax = numCells;
        long priorityScale = lowMax + 1;
        int maxPriority = 0;
        LinearExprBuilder priorityExpr = LinearExpr.newBuilder();
        boolean hasPriority = false;
        for (PlantDef p : plants) {
            if (p.priority() <= 0) continue;
            for (BoolVar v : cropVars.get(p.name()).values()) { priorityExpr.addTerm(v, p.priority()); hasPriority = true; }
            maxPriority = Math.max(maxPriority, p.priority());
        }
        long priorityMax = hasPriority ? priorityScale * maxPriority * numCells : 0;
        long scoreScale = priorityMax + lowMax + 1;

        LinearExprBuilder obj = LinearExpr.newBuilder();
        // Among equally good layouts, fewest mutation plants you don't own yet (e.g. share 2 Thornshade
        // between two Chloronite instead of planting 4 when you only have 3). Ranks above crop priorities.
        List<IntVar> shortfalls = new ArrayList<>();
        if (req.owned() != null) {
            for (String name : mutsAsCrops) {
                Map<Integer, BoolVar> vars = cropVars.get(name);
                if (vars == null || vars.isEmpty()) continue;
                long have = Math.min(numCells, req.owned().getOrDefault(name, 0L));
                IntVar short_ = model.newIntVar(0, numCells, "short_" + name);
                model.addGreaterOrEqual(short_, LinearExpr.newBuilder()
                        .addSum(vars.values().toArray(new BoolVar[0])).add(-have).build());
                shortfalls.add(short_);
            }
        }
        // Order: score >> plants you lack >> crop priority >> cells.
        long shortScale = priorityMax + lowMax + 1;
        long K = shortfalls.isEmpty() ? 1 : numCells + 1;
        for (int i = 0; i < scoreVars.size(); i++) obj.addTerm(scoreVars.get(i), K * scoreScale * (scoreCoefs.get(i) / divisor));
        for (PlantDef p : plants) {
            if (p.priority() <= 0) continue;
            for (BoolVar v : cropVars.get(p.name()).values()) obj.addTerm(v, -priorityScale * p.priority());
        }
        for (BoolVar u : cellUsed.values()) obj.addTerm(u, -1);
        for (IntVar v : shortfalls) obj.addTerm(v, -shortScale);
        // Several "as many as possible" targets share the greenhouse: lift the smallest count first,
        // so it splits them (half/half) instead of filling it with whichever is easiest.
        if (maximize.size() > 1) {
            long scoreMax = 0;
            for (long c : scoreCoefs) scoreMax += Math.abs(c / divisor);
            long weight;
            try {
                weight = Math.addExact(Math.multiplyExact(scoreScale, scoreMax), scoreScale);
            } catch (ArithmeticException e) {
                weight = 0;
            }
            if (weight > 0 && weight < Long.MAX_VALUE / (numCells + 1) / K) {
                IntVar least = model.newIntVar(0, numCells, "least_target");
                for (String name : maximize)
                    model.addLessOrEqual(least, LinearExpr.sum(mutVars.get(name).values().toArray(new BoolVar[0])));
                obj.addTerm(least, K * weight);
            }
        }
        model.maximize(obj);

        // ---- add_decision_strategy: centre-out for pure fixed-count solves
        if (!hasMaximize && !cells.isEmpty()) {
            double cr = cells.stream().mapToInt(Grid::row).average().orElse(0);
            double cc = cells.stream().mapToInt(Grid::col).average().orElse(0);
            for (Map<Integer, BoolVar> vars : mutVars.values()) {
                if (vars.isEmpty()) continue;
                List<Integer> order = new ArrayList<>(vars.keySet());
                order.sort(Comparator.comparingDouble(p -> Math.abs(Grid.row(p) - cr) + Math.abs(Grid.col(p) - cc)));
                model.addDecisionStrategy(order.stream().map(vars::get).toArray(BoolVar[]::new),
                        DecisionStrategyProto.VariableSelectionStrategy.CHOOSE_FIRST,
                        DecisionStrategyProto.DomainReductionStrategy.SELECT_MAX_VALUE);
            }
        }

        // ---- solve (engine._make_solver)
        double budget = req.timeLimitSeconds() > 0 ? req.timeLimitSeconds()
                : defaultTimeLimit(numCells, fixedCounts.size() + maximize.size());
        CpSolver solver = new CpSolver();
        solver.getParameters().setMaxTimeInSeconds(budget);
        solver.getParameters().setNumWorkers(req.threads() > 0 ? req.threads() : 8);
        solver.getParameters().setLinearizationLevel(2);
        solver.getParameters().setRandomSeed(42);
        Thread watcher = Thread.ofVirtual().start(() -> {
            try {
                while (!cancel.get()) Thread.sleep(50);
                solver.stopSearch();
            } catch (InterruptedException ignored) {
                // solve finished first
            }
        });
        final long scaleForBound = scoreScale * divisor;
        CpSolverSolutionCallback callback = new CpSolverSolutionCallback() {
            int found;
            double best = Double.NEGATIVE_INFINITY, lastImproved;

            @Override
            public void onSolutionCallback() {
                found++;
                List<Solution.Placement> pl = new ArrayList<>();
                cropVars.forEach((n, vars) -> vars.forEach((pos, v) -> {
                    if (booleanValue(v)) pl.add(new Solution.Placement(n, pos, plantDefs.get(n).size()));
                }));
                for (Solution.Placement l : locks) pl.add(new Solution.Placement(l.name(), l.position(), l.size(), true));
                List<Solution.Placement> sl = new ArrayList<>();
                mutVars.forEach((n, vars) -> vars.forEach((pos, v) -> {
                    if (booleanValue(v)) sl.add(new Solution.Placement(n, pos, data.mutations.get(n).size()));
                }));
                Map<String, Double> r = Spawn.scoreLayout(cellSet, pl, sl, data);
                double sc = targetScore(r, maximize);
                double now = seconds(start);
                if (sc > best + 1e-9) { best = sc; lastImproved = now; }
                Set<Integer> used = new HashSet<>();
                for (Solution.Placement p : pl) used.addAll(Grid.cropCells(p.position(), p.size()));
                for (Solution.Placement p : sl) used.addAll(Grid.cropCells(p.position(), p.size()));
                double bound = scaleForBound > 0 ? bestObjectiveBound() / scaleForBound / Spawn.RATE_SCALE : sc;
                try {
                    onProgress.accept(new Solution.Progress(found, sc, Math.max(sc, bound), sl.size(), used.size(),
                            now, lastImproved, new Solution.Result("SEARCHING", pl, sl, used.size(), sc, r, now)));
                } catch (RuntimeException e) {
                    LOG.warn("Progress listener failed", e);
                }
            }
        };
        CpSolverStatus status;
        try {
            status = solver.solve(model, callback);
        } finally {
            watcher.interrupt();
        }
        boolean cancelled = cancel.get();
        if (status != CpSolverStatus.OPTIMAL && status != CpSolverStatus.FEASIBLE)
            return new Solution.Result(cancelled ? "CANCELLED"
                    : status == CpSolverStatus.INFEASIBLE && unique.needsModel() ? "TOO_MANY_UNIQUE" : status.name(), List.of(), List.of(), 0, 0, Map.of(), seconds(start));

        // ---- extract_results
        List<Solution.Placement> placements = new ArrayList<>();
        cropVars.forEach((n, vars) -> vars.forEach((pos, v) -> {
            if (solver.booleanValue(v)) placements.add(new Solution.Placement(n, pos, plantDefs.get(n).size()));
        }));
        for (Solution.Placement l : locks) placements.add(new Solution.Placement(l.name(), l.position(), l.size(), true));
        List<Solution.Placement> slots = new ArrayList<>();
        for (SolverData.Mutation m : muts)
            mutVars.get(m.name()).forEach((pos, v) -> {
                if (solver.booleanValue(v)) slots.add(new Solution.Placement(m.name(), pos, m.size()));
            });

        List<Solution.Placement> pruned = prune(cellSet, placements, slots, maximize, data, unique.target());
        if (unique.enabled()) pruned = relocateFillers(cellSet, pruned, slots, maximize, data);
        Set<Integer> used = new HashSet<>();
        for (Solution.Placement p : pruned) used.addAll(Grid.cropCells(p.position(), p.size()));
        for (Solution.Placement p : slots) used.addAll(Grid.cropCells(p.position(), p.size()));
        Map<String, Double> rates = Spawn.scoreLayout(cellSet, pruned, slots, data);
        double score = targetScore(rates, maximize);
        String label = cancelled && status != CpSolverStatus.OPTIMAL ? "CANCELLED" : status.name();
        return new Solution.Result(label, pruned, slots, used.size(), score, rates, seconds(start));
    }

    private static int[] rates(SolverData.Mutation m, int len) {
        if (m == null || m.spawnWeight() <= 0) {
            int[] r = new int[len];
            r[0] = Spawn.RATE_SCALE / 4; // ZERO_WEIGHT_SLOT_UNIT: zero-weight targets still count as a slot
            return r;
        }
        return Spawn.marginalRates(m, len);
    }

    /** solver.effects.prune_valueless_placements with no effect weights. */
    private static List<Solution.Placement> prune(Set<Integer> cellSet, List<Solution.Placement> placements,
                                                  List<Solution.Placement> slots, List<String> maximize, SolverData data,
                                                  int uniqueTarget) {
        List<Solution.Placement> current = new ArrayList<>(placements);
        Map<String, Double> r0 = Spawn.scoreLayout(cellSet, current, slots, data);
        double bestScore = targetScore(r0, maximize), bestRate = total(r0);
        boolean changed = true;
        while (changed) {
            changed = false;
            List<Solution.Placement> cands = new ArrayList<>(current.stream().filter(p -> !p.locked()).toList());
            cands.sort(Comparator.comparingInt(Solution.Placement::position));
            for (Solution.Placement p : cands) {
                List<Solution.Placement> trial = new ArrayList<>(current);
                trial.remove(p);
                if (!allEligible(cellSet, trial, slots, data)) continue;
                if (uniqueTarget > 0 && UniqueCrops.covered(trial).size() < uniqueTarget) continue;
                Map<String, Double> r = Spawn.scoreLayout(cellSet, trial, slots, data);
                double s = targetScore(r, maximize), t = total(r);
                if (s >= bestScore - 1e-9 && t >= bestRate - 1e-9) {
                    current = trial;
                    bestScore = s;
                    bestRate = t;
                    changed = true;
                }
            }
        }
        return current;
    }

    private static boolean allEligible(Set<Integer> cellSet, List<Solution.Placement> placements,
                                       List<Solution.Placement> slots, SolverData data) {
        Map<Integer, String> owner = new HashMap<>();
        for (Solution.Placement p : placements) for (int c : Grid.cropCells(p.position(), p.size())) owner.put(c, p.name());
        for (Solution.Placement s : slots) {
            Map<String, Integer> counts = new HashMap<>();
            for (int c : Grid.adjacent(s.position(), s.size(), cellSet)) {
                String o = owner.get(c);
                if (o != null) counts.merge(o, 1, Integer::sum);
            }
            if (Spawn.multiplicity(data.mutations.get(s.name()), counts) <= 0) return false;
        }
        return true;
    }

    /** UniqueCrops.relocate_fillers: move 1x1 unique fillers off mutation rings when that scores better. */
    private static List<Solution.Placement> relocateFillers(Set<Integer> cellSet, List<Solution.Placement> placements,
                                                            List<Solution.Placement> slots, List<String> maximize,
                                                            SolverData data) {
        Set<Integer> slotCells = new HashSet<>();
        for (Solution.Placement m : slots) slotCells.addAll(Grid.cropCells(m.position(), m.size()));
        Set<Integer> ring = new HashSet<>();
        for (Solution.Placement m : slots) ring.addAll(Grid.adjacent(m.position(), m.size(), cellSet));
        ring.removeAll(slotCells);
        List<Solution.Placement> current = new ArrayList<>(placements);
        Map<String, Double> r0 = Spawn.scoreLayout(cellSet, current, slots, data);
        double bestS = targetScore(r0, maximize), bestR = total(r0), eps = 1e-9;
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            List<Solution.Placement> movable = current.stream().filter(p -> !p.locked() && p.size() == 1
                    && UniqueCrops.groupOf(p.name()) != null && ring.contains(p.position())).toList();
            for (Solution.Placement p : movable) {
                Set<Integer> used = new HashSet<>(slotCells);
                for (Solution.Placement q : current) used.addAll(Grid.cropCells(q.position(), q.size()));
                List<Solution.Placement> bestMove = null;
                for (int cell : new java.util.TreeSet<>(cellSet)) {
                    if (used.contains(cell)) continue;
                    List<Solution.Placement> trial = new ArrayList<>(current);
                    trial.set(trial.indexOf(p), new Solution.Placement(p.name(), cell, 1));
                    if (!allEligible(cellSet, trial, slots, data)) continue;
                    Map<String, Double> r = Spawn.scoreLayout(cellSet, trial, slots, data);
                    double s = targetScore(r, maximize), t = total(r);
                    if ((s > bestS + eps && t >= bestR - eps) || (s >= bestS - eps && t > bestR + eps)) {
                        bestS = s; bestR = t; bestMove = trial;
                    }
                }
                if (bestMove != null) { current = bestMove; moved = true; }
            }
            if (!moved) break;
        }
        return current;
    }

    private static double targetScore(Map<String, Double> rates, List<String> maximize) {
        if (maximize.isEmpty()) return total(rates);
        double s = 0;
        for (String m : maximize) s += rates.getOrDefault(m, 0.0);
        return s;
    }

    private static double total(Map<String, Double> rates) {
        return rates.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    private static double defaultTimeLimit(int numCells, int numTargets) {
        double base = numCells <= 50 ? 30 : numCells <= 75 ? 45 : 60;
        if (numTargets > 1) base = Math.max(base, 90);
        return base;
    }

    private static boolean disjoint(Iterable<Integer> a, Set<Integer> b) {
        for (int x : a) if (b.contains(x)) return false;
        return true;
    }

    private static int intersect(Set<Integer> a, Set<Integer> b) {
        int n = 0;
        for (int x : a) if (b.contains(x)) n++;
        return n;
    }

    private static long gcd(long a, long b) {
        while (b != 0) { long t = a % b; a = b; b = t; }
        return Math.abs(a);
    }

    private static double seconds(long start) {
        return (System.nanoTime() - start) / 1e9;
    }
}
