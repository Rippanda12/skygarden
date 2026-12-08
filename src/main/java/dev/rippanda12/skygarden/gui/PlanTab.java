package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.GardenState;
import dev.rippanda12.skygarden.GreenhouseScanner;
import dev.rippanda12.skygarden.PlanStores;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.plan.CellState;
import dev.rippanda12.skygarden.plan.PlacementSpec;
import dev.rippanda12.skygarden.plan.PlanDiff;
import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.plan.PlanStore;
import dev.rippanda12.skygarden.plan.SavedPlan;
import dev.rippanda12.skygarden.plan.TargetSpec;
import dev.rippanda12.skygarden.solver.Grid;
import dev.rippanda12.skygarden.solver.SolverData;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Plan tab: the grid (Now / Plan / Changes) on the left, target, paint and actions on the right. */
final class PlanTab implements PlannerScreen.TabView {
    enum View { NOW, PLAN, CHANGES }

    enum Tool { NONE, LOCK, BLOCK, CROP, DIG, ERASE }

    private static final double SOLVE_SECONDS = 6;
    private static View view = View.CHANGES;
    private static Tool tool = Tool.NONE;
    private static String paintCrop = "scourroot";
    private static AtomicBoolean cancel;

    private PlannerScreen s;
    private final GrowSlot[] slots = new GrowSlot[100];
    private GreenhouseScanner.Slot[][] scan;
    private boolean[] unlocked = new boolean[100];
    private String[] now = new String[100];
    private int gridX, gridY, side;
    private int ticks;
    /** Drag painting repeats the first click's action: true = add, false = remove. */
    private Boolean dragAdds;

    /** The session draft, created for the default greenhouse when missing. */
    static PlanDraft draft() {
        PlanDraft d = Planner.session();
        if (d == null) {
            d = new PlanDraft();
            d.plot = PlannerScreen.defaultPlot();
            d.target = new TargetSpec("coalroot", true, 0);
            Planner.setSession(d);
        }
        return d;
    }

    static void setTarget(String mutation) {
        PlanDraft d = draft();
        if (d.target == null || !mutation.equals(d.target.mutation())) {
            d.target = new TargetSpec(mutation, true, 0);
            d.extraTargets.clear();
            d.result = null;
        }
    }

    /** Extra knobs (keep planted, unique, paint, save) are hidden until asked for. */
    private static boolean options;
    private static PlanDraft autoSolved;

    @Override
    public void init(PlannerScreen screen) {
        s = screen;
        PlanDraft d = draft();
        gridX = s.left + 8;
        gridY = s.top + 44;
        side = s.left + 200;
        for (int i = 0; i < 100; i++)
            slots[i] = new GrowSlot(gridX + Grid.col(i) * GrowSlot.SIZE, gridY + Grid.row(i) * GrowSlot.SIZE);
        rescan();
        java.util.function.Function<String, net.minecraft.client.gui.components.Tooltip> tip =
                t -> net.minecraft.client.gui.components.Tooltip.create(Component.literal(t));

        String vlabel = switch (view) {
            case CHANGES -> "Show: what to do";
            case PLAN -> "Show: finished layout";
            case NOW -> "Show: what's there now";
        };
        s.add(Button.builder(Component.literal(vlabel), b -> {
            view = View.values()[(view.ordinal() + 1) % View.values().length];
            s.refresh();
        }).bounds(gridX, s.top + 24, 180, 16).tooltip(tip.apply("Click to switch what the grid shows")).build());

        int y = s.top + 24;
        boolean max = d.target.maximize();
        s.add(Button.builder(Component.literal(max ? "Max" : "Exact"), b -> {
            boolean m = !d.target.maximize();
            d.target = new TargetSpec(d.target.mutation(), m, m ? 0 : Math.max(1, d.target.count()));
            d.result = null;
            s.refresh();
        }).bounds(side + 56, y + 24, 34, 16).tooltip(tip.apply(max
                ? "As many as fit; keep harvesting until they decay. Click for an exact number"
                : "Grow an exact number. Click for as many as fit")).build());
        if (!max) {
            EditBox count = new EditBox(Minecraft.getInstance().font, side + 94, y + 24, 30, 16, Component.literal("How many"));
            count.setValue(String.valueOf(Math.max(1, d.target.count())));
            count.setResponder(t -> {
                int n;
                try { n = Integer.parseInt(t.trim()); } catch (NumberFormatException e) { return; }
                if (n <= 0) return;
                d.target = new TargetSpec(d.target.mutation(), false, n);
                d.result = null;
            });
            count.setTooltip(tip.apply("How many to harvest"));
            s.add(count);
        }
        var gh = GardenState.get().greenhousePlots;
        Button ghb = s.add(Button.builder(Component.literal("Plot " + d.plot), b -> {
            int next = gh.get((gh.indexOf(d.plot) + 1) % gh.size());
            if (next == d.plot) return;
            d.plot = next;
            d.result = null;
            d.userLocks.clear();
            d.blocked.clear();
            d.freed.clear();
            rescan();
            s.refresh();
        }).bounds(side + 128, y + 24, 60, 16).tooltip(tip.apply("Which greenhouse (click to switch)")).build());
        ghb.active = gh.size() > 1 || !gh.contains(d.plot);

        if (options) {
            int oy = y + 46;
            s.add(Button.builder(Component.literal("Keep what's planted: " + (d.keepPlanted ? "yes" : "no")), b -> {
                d.keepPlanted = !d.keepPlanted;
                d.result = null;
                s.refresh();
            }).bounds(side, oy, 150, 16).build());
            MoulSlider unique = new MoulSlider(side + 66, oy + 20, 146, 0, 10, d.uniqueCrops, v -> v == 0 ? "off" : String.valueOf(v), v -> {
                if (v == d.uniqueCrops) return;
                d.uniqueCrops = v;
                d.result = null;
            });
            unique.setTooltip(tip.apply("Keep at least this many different crops (+2.5% growth and yield each, up to 10). "
                    + "Your Flora shard counts toward them, so lower this by what it gives."));
            s.add(unique);
            Tool[] tools = {Tool.NONE, Tool.LOCK, Tool.BLOCK, Tool.CROP, Tool.DIG, Tool.ERASE};
            String[] names = {"Off", "Keep", "Block", "Crop", "Dig", "Erase"};
            String[] tips = {"Clicking the grid does nothing", "Click planted slots to keep them",
                    "Click slots the plan must not use", "Click slots to force a crop there (pick which)",
                    "Click planted slots you'll dig up, so the plan can reuse them",
                    "Click to remove your marks (keep, block, crop, dig); drag to clear many"};
            for (int i = 0; i < tools.length; i++) {
                Tool t = tools[i];
                Button tb = s.add(Button.builder(Component.literal(names[i]), b -> {
                    if (t == Tool.CROP) {
                        List<String> all = new ArrayList<>(SolverData.get().crops.keySet());
                        all.addAll(SolverData.get().mutations.keySet());
                        Minecraft.getInstance().gui.setScreen(new MutationPicker(s, "Crop to paint", all, c -> {
                            paintCrop = c;
                            tool = Tool.CROP;
                        }));
                        return;
                    }
                    tool = t;
                    s.refresh();
                }).bounds(side + i * 36, oy + 50, 34, 16).tooltip(tip.apply(tips[i])).build());
                tb.active = t != tool || t == Tool.CROP;
            }
            s.add(Button.builder(Component.literal("Save for later"), b -> save(false)).bounds(side, oy + 72, 100, 16)
                    .tooltip(tip.apply("Keep this plan in Saved without planting it")).build());
        }
        s.add(Button.builder(Component.literal(options ? "Hide options" : "Options…"), b -> {
            options = !options;
            if (!options) tool = Tool.NONE;
            s.refresh();
        }).bounds(side, s.top + 196, 80, 16).build());

        int ay = s.top + 218;
        boolean solving = Planner.running();
        s.add(Button.builder(Component.literal(solving ? "Stop" : d.result == null ? "Find layout" : "Try again"), b -> {
            if (Planner.running()) {
                if (cancel != null) cancel.set(true);
            } else solve();
        }).bounds(side, ay, 80, 20).build());
        Button commit = Button.builder(Component.literal("Plant it ▶"), b -> save(true)).bounds(side + 84, ay, 128, 20)
                .tooltip(tip.apply("Start planting this layout: the world shows what goes where")).build();
        commit.active = gh.contains(d.plot) && d.result != null && !solving;
        s.add(commit);

        // Nothing to show yet: start looking right away.
        if (d.result == null && !solving && scan != null && autoSolved != d) {
            autoSolved = d;
            solve();
        }
    }

    private void chainLine(GuiGraphicsExtractor g, Font font, int x, int y) {
        var c = Planner.chain();
        if (c == null) return;
        if (!ChainSteps.ready(c, c.index)) {
            g.text(font, fit(font, "Harvest " + ChainSteps.waitingFor(c, c.index) + " first", 190), x, y, 0xFFFF5555);
            return;
        }
        g.text(font, fit(font, "Plan " + (c.index + 1) + " of " + c.steps.size()
                + (c.index < c.steps.size() - 1 ? " (ingredients)" : " (the goal)"), 190), x, y, 0xFFCC99FF);
    }

    private void rescan() {
        scan = PlannerScreen.scan(draft().plot);
        if (scan != null) {
            unlocked = Planner.unlocked(scan);
            now = Planner.now(scan);
        }
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0) rescan();
    }

    private void solve() {
        PlanDraft d = draft();
        if (scan == null) {
            s.toast("Not near the greenhouse; can't read it.");
            return;
        }
        s.toast("Solving " + MutationPicker.label(d.target.mutation()) + "...");
        cancel = Planner.solveDraft(d, unlocked, now, SOLVE_SECONDS, done -> {
            Minecraft mc = Minecraft.getInstance();
            var ch = Planner.chain();
            if (ch != null && ch.steps.contains(done)) ch.refreshCounts(ch.steps.indexOf(done));
            if (mc.gui.screen() instanceof PlannerScreen ps) {
                ps.toast(statusText(done.result));
                ps.refresh();
            }
        }, msg -> {
            if (Minecraft.getInstance().gui.screen() instanceof PlannerScreen ps) {
                ps.toast(msg);
                ps.refresh();
            }
        });
        s.refresh();
    }

    private void save(boolean commit) {
        PlanDraft d = draft();
        var store = PlanStores.current();
        if (store.isEmpty()) {
            s.toast("Profile not known yet: change lobby once, then save.");
            return;
        }
        if (d.result == null) {
            s.toast("Solve first.");
            return;
        }
        PlanStore st = store.get();
        var ch = Planner.chain();
        SavedPlan p = null;
        List<PlanDraft> toSave = ch == null ? List.of(d) : ch.steps;
        for (int i = 0; i < toSave.size(); i++) {
            SavedPlan sp = saveOne(st, toSave.get(i), ch, i);
            if (toSave.get(i) == d) p = sp;
        }
        if (commit) {
            st.commit(p.id);
            PlannerScreen.showOverlay();
        }
        boolean ok = PlanStores.save(st);
        if (commit && ok) {
            s.switchTab(PlannerScreen.Tab.PLANT);
            s.toast("Planting \"" + p.name + "\": follow the checklist, then press Done planting");
            return;
        }
        s.toast(ok ? (commit ? "Planting \"" + p.name + "\": overlay on in the greenhouse" : "Saved \"" + p.name + "\"")
                : "Could not save (see log)");
        s.refresh();
    }

    private static SavedPlan saveOne(PlanStore st, PlanDraft d, dev.rippanda12.skygarden.plan.PlanChain ch, int step) {
        SavedPlan p = d.savedPlanId == null ? null : st.get(d.savedPlanId).orElse(null);
        if (p == null) {
            String name = (ch == null ? "" : (step + 1) + "/" + ch.steps.size() + " ")
                    + ChainSteps.label(d) + " " + new SimpleDateFormat("MM-dd HH:mm").format(new Date());
            p = st.create(name, d.plot, d.toVersion());
            d.savedPlanId = p.id;
        } else {
            st.addVersion(p.id, d.toVersion());
        }
        p.greenhousePlot = d.plot;
        p.chainId = ch == null ? null : ch.id;
        p.chainStep = step;
        return p;
    }

    /** Planned plant / spot per cell, plus user-painted locks. */
    private String[][] planned() {
        String[] plant = new String[100], spot = new String[100];
        PlanDraft d = draft();
        if (d.result != null) {
            for (PlacementSpec p : d.result.placements())
                for (int c : Grid.cropCells(p.cell(), p.size())) if (c >= 0) plant[c] = p.name();
            for (PlacementSpec p : d.result.mutations())
                for (int c : Grid.cropCells(p.cell(), p.size())) if (c >= 0) spot[c] = p.name();
        }
        d.userLocks.forEach((c, n) -> { if (plant[c] == null && spot[c] == null) plant[c] = n; });
        return new String[][]{plant, spot};
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        PlanDraft d = draft();
        String[][] pl = planned();
        String[] plant = pl[0], spot = pl[1];
        PlanDiff diff = PlanDiff.of(unlocked, now, plant, spot);

        int soilChanges = 0;
        for (int i = 0; i < 100; i++) {
            String soil = scan == null ? null : scan[Grid.row(i)][Grid.col(i)].soil();
            String wantName = spot[i] != null ? spot[i] : plant[i];
            boolean wrongSoil = view != View.NOW && unlocked[i] && soil != null
                    && !PlannerScreen.soilOk(soil, PlannerScreen.groundOf(wantName));
            if (wrongSoil) soilChanges++;
            CellState st = switch (view) {
                case NOW -> unlocked[i] ? CellState.EMPTY : CellState.LOCKED;
                case PLAN -> !unlocked[i] ? CellState.LOCKED : spot[i] != null ? CellState.SPOT : CellState.EMPTY;
                case CHANGES -> diff.cells()[i];
            };
            String icon = switch (view) {
                case NOW -> now[i];
                case PLAN -> spot[i] != null ? spot[i] : plant[i];
                case CHANGES -> spot[i] != null ? spot[i] : plant[i] != null ? plant[i] : now[i];
            };
            slots[i].set(soil, icon, st, d.userLocks.containsKey(i), d.blocked.contains(i), tooltip(i, soil, plant[i], spot[i]));
            slots[i].soilWarn(wrongSoil);
            slots[i].extractRenderState(g, mouseX, mouseY);
        }

        int ly = gridY + 10 * GrowSlot.SIZE + 4;
        int lx = gridX;
        lx = legend(g, font, lx, ly, 0xFF55FF55, "keep");
        lx = legend(g, font, lx, ly, 0xFFFFFF55, "plant");
        lx = legend(g, font, lx, ly, 0xFFFF5555, "clear");
        legend(g, font, lx, ly, 0xFF555555, "locked");
        lx = legend(g, font, gridX, ly + 11, 0xFFAA55FF, "leave empty");
        legend(g, font, lx, ly + 11, 0xFFFF9900, "change soil");

        int y = s.top + 24;
        g.item(CropIcons.icon(d.target.mutation()), side, y - 4);
        g.text(font, fit(font, "Growing " + ChainSteps.label(d), 190), side + 20, y, 0xFFFFD700);
        chainLine(g, font, side + 20, y + 10);
        g.text(font, "How many:", side, y + 28, 0xFFAAAAAA);
        var pr = Planner.progress();
        int ty = y + (options ? 150 : 50);
        if (Planner.running()) {
            g.text(font, "Looking for the best layout… " + Math.min((int) SOLVE_SECONDS, Planner.elapsed()) + "s of " + (int) SOLVE_SECONDS, side, ty, 0xFFFFFF55);
            if (pr != null) g.text(font, fit(font, spotsText(pr.best()) + " so far", 212), side, ty + 11, 0xFFFFFFFF);
            g.text(font, "Stop anytime to keep the best so far", side, ty + 22, 0xFF888888);
        } else if (d.result == null) {
            g.text(font, scan == null ? "Walk to the greenhouse so it can be read" : "Press Find layout", side, ty, 0xFFAAAAAA);
        } else if (!options) {
            g.text(font, fit(font, spotsText(d.result), 212), side, ty, 0xFFCC99FF);
            g.text(font, "Plant " + diff.plant() + (diff.clear() > 0 ? ", break " + diff.clear() : ""), side, ty + 14, 0xFFFFFF55);
            if (soilChanges > 0) g.text(font, "Change soil on " + soilChanges, side, ty + 25, 0xFFFF9900);
            String st = d.result.status();
            if (st.startsWith("TOO_")) g.text(font, fit(font, statusText(d.result), 212), side, ty + 39, 0xFFFF5555);
        }
        if (options) g.text(font, "Unique crops", side, y + 70, 0xFFAAAAAA);
        if (options) g.text(font, "Tool: " + switch (tool) {
            case NONE -> "none (pick one below)";
            case LOCK -> "keep planted";
            case BLOCK -> "block slots";
            case DIG -> "dig up";
            case ERASE -> "erase marks";
            case CROP -> MutationPicker.label(paintCrop);
        }, side, y + 86, 0xFFAAAAAA);
        if (!GardenState.get().greenhousePlots.contains(d.plot))
            g.text(font, "Plot " + d.plot + " isn't one of your greenhouses", side, s.top + 184, 0xFFFF5555);
    }

    /** "12 Dustgrain + 11 Scourroot spots". */
    private static String spotsText(dev.rippanda12.skygarden.solver.Solution.Result r) {
        java.util.Map<String, Integer> n = new java.util.LinkedHashMap<>();
        for (var p : r.mutations()) n.merge(p.name(), 1, Integer::sum);
        return spotsText(n);
    }

    private static String spotsText(dev.rippanda12.skygarden.plan.ResultSpec r) {
        java.util.Map<String, Integer> n = new java.util.LinkedHashMap<>();
        for (var p : r.mutations()) n.merge(p.name(), 1, Integer::sum);
        return spotsText(n);
    }

    private static String spotsText(java.util.Map<String, Integer> n) {
        StringBuilder sb = new StringBuilder();
        n.forEach((k, v) -> sb.append(sb.length() > 0 ? " + " : "").append(v).append(" ").append(MutationPicker.label(k)));
        return (sb.length() == 0 ? "0" : sb) + " spots";
    }

    static String statusText(dev.rippanda12.skygarden.plan.ResultSpec r) {
        return switch (r.status()) {
            case "TOO_MANY_UNIQUE" -> "Can't fit that many unique crops; lower Unique";
            case "TOO_FEW_CELLS" -> "Not enough free slots for the unique crops";
            default -> r.spots() + " spots, " + r.status().toLowerCase();
        };
    }

    /** Draws one legend entry, returns the x for the next one. */
    private static int legend(GuiGraphicsExtractor g, Font font, int x, int y, int color, String label) {
        g.fill(x, y, x + 8, y + 8, color);
        g.text(font, label, x + 11, y, 0xFFAAAAAA);
        return x + 11 + font.width(label) + 8;
    }

    private static String fit(Font font, String s, int w) {
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("…")) + "…";
    }

    private List<Component> tooltip(int cell, String soil, String plant, String spot) {
        List<Component> t = new ArrayList<>();
        if (dev.rippanda12.skygarden.SkyGarden.debug)
            t.add(Component.literal("r" + Grid.row(cell) + " c" + Grid.col(cell)).withStyle(ChatFormatting.GRAY));
        if (!unlocked[cell]) {
            t.add(Component.literal("Locked slot").withStyle(ChatFormatting.DARK_GRAY));
            return t;
        }
        if (soil != null) t.add(Component.literal("Soil: " + soil.replace('_', ' ')).withStyle(ChatFormatting.DARK_GRAY));
        t.add(Component.literal("Now: " + (now[cell] == null ? "empty" : MutationPicker.label(now[cell]))));
        String ground = PlannerScreen.groundOf(spot != null ? spot : plant);
        if (soil != null && !PlannerScreen.soilOk(soil, ground))
            t.add(Component.literal("Change soil: " + soil.replace('_', ' ') + " → " + ground.replace('_', ' '))
                    .withStyle(ChatFormatting.GOLD));
        if (spot != null) t.add(Component.literal("Plan: keep empty, " + MutationPicker.label(spot) + " grows here")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        else if (plant != null) t.add(Component.literal("Plan: " + MutationPicker.label(plant)).withStyle(ChatFormatting.GREEN));
        PlanDraft d = draft();
        if (d.userLocks.containsKey(cell)) t.add(Component.literal("Locked by you").withStyle(ChatFormatting.GOLD));
        if (d.freed.contains(cell)) t.add(Component.literal("You'll dig this up").withStyle(ChatFormatting.RED));
        if (d.blocked.contains(cell)) t.add(Component.literal("Blocked: planner won't use it").withStyle(ChatFormatting.DARK_RED));
        return t;
    }

    private int cellAt(double x, double y) {
        for (int i = 0; i < 100; i++) if (slots[i].isMouseOver(x, y)) return i;
        return -1;
    }

    @Override
    public boolean click(double x, double y, int button) {
        int cell = cellAt(x, y);
        if (cell < 0 || tool == Tool.NONE || !unlocked[cell]) return false;
        PlanDraft d = draft();
        dragAdds = switch (tool) {
            case LOCK -> !d.userLocks.containsKey(cell);
            case BLOCK -> !d.blocked.contains(cell);
            case CROP -> !paintCrop.equals(d.userLocks.get(cell));
            case DIG -> now[cell] != null && !d.freed.contains(cell);
            default -> false;
        };
        apply(cell);
        return true;
    }

    @Override
    public boolean drag(double x, double y, int button) {
        int cell = cellAt(x, y);
        if (cell < 0 || dragAdds == null || tool == Tool.NONE || !unlocked[cell]) return false;
        apply(cell);
        return true;
    }

    private void apply(int cell) {
        PlanDraft d = draft();
        switch (tool) {
            case LOCK -> {
                if (dragAdds && now[cell] != null) {
                    d.userLocks.put(cell, now[cell]);
                    d.freed.remove(cell);
                }
                else if (!dragAdds) d.userLocks.remove(cell);
            }
            case BLOCK -> {
                if (dragAdds) {
                    d.blocked.add(cell);
                    d.userLocks.remove(cell);
                } else d.blocked.remove(cell);
            }
            case CROP -> {
                if (dragAdds) {
                    d.userLocks.put(cell, paintCrop);
                    d.blocked.remove(cell);
                    d.freed.remove(cell);
                } else d.userLocks.remove(cell);
            }
            case DIG -> {
                if (dragAdds && now[cell] != null) {
                    d.freed.add(cell);
                    d.userLocks.remove(cell);
                } else if (!dragAdds) d.freed.remove(cell);
            }
            case ERASE -> {
                d.userLocks.remove(cell);
                d.blocked.remove(cell);
                d.freed.remove(cell);
            }
            default -> { }
        }
    }
}
