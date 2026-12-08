package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.GardenState;
import dev.rippanda12.skygarden.GreenhouseScanner;
import dev.rippanda12.skygarden.MutationRules;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.plan.CellState;
import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.plan.TargetSpec;
import dev.rippanda12.skygarden.solver.Grid;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** My garden: what is planted now in one greenhouse, with the mutations each empty slot could grow. */
final class GardenTab implements PlannerScreen.TabView {
    private static int plot = -1;

    private PlannerScreen s;
    private final GrowSlot[] slots = new GrowSlot[100];
    private GreenhouseScanner.Slot[][] scan;
    private boolean[] unlocked = new boolean[100];
    private String[] now = new String[100];
    private int ticks;

    @Override
    public void init(PlannerScreen screen) {
        s = screen;
        var gh = GardenState.get().greenhousePlots;
        if (!gh.contains(plot)) plot = PlannerScreen.defaultPlot();
        int gx = s.left + 8, gy = s.top + 26;
        for (int i = 0; i < 100; i++)
            slots[i] = new GrowSlot(gx + Grid.col(i) * GrowSlot.SIZE, gy + Grid.row(i) * GrowSlot.SIZE);
        rescan();
        int sx = s.left + 200;
        Button ghb = s.add(Button.builder(Component.literal("Greenhouse: plot " + plot), b -> {
            plot = gh.get((gh.indexOf(plot) + 1) % gh.size());
            s.refresh();
        }).bounds(sx, s.top + 26, 168, 16).build());
        ghb.active = gh.size() > 1;
        s.add(Button.builder(Component.literal("Plan around this"), b -> {
            PlanDraft d = PlanTab.draft();
            if (d.plot != plot) d.result = null;
            d.plot = plot;
            d.keepPlanted = true;
            if (d.target == null) d.target = new TargetSpec("coalroot", true, 0);
            s.switchTab(PlannerScreen.Tab.LAYOUT);
        }).bounds(sx, s.top + 46, 168, 16).build());
    }

    private void rescan() {
        scan = PlannerScreen.scan(plot);
        if (scan != null) {
            unlocked = Planner.unlocked(scan);
            now = Planner.now(scan);
        }
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0) rescan();
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        int planted = 0, open = 0;
        for (int i = 0; i < 100; i++) {
            int r = Grid.row(i), c = Grid.col(i);
            String soil = scan == null ? null : scan[r][c].soil();
            boolean formed = scan != null && now[i] != null && MutationRules.satisfiedAt(scan, r, c);
            CellState st = !unlocked[i] ? CellState.LOCKED : formed ? CellState.MUTATION : CellState.EMPTY;
            if (unlocked[i]) {
                if (now[i] != null) planted++;
                else open++;
            }
            slots[i].set(soil, now[i], st, false, false, tooltip(i, r, c, soil));
            slots[i].extractRenderState(g, mouseX, mouseY);
        }
        int sx = s.left + 200;
        if (scan == null) {
            g.text(font, "Not near this greenhouse:", sx, s.top + 70, 0xFFFF5555);
            g.text(font, "walk into the plot to read it.", sx, s.top + 81, 0xFFFF5555);
            return;
        }
        g.text(font, planted + " planted, " + open + " empty", sx, s.top + 70, 0xFFFFFFFF);
        g.text(font, "Purple = mutation that has formed", sx, s.top + 84, 0xFFAA55FF);
        g.text(font, "Hover an empty slot: green can form,", sx, s.top + 98, 0xFFAAAAAA);
        g.text(font, "red needs another soil.", sx, s.top + 109, 0xFFAAAAAA);
    }

    private List<Component> tooltip(int cell, int r, int c, String soil) {
        List<Component> t = new ArrayList<>();
        if (dev.rippanda12.skygarden.SkyGarden.debug) t.add(Component.literal("r" + r + " c" + c).withStyle(ChatFormatting.GRAY));
        if (!unlocked[cell]) {
            t.add(Component.literal("Locked slot").withStyle(ChatFormatting.DARK_GRAY));
            return t;
        }
        if (soil != null) t.add(Component.literal("Soil: " + soil.replace('_', ' ')).withStyle(ChatFormatting.DARK_GRAY));
        t.add(Component.literal(now[cell] == null ? "Empty" : MutationPicker.label(now[cell])));
        if (scan != null && now[cell] == null) {
            var possible = MutationRules.possibleAt(scan, r, c);
            if (possible.isEmpty()) t.add(Component.literal("No mutation can form here now").withStyle(ChatFormatting.DARK_GRAY));
            for (var p : possible) {
                if (p.soilOk()) t.add(Component.literal("✔ can form: " + p.mutation().name()).withStyle(ChatFormatting.GREEN));
                else t.add(Component.literal("✖ " + p.mutation().name() + ": needs " + p.mutation().surface())
                        .withStyle(ChatFormatting.RED));
            }
        }
        return t;
    }
}
