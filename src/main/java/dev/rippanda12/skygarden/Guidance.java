package dev.rippanda12.skygarden;

import dev.rippanda12.skygarden.solver.SolverData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What is left to do for a plan on a greenhouse: soil to change, crops to clear, crops to plant. */
public final class Guidance {
    public enum Kind { SOIL, CLEAR, PLANT }

    /** item = SkyBlock id (CLEAR, PLANT) or ground name (SOIL); cells = r*10+c still to do. */
    public record Task(Kind kind, String item, int done, int total, List<Integer> cells) {
        public int left() { return total - done; }

        public boolean finished() { return done >= total; }
    }

    /** Sack ids where /gfs differs from the crop's SkyBlock id. */
    private static final java.util.Map<String, String> GFS_IDS = java.util.Map.of(
            "INK_SACK-3", "COCOA_BEANS", "MELON_SEEDS", "MELON_SLICE", "PUMPKIN_SEEDS", "PUMPKIN");
    /** Soils you can pull from sacks (SkyShards ground name to sack id). */
    private static final java.util.Map<String, String> GFS_SOIL = java.util.Map.of("sand", "SAND", "mycelium", "MYCELIUM");

    private Guidance() {}

    /** SkyShards ground ("farmland", "soul_sand"...) a SkyBlock crop or mutation needs, or null. */
    public static String ground(String skyblockId) {
        String n = Planner.toSolver(skyblockId);
        if (n == null) return null;
        SolverData d = SolverData.get();
        if (d.crops.containsKey(n)) return d.crops.get(n).ground();
        if (d.mutations.containsKey(n)) return d.mutations.get(n).ground();
        return null;
    }

    public static boolean soilOk(String soil, String ground) {
        return ground == null || soil != null && soil.startsWith(ground);
    }

    public static List<Task> tasks(Planner.Plan plan, GreenhouseScanner.Slot[][] g) {
        Map<String, int[]> plant = new LinkedHashMap<>(), clear = new LinkedHashMap<>(), soil = new LinkedHashMap<>();
        Map<String, List<Integer>> plantCells = new LinkedHashMap<>(), clearCells = new LinkedHashMap<>(), soilCells = new LinkedHashMap<>();
        for (int r = 0; r < g.length; r++) {
            for (int c = 0; c < g.length; c++) {
                var s = g[r][c];
                if (s.locked()) continue;
                int cell = r * 10 + c;
                String want = plan.plant()[r][c], spot = plan.slot()[r][c], have = s.crop();
                String ground = ground(spot != null ? spot : want);
                if ((spot != null || want != null) && ground != null) {
                    boolean ok = soilOk(s.soil(), ground);
                    int[] t = soil.computeIfAbsent(ground, k -> new int[2]);
                    t[1]++;
                    if (ok) t[0]++;
                    else soilCells.computeIfAbsent(ground, k -> new ArrayList<>()).add(cell);
                }
                if (spot != null) {
                    if (have != null && !have.equals(spot)) add(clear, clearCells, have, cell, false);
                } else if (want != null) {
                    if (have != null && !have.equals(want)) add(clear, clearCells, have, cell, false);
                    add(plant, plantCells, want, cell, want.equals(have));
                }
            }
        }
        List<Task> out = new ArrayList<>();
        soil.forEach((k, v) -> { if (v[0] < v[1]) out.add(new Task(Kind.SOIL, k, 0, v[1] - v[0], soilCells.get(k))); });
        clear.forEach((k, v) -> out.add(new Task(Kind.CLEAR, k, 0, v[1], clearCells.get(k))));
        plant.forEach((k, v) -> out.add(new Task(Kind.PLANT, k, v[0], v[1], plantCells.getOrDefault(k, List.of()))));
        return out;
    }

    private static void add(Map<String, int[]> m, Map<String, List<Integer>> cells, String k, int cell, boolean done) {
        int[] t = m.computeIfAbsent(k, x -> new int[2]);
        t[1]++;
        if (done) t[0]++;
        else cells.computeIfAbsent(k, x -> new ArrayList<>()).add(cell);
    }

    /** Id /gfs knows a SkyBlock crop id by. */
    public static String gfsId(String skyblockId) {
        return GFS_IDS.getOrDefault(skyblockId, skyblockId);
    }

    /** "/gfs" command (without slash) to fetch what is still missing for a plant task, or null. */
    public static String gfs(Task t) {
        if (t == null || t.finished()) return null;
        String id = switch (t.kind()) {
            case PLANT -> gfsId(t.item());
            case SOIL -> GFS_SOIL.get(t.item());
            default -> null;
        };
        if (id == null) return null;
        return t.kind() == Kind.PLANT ? gfsFor(t.item(), t.left()) : "gfs " + id + " " + t.left();
    }

    /** "/gfs" (no slash) for n of a SkyBlock crop; melon/pumpkin seeds come from slices/pumpkins. */
    public static String gfsFor(String skyblockId, int n) {
        if ("PUMPKIN_SEEDS".equals(skyblockId)) n = (n + 3) / 4;
        return "gfs " + gfsId(skyblockId) + " " + n;
    }

    /** What to craft after /gfs, or null. */
    public static String craftHint(String skyblockId) {
        return switch (skyblockId) {
            case "MELON_SEEDS" -> "craft the slices into seeds";
            case "PUMPKIN_SEEDS" -> "craft the pumpkins into seeds (1 → 4)";
            default -> null;
        };
    }

    public static String label(Task t) {
        String name = t.kind() == Kind.SOIL ? t.item().replace('_', ' ') : GreenhouseOverlay.displayName(t.item());
        return switch (t.kind()) {
            case SOIL -> "Change " + t.total() + " soil to " + name;
            case CLEAR -> "Clear " + t.total() + " " + name;
            case PLANT -> "Plant " + name + " " + t.done() + "/" + t.total();
        };
    }
}
