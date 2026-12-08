package dev.rippanda12.skygarden;

import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.plan.SavedPlan;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** A committed plan's life: planting → growing (waiting for mutations) → done (next chain step). */
public final class Lifecycle {
    /** Plans we already told "planting looks finished", so chat isn't spammed. */
    private static final Set<String> nudged = new HashSet<>();

    private Lifecycle() {}

    public static Optional<SavedPlan> active(int plot) {
        return PlanStores.current().flatMap(st -> st.active(plot));
    }

    public static String stage(SavedPlan p) {
        return p.stage == null ? "planting" : p.stage;
    }

    /** {grown, total} mutation spots of a plan on a scan. */
    public static int[] spots(Planner.Plan plan, GreenhouseScanner.Slot[][] g) {
        int grown = 0, total = 0;
        for (int r = 0; r < g.length; r++)
            for (int c = 0; c < g.length; c++) {
                String spot = plan.slot()[r][c];
                if (spot == null || g[r][c].locked()) continue;
                total++;
                if (spot.equals(g[r][c].crop())) grown++;
            }
        return new int[]{grown, total};
    }

    /** Last scan's grown spots per plan id, to see harvests. */
    private static final java.util.Map<String, boolean[]> lastGrown = new java.util.HashMap<>();
    private static final Set<String> enoughNudged = new HashSet<>();

    /** Counts harvests (grown spot now empty) on a growing plan. */
    public static void track(SavedPlan p, Planner.Plan plan, GreenhouseScanner.Slot[][] g) {
        boolean[] now = new boolean[100];
        for (int r = 0; r < g.length; r++)
            for (int c = 0; c < g.length; c++) {
                String spot = plan.slot()[r][c];
                now[r * 10 + c] = spot != null && spot.equals(g[r][c].crop());
            }
        boolean[] prev = lastGrown.put(p.id, now);
        if (prev == null) return;
        int got = 0;
        for (int r = 0; r < g.length; r++)
            for (int c = 0; c < g.length; c++) {
                int i = r * 10 + c;
                if (prev[i] && !now[i] && g[r][c].crop() == null && !g[r][c].locked()) got++;
            }
        if (got == 0) return;
        p.harvested += got;
        PlanStores.current().ifPresent(PlanStores::save);
        var v = p.latest();
        if (v == null || v.target() == null || v.target().maximize()) return;
        if (p.harvested >= v.target().count() && enoughNudged.add(p.id)) {
            var player = Minecraft.getInstance().player;
            if (player != null) player.sendSystemMessage(Component.literal("[SkyGarden] Harvested " + p.harvested + "/"
                    + v.target().count() + ". ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("[Finish]").withStyle(s -> s.withColor(ChatFormatting.AQUA).withUnderlined(true)
                            .withClickEvent(new ClickEvent.RunCommand("skygh done")))));
        }
    }

    /** Next stage for the greenhouse you stand in (or the default one). Returns a chat line. */
    public static String advanceHere() {
        int plot = GardenState.currentPlot();
        if (!GardenState.get().greenhousePlots.contains(plot)) {
            var gh = GardenState.get().greenhousePlots;
            plot = gh.isEmpty() ? -1 : gh.getFirst();
        }
        var p = active(plot);
        if (p.isEmpty()) return "No plan is being planted on plot " + plot + ".";
        return advance(p.get());
    }

    public static String advance(SavedPlan p) {
        var st = PlanStores.current().orElseThrow();
        switch (stage(p)) {
            case "planting" -> {
                st.startGrowing(p.id);
                PlanStores.save(st);
                return "Planting done. Waiting for mutations to grow; /skygarden done once you've harvested them.";
            }
            case "growing" -> {
                Optional<SavedPlan> next = st.finish(p.id);
                if (next.isPresent()) {
                    SavedPlan n = next.get();
                    var ch = Planner.chain();
                    int idx = -1;
                    if (ch != null) for (int i = 0; i < ch.steps.size(); i++) if (n.id.equals(ch.steps.get(i).savedPlanId)) idx = i;
                    if (idx >= 0) Planner.chainStep(idx);
                    else Planner.setSession(PlanDraft.from(n));
                    if (n.latest().result() != null) st.commit(n.id);
                    PlanStores.save(st);
                    return "Finished \"" + p.name + "\". Next: " + n.name
                            + (n.latest().result() != null ? " (overlay on)" : " (open the planner and Solve it)");
                }
                PlanStores.save(st);
                return "Finished \"" + p.name + "\". The greenhouse is free.";
            }
            default -> {
                return "That plan is already finished.";
            }
        }
    }

    /** Called with fresh checklist tasks; tells you once when everything is planted. */
    public static void checkPlanted(int plot, boolean allDone) {
        var p = active(plot);
        if (p.isEmpty() || !"planting".equals(stage(p.get()))) return;
        if (!allDone) {
            nudged.remove(p.get().id);
            return;
        }
        if (!nudged.add(p.get().id)) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        player.sendSystemMessage(Component.literal("[SkyGarden] Everything is planted. ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal("[Done planting]").withStyle(s -> s.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withClickEvent(new ClickEvent.RunCommand("skygh done"))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("Start waiting for the mutations"))))));
    }
}
