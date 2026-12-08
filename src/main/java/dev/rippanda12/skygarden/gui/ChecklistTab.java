package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.ChecklistHud;
import dev.rippanda12.skygarden.GardenState;
import dev.rippanda12.skygarden.Guidance;
import dev.rippanda12.skygarden.Lifecycle;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.plan.SavedPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The greenhouse being planted: step 1 plant (checklist with /gfs), step 2 wait for the
 * mutations, step 3 harvest and finish (moves on to the chain's next plan).
 */
final class ChecklistTab implements PlannerScreen.TabView {
    private static final int ROWS = 8, BOTTOM = 232;
    private PlannerScreen s;
    private List<Guidance.Task> tasks = List.of();
    private int plot;
    private boolean planned;
    private SavedPlan saved;
    private int[] spots = {0, 0};

    @Override
    public void init(PlannerScreen screen) {
        s = screen;
        var d = Planner.session();
        plot = d != null && GardenState.get().greenhousePlots.contains(d.plot) ? d.plot : PlannerScreen.defaultPlot();
        var plan = Planner.forPlot(plot);
        var scan = PlannerScreen.scan(plot);
        planned = plan != null;
        saved = Lifecycle.active(plot).orElse(null);
        tasks = plan == null || scan == null ? List.of() : Guidance.tasks(plan, scan);
        if (plan != null && scan != null) spots = Lifecycle.spots(plan, scan);

        int x = s.left + 8, y = s.top + 52;
        String stage = saved == null ? null : Lifecycle.stage(saved);
        if (!"growing".equals(stage)) {
            for (int i = 0; i < Math.min(ROWS, tasks.size()); i++) {
                Guidance.Task t = tasks.get(i);
                String cmd = Guidance.gfs(t);
                if (cmd == null) continue;
                s.add(Button.builder(Component.literal("Get " + t.left()), b -> {
                    var conn = Minecraft.getInstance().getConnection();
                    if (conn != null) conn.sendCommand(cmd);
                    String hint = Guidance.craftHint(t.item());
                    s.toast("/" + cmd + (hint == null ? "" : ", then " + hint));
                }).bounds(x + 300, y + i * 16 - 3, 58, 14).tooltip(Tooltip.create(Component.literal(
                        "/" + cmd + " (take from sacks)" + (Guidance.craftHint(t.item()) == null ? ""
                                : "\nThen " + Guidance.craftHint(t.item()))))).build());
            }
        }
        if (saved != null) {
            boolean planting = "planting".equals(stage);
            boolean left = tasks.stream().anyMatch(t -> !t.finished());
            String label = planting ? (left ? "Done planting (skip rest)" : "✔ Done planting") : "Harvested: finish";
            Button b = s.add(Button.builder(Component.literal(label), btn -> {
                s.toast(Lifecycle.advance(saved));
                if (planting) s.switchTab(PlannerScreen.Tab.GROW);
                else s.switchTab(Planner.chain() != null && Planner.session() != null ? PlannerScreen.Tab.LAYOUT : PlannerScreen.Tab.PICK);
            }).bounds(s.left + PlannerScreen.PANEL_W - 158, s.top + BOTTOM, 150, 16).tooltip(Tooltip.create(Component.literal(
                    planting ? "Start waiting for the mutations to grow"
                            : "You picked the mutations: free this greenhouse and move to the next step"))).build());
            b.active = true;
        } else if (planned) {
            s.add(Button.builder(Component.literal("Back to layout"), btn -> s.switchTab(PlannerScreen.Tab.LAYOUT))
                    .bounds(s.left + PlannerScreen.PANEL_W - 158, s.top + BOTTOM, 150, 16)
                    .tooltip(Tooltip.create(Component.literal("Go to the Plan tab and press \"Plant this\""))).build());
        }
        var c = Planner.chain();
        if (c != null && saved != null) {
            var free = ChainSteps.startable(c);
            for (int i = 0; i < Math.min(2, free.size()); i++) {
                int k = free.get(i);
                var step = c.steps.get(k);
                s.add(Button.builder(Component.literal("Also plant " + ChainSteps.label(step) + " in plot " + step.plot + " ▶"), b -> {
                    Planner.chainStep(k);
                    s.switchTab(PlannerScreen.Tab.LAYOUT);
                }).bounds(s.left + 8, s.top + BOTTOM - 22 - i * 20, PlannerScreen.PANEL_W - 16, 18)
                        .tooltip(Tooltip.create(Component.literal("Doesn't need what's growing here, so it can grow at the same time"))).build());
            }
        }
        s.add(Button.builder(Component.literal("HUD: " + (ChecklistHud.shown() ? "on" : "off")), b -> {
            ChecklistHud.toggle();
            dev.rippanda12.skygarden.Config.get().checklistHud = ChecklistHud.shown();
            dev.rippanda12.skygarden.Config.save();
            s.refresh();
        }).bounds(s.left + 8, s.top + BOTTOM, 60, 16).build());
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        int x = s.left + 8, y = s.top + 26;
        if (!planned) {
            g.text(font, "Nothing is being planted on plot " + plot + ".", x, y, 0xFFAAAAAA);
            g.text(font, "Start at step 1: pick what to grow.", x, y + 11, 0xFFAAAAAA);
            return;
        }
        String stage = saved == null ? "draft" : Lifecycle.stage(saved);
        steps(g, font, x, y, stage);
        int ly = y + 26;
        if ("growing".equals(stage)) {
            long mins = (System.currentTimeMillis() - saved.growingSince) / 60000;
            g.text(font, "Waiting for mutations to appear (" + mins + " min so far)", x, ly, 0xFFFFFFFF);
            g.text(font, "Grown: " + spots[0] + " of " + spots[1] + " spots", x, ly + 14,
                    spots[0] >= spots[1] ? 0xFF55FF55 : 0xFFCC99FF);
            g.text(font, "Leave the purple spots empty. When they've grown,", x, ly + 34, 0xFFAAAAAA);
            g.text(font, "break them to collect, then press Harvested.", x, ly + 45, 0xFFAAAAAA);
            nextStep(g, font, x, ly + 66);
            return;
        }
        if (tasks.isEmpty() || tasks.stream().allMatch(Guidance.Task::finished))
            g.text(font, "✔ Everything matches the plan", x, ly, 0xFF55FF55);
        for (int i = 0; i < Math.min(ROWS, tasks.size()); i++) {
            Guidance.Task t = tasks.get(i);
            int color = t.finished() ? 0xFF55FF55 : switch (t.kind()) {
                case SOIL -> 0xFFFF9900;
                case CLEAR -> 0xFFFF5555;
                case PLANT -> 0xFFFFFF55;
            };
            g.text(font, (t.finished() ? "✔ " : "☐ ") + Guidance.label(t), x, ly + i * 16, color);
        }
        if (saved == null) g.text(font, "Not planting yet: this is an unsaved draft.", x, s.top + BOTTOM - 12, 0xFFAAAAAA);
    }

    /** "① Plant → ② Grow → ③ Harvest" with the current step lit. */
    private void steps(GuiGraphicsExtractor g, Font font, int x, int y, String stage) {
        String[] names = {"1 Plant", "2 Grow", "3 Harvest"};
        int cur = switch (stage) { case "growing" -> 1; case "done" -> 2; default -> 0; };
        int cx = x;
        for (int i = 0; i < names.length; i++) {
            int color = i == cur ? 0xFFFFD700 : i < cur ? 0xFF55FF55 : 0xFF666666;
            g.text(font, (i < cur ? "✔ " : "") + names[i], cx, y, color);
            cx += font.width((i < cur ? "✔ " : "") + names[i]) + 6;
            if (i < names.length - 1) {
                g.text(font, "→", cx, y, 0xFF666666);
                cx += font.width("→") + 6;
            }
        }
        g.text(font, "Plot " + plot + (saved != null ? ": " + saved.name : ""), x, y + 11, 0xFFAAAAAA);
        var c = Planner.chain();
        if (c != null) {
            int done = 0;
            for (var st : c.steps) if ("done".equals(ChainSteps.state(st))) done++;
            String all = done + "/" + c.steps.size() + " plans harvested";
            g.text(font, all, x + PlannerScreen.PANEL_W - 16 - font.width(all), y, 0xFF888888);
        }
    }

    private void nextStep(GuiGraphicsExtractor g, Font font, int x, int y) {
        var c = Planner.chain();
        if (c == null || c.index >= c.steps.size() - 1) return;
        g.text(font, "Then: grow " + MutationPicker.label(c.steps.get(c.index + 1).target.mutation())
                + " with these", x, y, 0xFFFFFFFF);
    }
}
