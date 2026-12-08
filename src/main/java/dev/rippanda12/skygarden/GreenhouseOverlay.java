package dev.rippanda12.skygarden;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Floating labels over every greenhouse slot: "r3 c5", what is planted there, and for empty
 * slots which mutations could spread into it. Rescanned twice a second, drawn every frame.
 */
public final class GreenhouseOverlay {
    private static final int LABEL = 0xFFAAAAAA;
    private static final int LOCKED = 0xFF555555;
    private static final int CROP = 0xFFFFFFFF;
    private static final int MUTATION = 0xFF55FFFF;
    /** A planted mutation whose neighbours meet its recipe (it could have formed here). */
    private static final int MUTATION_FORMED = 0xFFFF55FF;
    private static final int POSSIBLE = 0xFF55FF55;
    private static final int POSSIBLE_WRONG_SOIL = 0xFFFFAA00;
    private static final int UNKNOWN = 0xFFFF5555;
    private static final int RESCAN_TICKS = 5;
    private static final Map<String, String> VANILLA_NAMES = Map.ofEntries(
            Map.entry("SEEDS", "Wheat"), Map.entry("CARROT", "Carrot"), Map.entry("POTATO", "Potato"),
            Map.entry("NETHER_STALK", "Nether Wart"), Map.entry("FIRE", "Fire"), Map.entry("SUGAR_CANE", "Sugar Cane"),
            Map.entry("CACTUS", "Cactus"), Map.entry("RED_MUSHROOM", "Red Mushroom"),
            Map.entry("BROWN_MUSHROOM", "Brown Mushroom"), Map.entry("PUMPKIN_SEEDS", "Pumpkin"),
            Map.entry("MELON_SEEDS", "Melon"), Map.entry("INK_SACK-3", "Cocoa"), Map.entry("DOUBLE_PLANT", "Sunflower"),
            Map.entry("MOONFLOWER", "Moonflower"), Map.entry("WILD_ROSE", "Wild Rose"), Map.entry("FERMENTO", "Fermento"),
            Map.entry("DEAD_PLANT", "Dead Plant"));

    private static boolean enabled;
    private static int ticks;
    private static final Map<Integer, GreenhouseScanner.Slot[][]> scans = new HashMap<>();
    private static final Map<Integer, Planner.Plan> plans = new HashMap<>();

    private GreenhouseOverlay() {}

    public static boolean enabled() {
        return enabled;
    }

    public static boolean toggle() {
        enabled = !enabled;
        scans.clear();
        return enabled;
    }

    public static String displayName(String id) {
        if (id == null) return "";
        Mutations.Mutation m = Mutations.get(id);
        return m != null ? m.name() : VANILLA_NAMES.getOrDefault(id, id);
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!enabled || mc.level == null || ++ticks % RESCAN_TICKS != 0) return;
            scans.clear();
            plans.clear();
            GhostBlocks.set(List.of());
            if (!GardenState.inOwnGarden()) return;
            for (int plot : GardenState.get().greenhousePlots) {
                var g = GreenhouseScanner.cached(mc.level, plot);
                if (g == null) continue;
                scans.put(plot, g);
                Planner.Plan p = Planner.forPlot(plot);
                if (p != null) plans.put(plot, p);
            }
            GhostBlocks.set(ghosts());
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            if (enabled) GhostBlocks.render(ctx);
        });

        LevelRenderEvents.BEFORE_GIZMOS.register(ctx -> {
            if (!enabled || scans.isEmpty()) return;
            try (var ignored = Minecraft.getInstance().levelRenderer.collectPerFrameRenderThreadGizmos()) {
                scans.forEach(GreenhouseOverlay::draw);
            }
        });
    }

    /** Crops the plan still wants planted, as see-through models. */
    private static List<GhostBlocks.Ghost> ghosts() {
        List<GhostBlocks.Ghost> out = new java.util.ArrayList<>();
        int y = GardenPlots.GREENHOUSE_SOIL_Y;
        plans.forEach((plot, plan) -> {
            GreenhouseScanner.Slot[][] g = scans.get(plot);
            if (g == null) return;
            for (int r = 0; r < g.length; r++)
                for (int c = 0; c < g.length; c++) {
                    String want = plan.plant()[r][c];
                    if (g[r][c].locked() || plan.slot()[r][c] != null || g[r][c].crop() != null || !GhostBlocks.has(want)) continue;
                    out.add(GhostBlocks.of(new BlockPos(GardenPlots.greenhouseX(plot, c), y + 1, GardenPlots.greenhouseZ(plot, r)), want));
                }
        });
        return out;
    }

    /** True when the slot labels cover this block, so ToolOverlay adds to them instead. */
    public static boolean labels(BlockPos hit) {
        if (!enabled || scans.isEmpty()) return false;
        int y = GardenPlots.GREENHOUSE_SOIL_Y, n = GardenPlots.GREENHOUSE_SIZE;
        if (hit.getY() < y || hit.getY() > y + 2) return false;
        for (int plot : scans.keySet()) {
            int c = hit.getX() - GardenPlots.greenhouseX(plot, 0), r = hit.getZ() - GardenPlots.greenhouseZ(plot, 0);
            if (r >= 0 && r < n && c >= 0 && c < n) return true;
        }
        return false;
    }

    /** Cell under the crosshair as {plot, row, col}, or null. */
    private static int[] focused() {
        Minecraft mc = Minecraft.getInstance();
        BlockPos hit = switch (mc.hitResult) {
            case net.minecraft.world.phys.BlockHitResult b when b.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK -> b.getBlockPos();
            case net.minecraft.world.phys.EntityHitResult e -> e.getEntity().blockPosition();
            case null, default -> null;
        };
        if (hit == null) return null;
        int y = GardenPlots.GREENHOUSE_SOIL_Y, n = GardenPlots.GREENHOUSE_SIZE;
        if (hit.getY() < y || hit.getY() > y + 2) return null;
        for (int plot : scans.keySet()) {
            int c = hit.getX() - GardenPlots.greenhouseX(plot, 0), r = hit.getZ() - GardenPlots.greenhouseZ(plot, 0);
            if (r >= 0 && r < n && c >= 0 && c < n) return new int[]{plot, r, c};
        }
        return null;
    }

    /**
     * Boxes everywhere (colour = what to do), words only on the slot you look at. Labels on all
     * 100 slots at once overlapped into an unreadable wall, so the crosshair picks one.
     */
    private static void draw(int plot, GreenhouseScanner.Slot[][] g) {
        int n = g.length, y = GardenPlots.GREENHOUSE_SOIL_Y;
        Planner.Plan plan = plans.get(plot);
        int[] f = focused();
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                GreenhouseScanner.Slot s = g[r][c];
                BlockPos pos = new BlockPos(GardenPlots.greenhouseX(plot, c), y + 1, GardenPlots.greenhouseZ(plot, r));
                boolean focus = f != null && f[0] == plot && f[1] == r && f[2] == c;
                if (focus) Gizmos.cuboid(new AABB(pos).inflate(0.02), GizmoStyle.stroke(0xFFFFFFFF, 2f));
                if (s.locked()) {
                    if (focus) text("Locked slot", pos, 0, LOCKED);
                    continue;
                }
                List<String> lines = new java.util.ArrayList<>();
                List<Integer> colors = new java.util.ArrayList<>();
                if (plan != null) planned(plan, s, r, c, pos, lines, colors);
                else live(g, s, r, c, pos, lines, colors);
                if (!focus) continue;
                // Bottom line first: billboard lines stack upwards.
                int line = 0;
                for (int i = lines.size() - 1; i >= 0; i--) text(lines.get(i), pos, line++, colors.get(i));
                if (SkyGarden.debug) text("row " + (r + 1) + ", col " + (c + 1), pos, line, LABEL);
            }
        }
    }

    /** No plan: tint slots where a mutation could spread, describe the focused one. */
    private static void live(GreenhouseScanner.Slot[][] g, GreenhouseScanner.Slot s, int r, int c, BlockPos pos,
                             List<String> lines, List<Integer> colors) {
        if (s.crop() != null) {
            int color = Mutations.get(s.crop()) == null ? CROP
                    : MutationRules.satisfiedAt(g, r, c) ? MUTATION_FORMED : MUTATION;
            add(lines, colors, displayName(s.crop()) + (s.stage() >= 0 ? " (stage " + s.stage() + ")" : ""), color);
            return;
        }
        if (s.source() != null) {
            add(lines, colors, "? " + s.source(), UNKNOWN);
            return;
        }
        List<MutationRules.Possible> possible = MutationRules.possibleAt(g, r, c);
        if (possible.isEmpty()) {
            add(lines, colors, "Empty", IDLE);
            return;
        }
        top(pos, 0x3055FF55);
        for (MutationRules.Possible p : possible)
            add(lines, colors, "Can grow " + p.mutation().name() + (p.soilOk() ? "" : " (needs " + p.mutation().surface() + ")"),
                    p.soilOk() ? POSSIBLE : POSSIBLE_WRONG_SOIL);
    }

    private static final int OK = 0xFF55FF55;
    private static final int TODO = 0xFFFFFF55;
    private static final int WRONG = 0xFFFF5555;
    private static final int IDLE = 0xFF777777;
    private static final int SOIL = 0xFFFF9900;

    /**
     * One slot in plan mode. Same colours as the planner grid: yellow = plant, purple = leave
     * empty for a mutation, red = clear, orange top = change soil, green top = done.
     */
    private static void planned(Planner.Plan plan, GreenhouseScanner.Slot s, int r, int c, BlockPos pos,
                                List<String> lines, List<Integer> colors) {
        String want = plan.plant()[r][c], spawn = plan.slot()[r][c], have = s.crop();
        String ground = Guidance.ground(spawn != null ? spawn : want);
        boolean soilOk = ground == null || Guidance.soilOk(s.soil(), ground);
        boolean done;
        if (spawn != null) {
            String target = displayName(spawn);
            done = spawn.equals(have);
            if (done) add(lines, colors, "✔ " + target + " grew", MUTATION_FORMED);
            else if (have == null) {
                add(lines, colors, "Leave empty", MUTATION_FORMED);
                add(lines, colors, target + " will grow here", 0xFFCC99FF);
                frame(pos, 0xE0AA55FF);
            } else {
                add(lines, colors, "Break " + displayName(have), WRONG);
                add(lines, colors, "(" + target + " grows here)", 0xFFCC99FF);
                box(pos, 0.1, 0.9, 0xC0FF4444, 0x30FF4444);
            }
        } else if (want != null) {
            done = want.equals(have);
            if (done) add(lines, colors, "✔ " + displayName(want), OK);
            else if (have == null) {
                add(lines, colors, "Plant " + displayName(want), TODO);
                if (GhostBlocks.has(want)) top(pos, 0x40FFFF55);
                else box(pos, 0.25, 0.6, 0xC0FFFF55, 0x30FFFF55);
            } else {
                add(lines, colors, "Break " + displayName(have), WRONG);
                add(lines, colors, "then plant " + displayName(want), TODO);
                box(pos, 0.1, 0.9, 0xC0FF4444, 0x30FF4444);
            }
        } else {
            done = true;
            if (have != null) add(lines, colors, displayName(have) + " (not in plan)", IDLE);
            else add(lines, colors, "Not used", IDLE);
        }
        if (!soilOk) {
            add(lines, colors, "Soil: " + pretty(s.soil()) + " → " + pretty(ground), SOIL);
            top(pos, 0x80FF9900);
        } else if (done && (want != null || spawn != null)) top(pos, 0x3055FF55);
    }

    private static String pretty(String id) {
        return id == null ? "?" : id.replace('_', ' ');
    }

    private static void add(List<String> lines, List<Integer> colors, String s, int color) {
        lines.add(s);
        colors.add(color);
    }

    private static void top(BlockPos pos, int argb) {
        Gizmos.cuboid(new AABB(pos.getX(), pos.getY() - 0.02, pos.getZ(), pos.getX() + 1, pos.getY() + 0.01, pos.getZ() + 1),
                GizmoStyle.fill(argb));
    }

    /** Flat outline at ground level: "keep this free". */
    private static void frame(BlockPos pos, int argb) {
        Gizmos.cuboid(new AABB(pos.getX() + 0.08, pos.getY(), pos.getZ() + 0.08, pos.getX() + 0.92, pos.getY() + 0.06,
                pos.getZ() + 0.92), GizmoStyle.strokeAndFill(argb, 2f, 0x20AA55FF));
    }

    private static void box(BlockPos pos, double inset, double h, int stroke, int fill) {
        Gizmos.cuboid(new AABB(pos.getX() + inset, pos.getY(), pos.getZ() + inset, pos.getX() + 1 - inset, pos.getY() + h,
                pos.getZ() + 1 - inset), GizmoStyle.strokeAndFill(stroke, 1.5f, fill));
    }

    private static void text(String s, BlockPos pos, int line, int color) {
        Gizmos.billboardTextOverBlock(s, pos, line, color, 0.6f);
    }
}
