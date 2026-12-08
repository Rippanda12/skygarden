package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.GardenState;
import dev.rippanda12.skygarden.ItemCounts;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.plan.PlanChain;
import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.solver.SolverData;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "What do I need to grow X?": the recipe tree with what you have (inventory, sacks, storage),
 * which mutations must be grown first, and the rounds of greenhouse plans that takes.
 * Start turns it into a plan chain.
 */
final class NeedTab implements PlannerScreen.TabView {
    private static final int ROW = 18, LIST_ROWS = 7, W = PlannerScreen.PANEL_W;
    /** Mutations the user says they have (or don't), overriding the counts. */
    private static final Map<String, Boolean> override = new HashMap<>();

    private PlannerScreen s;
    private String target;
    private final net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
    private final List<Row> rows = new ArrayList<>();
    private final Set<String> grow = new HashSet<>();
    private List<List<String>> rounds = List.of();
    private int left, top, scroll;

    private record Row(String name, int depth, int need, long have, boolean mutation, boolean repeat) {
        boolean enough() {
            return have >= need;
        }
    }

    /** Do we treat this mutation as owned (skip growing it)? */
    private static boolean owned(String m, int need) {
        Boolean o = override.get(m);
        return o != null ? o : ItemCounts.have(m) >= need;
    }

    private void build() {
        rows.clear();
        grow.clear();
        totals = dev.rippanda12.skygarden.Estimates.totals(target, PlanTab.draft().plot);
        Map<String, Integer> depth = new LinkedHashMap<>();
        walk(target, 0, 1, new HashSet<>(), depth);
        // Rounds: deepest ingredients first; one plan per greenhouse per round.
        Map<Integer, List<String>> byDepth = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
        depth.forEach((m, d) -> { if (grow.contains(m)) byDepth.computeIfAbsent(d, k -> new ArrayList<>()).add(m); });
        // One round per depth: those don't need each other, so they grow at the same time.
        rounds = new ArrayList<>(byDepth.values());
    }

    private Map<String, Integer> totals;

    private void walk(String name, int d, int perSpot, Set<String> seen, Map<String, Integer> depth) {
        SolverData data = SolverData.get();
        int need = totals != null && d > 0 ? totals.getOrDefault(name, perSpot) : perSpot;
        boolean mutation = data.mutations.containsKey(name);
        boolean repeat = !seen.add(name);
        rows.add(new Row(name, d, need, ItemCounts.have(name), mutation, repeat));
        if (!mutation) return;
        boolean isTarget = d == 0;
        if (!isTarget && owned(name, need)) return;
        grow.add(name);
        depth.merge(name, d, Math::max);
        if (repeat) return;
        for (SolverData.Req r : data.mutations.get(name).requirements()) walk(r.crop(), d + 1, r.count(), seen, depth);
    }

    @Override
    public void init(PlannerScreen screen) {
        s = screen;
        target = PlanTab.draft().target.mutation();
        left = s.left;
        top = s.top + 20;
        build();
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - LIST_ROWS));
        int plans = rounds.size();
        s.add(Button.builder(Component.literal("Next: layout ▶"), b -> start())
                .bounds(s.left + W - 126, s.top + PlannerScreen.PANEL_H - 24, 120, 18)
                .tooltip(Tooltip.create(Component.literal(plans <= 1 ? "Find where to plant everything"
                        : plans + " rounds. Plans in the same round can be planted at the same time on different greenhouses."))).build());
    }

    private void start() {
        PlanTab.setTarget(target);
        PlanDraft last = PlanTab.draft();
        Set<String> skip = new HashSet<>(SolverData.get().mutations.keySet());
        skip.removeAll(grow);
        if (grow.size() <= 1) {
            Planner.setChain(null);
            // A single plan grows only the goal: drop targets left over from an earlier chain.
            if (!last.extraTargets.isEmpty()) {
                last.extraTargets.clear();
                last.result = null;
            }
            Planner.setSession(last);
        } else {
            PlanChain c = PlanChain.build(last, GardenState.get().greenhousePlots, skip);
            // Aim each ingredient plan at what a full greenhouse of the goal uses.
            for (PlanDraft st : c.steps) {
                if (st == last) continue;
                int n = dev.rippanda12.skygarden.Estimates.need(target, st.target.mutation());
                if (n > 0) st.target = new dev.rippanda12.skygarden.plan.TargetSpec(st.target.mutation(), false, n);
                for (int k = 0; k < st.extraTargets.size(); k++) {
                    var t = st.extraTargets.get(k);
                    int m = dev.rippanda12.skygarden.Estimates.need(target, t.mutation());
                    if (m > 0) st.extraTargets.set(k, new dev.rippanda12.skygarden.plan.TargetSpec(t.mutation(), false, m));
                }
            }
            Planner.setChain(c);
        }
        s.switchTab(PlannerScreen.Tab.LAYOUT);
        if (grow.size() > 1) s.toast("First grow " + MutationPicker.label(Planner.chain().current().target.mutation()));
    }

    private int rowAt(double mx, double my) {
        int ly = top + 44;
        if (mx < left + 6 || mx > left + W - 6 || my < ly || my >= ly + LIST_ROWS * ROW) return -1;
        int i = scroll + (int) ((my - ly) / ROW);
        return i < rows.size() ? i : -1;
    }

    @Override
    public boolean click(double ex, double ey, int button) {
        int i = rowAt(ex, ey);
        if (i < 0 || ex < left + W - 90) return false;
        Row r = rows.get(i);
        if (r.mutation() && r.depth() > 0) {
            override.put(r.name(), !owned(r.name(), r.need()));
            s.refresh();
            return true;
        }
        if (!r.mutation() && !r.enough()) {
            String sb = Planner.fromSolver(r.name());
            var conn = net.minecraft.client.Minecraft.getInstance().getConnection();
            if (conn != null) conn.sendCommand(dev.rippanda12.skygarden.Guidance.gfsFor(sb, (int) Math.min(Integer.MAX_VALUE, r.need() - r.have())));
            String hint = dev.rippanda12.skygarden.Guidance.craftHint(sb);
            if (hint != null) s.toast("Then " + hint);
            return true;
        }
        return false;
    }

    @Override
    public boolean scroll(double x, double y, double dy) {
        scroll = Math.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, rows.size() - LIST_ROWS));
        return true;
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mx, int my) {
        g.item(CropIcons.icon(target), left + 6, top + 5);
        g.text(font, "To grow " + MutationPicker.label(target) + " you need:", left + 26, top + 6, 0xFFFFD700);
        g.text(font, ItemCounts.tracksStorage() ? "Counts include sacks and storage (skyemi)"
                : "Counts: inventory only (install skyemi for sacks/storage)", left + 26, top + 16, 0xFF888888);
        g.text(font, "Click \"grow it\"/\"have\" if a count is wrong", left + 8, top + 32, 0xFF666666);
        g.text(font, totals == null ? "per spot…" : "need", left + 230, top + 32, 0xFFAAAAAA);
        g.text(font, "you have", left + 280, top + 32, 0xFFAAAAAA);

        int ly = top + 44, hover = rowAt(mx, my);
        for (int k = 0; k < LIST_ROWS && scroll + k < rows.size(); k++) {
            Row r = rows.get(scroll + k);
            int y = ly + k * ROW, x = left + 8 + r.depth() * 12;
            if (scroll + k == hover) g.fill(left + 4, y, left + W - 4, y + ROW, 0x30FFFFFF);
            if (r.depth() > 0) g.text(font, "└", x - 10, y + 5, 0xFF555555);
            g.item(CropIcons.icon(r.name()), x, y + 1);
            g.text(font, fit(MutationPicker.label(r.name()) + (r.repeat() ? " (above)" : ""), 220 - x + left),
                    x + 18, y + 5, r.mutation() ? 0xFFCC99FF : 0xFFFFFFFF);
            if (r.depth() > 0) g.text(font, r.need() + "×", left + 230, y + 5, 0xFFAAAAAA);
            g.text(font, String.format("%,d", r.have()), left + 280, y + 5, r.enough() ? 0xFF55FF55 : 0xFFFF5555);
            String status; int color;
            if (r.depth() == 0) { status = "goal"; color = 0xFFFFD700; }
            else if (r.mutation()) {
                boolean own = owned(r.name(), r.need());
                status = own ? "✔ have [click]" : "grow it [click]";
                color = own ? 0xFF55FF55 : 0xFFCC99FF;
            } else if (r.enough()) { status = "✔ have"; color = 0xFF55FF55; }
            else { status = "/gfs " + (r.need() - r.have()); color = 0xFFFFFF55; }
            g.text(font, status, left + W - 86, y + 5, color);
        }
        if (rows.size() > LIST_ROWS)
            g.text(font, "scroll for more", left + W - 86, ly + LIST_ROWS * ROW + 1, 0xFF666666);

        int sy = ly + LIST_ROWS * ROW + 10;
        int gh = GardenState.get().greenhousePlots.size();
        g.text(font, rounds.size() <= 1 ? "One greenhouse plan does it." : rounds.size() + " rounds; each round's plots grow at the same time:",
                left + 8, sy, 0xFFFFFFFF);
        List<Integer> plots = new ArrayList<>(GardenState.get().greenhousePlots);
        Integer home = PlanTab.draft().plot;
        plots.remove(home);
        plots.add(home);
        for (int i = 0; i < rounds.size() && i < 3; i++) {
            List<String> rnd = rounds.get(i);
            int n = Math.max(1, Math.min(plots.size(), rnd.size()));
            StringBuilder sb = new StringBuilder((i + 1) + ". ");
            for (int j = 0; j < n; j++) {
                if (j > 0) sb.append("  |  ");
                sb.append("plot ").append(plots.get(j)).append(": ");
                boolean first = true;
                for (int k = j; k < rnd.size(); k += n) {
                    if (!first) sb.append(" + ");
                    sb.append(MutationPicker.label(rnd.get(k)));
                    first = false;
                }
            }
            g.text(font, fit(sb.toString(), W - 140), left + 8, sy + 11 + i * 10, i == rounds.size() - 1 ? 0xFFFFD700 : 0xFFCC99FF);
        }
        if (rounds.size() > 3) g.text(font, "… " + (rounds.size() - 3) + " more rounds", left + 8, sy + 41, 0xFF888888);
        if (hover >= 0 && mx >= left + W - 90 && rows.get(hover).mutation() && rows.get(hover).depth() > 0)
            g.setTooltipForNextFrame(font, Component.literal("Click: switch between \"I have it\" and \"grow it first\""), mx, my);
    }

    private String fit(String s, int w) {
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("…")) + "…";
    }

}
