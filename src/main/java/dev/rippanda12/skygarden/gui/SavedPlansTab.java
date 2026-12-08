package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.GardenState;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.PlanStores;
import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.plan.PlanStore;
import dev.rippanda12.skygarden.plan.PlanVersion;
import dev.rippanda12.skygarden.plan.SavedPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/** Saved plans: a list on the left, actions and version history for the selected plan on the right. */
final class SavedPlansTab implements PlannerScreen.TabView {
    private static final int ROWS = 9;
    private static final SimpleDateFormat DATE = new SimpleDateFormat("MM-dd HH:mm");
    private static String selected;
    private static int scroll;
    private static boolean history;

    private PlannerScreen s;
    private PlanStore store;
    private EditBox rename;

    @Override
    public void init(PlannerScreen screen) {
        s = screen;
        store = PlanStores.current().orElse(null);
        if (store == null) return;
        List<SavedPlan> plans = store.plans();
        if (selected != null && store.get(selected).isEmpty()) selected = null;
        scroll = Math.clamp(scroll, 0, Math.max(0, plans.size() - ROWS));

        int x = s.left + 8, y = s.top + 26;
        for (int i = 0; i < ROWS && scroll + i < plans.size(); i++) {
            SavedPlan p = plans.get(scroll + i);
            String label = (isActive(p) ? "★ " : "") + p.name;
            Button pb = s.add(Button.builder(Component.literal(label), b -> {
                selected = p.id;
                history = false;
                s.refresh();
            }).bounds(x, y + i * 20, 180, 18).build());
            pb.active = !p.id.equals(selected);
        }
        if (plans.size() > ROWS) {
            s.add(Button.builder(Component.literal("▲"), b -> { scroll = Math.max(0, scroll - 1); s.refresh(); })
                    .bounds(x + 182, y, 14, 18).build());
            s.add(Button.builder(Component.literal("▼"), b -> { scroll++; s.refresh(); })
                    .bounds(x + 182, y + (ROWS - 1) * 20, 14, 18).build());
        }

        SavedPlan p = selected == null ? null : store.get(selected).orElse(null);
        if (p == null) return;
        int sx = s.left + 204, sy = s.top + 96;
        boolean live = GardenState.get().greenhousePlots.contains(p.greenhousePlot);

        s.add(Button.builder(Component.literal("Open"), b -> {
            if (p.chainId == null) Planner.setSession(PlanDraft.from(p));
            else {
                var c = new dev.rippanda12.skygarden.plan.PlanChain();
                c.id = p.chainId;
                store.plans().stream().filter(q -> p.chainId.equals(q.chainId))
                        .sorted(java.util.Comparator.comparingInt(q -> q.chainStep))
                        .forEach(q -> { if (q == p) c.index = c.steps.size(); c.steps.add(PlanDraft.from(q)); });
                Planner.setChain(c);
            }
            s.switchTab(PlannerScreen.Tab.LAYOUT);
        }).bounds(sx, sy, 82, 16).build());
        Button commit = Button.builder(Component.literal("Plant this"), b -> {
            store.commit(p.id);
            PlannerScreen.showOverlay();
            saveAndRefresh("Planting \"" + p.name + "\": overlay on in the greenhouse");
        }).bounds(sx + 86, sy, 82, 16).build();
        commit.active = live;
        s.add(commit);

        rename = new EditBox(Minecraft.getInstance().font, sx, sy + 20, 120, 16, Component.literal("Name"));
        rename.setMaxLength(40);
        rename.setValue(p.name);
        s.add(rename);
        s.add(Button.builder(Component.literal("Rename"), b -> {
            String n = rename.getValue().trim();
            if (n.isEmpty()) return;
            store.rename(p.id, n);
            saveAndRefresh("Renamed");
        }).bounds(sx + 124, sy + 20, 44, 16).build());

        s.add(Button.builder(Component.literal("Duplicate"), b -> {
            selected = store.duplicate(p.id).id;
            saveAndRefresh("Duplicated");
        }).bounds(sx, sy + 40, 82, 16).build());
        s.add(Button.builder(Component.literal("Delete"), b -> Minecraft.getInstance().gui.setScreen(new ConfirmScreen(yes -> {
            if (yes) {
                store.delete(p.id);
                selected = null;
                PlanStores.save(store);
            }
            Minecraft.getInstance().gui.setScreen(s);
        }, Component.literal("Delete \"" + p.name + "\"?"), Component.literal("This can't be undone."))))
                .bounds(sx + 86, sy + 40, 82, 16).build());
        s.add(Button.builder(Component.literal(history ? "Hide history" : "History (" + p.versions.size() + ")"), b -> {
            history = !history;
            s.refresh();
        }).bounds(sx, sy + 60, 168, 16).build());

        if (history) {
            int n = p.versions.size();
            for (int i = 0; i < Math.min(5, n); i++) {
                int idx = n - 1 - i;
                PlanVersion v = p.versions.get(idx);
                String when = DATE.format(new Date(v.saved()));
                String label = when + "  " + (v.result() == null ? "-" : v.result().spots() + " spots");
                Button r = Button.builder(Component.literal(i == 0 ? label + " (now)" : "Restore " + label), b -> {
                    store.restore(p.id, idx);
                    saveAndRefresh("Restored version from " + when);
                }).bounds(sx, sy + 80 + i * 18, 168, 16).build();
                r.active = i != 0;
                s.add(r);
            }
        }
    }

    private boolean isActive(SavedPlan p) {
        return store.active(p.greenhousePlot).map(a -> a.id.equals(p.id)).orElse(false);
    }

    private void saveAndRefresh(String msg) {
        s.toast(PlanStores.save(store) ? msg : "Could not save (see log)");
        s.refresh();
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        if (store == null) {
            g.text(font, "Profile not known yet: change lobby once.", s.left + 8, s.top + 30, 0xFFFFFF55);
            return;
        }
        if (store.plans().isEmpty()) {
            g.text(font, "No saved plans. Solve one on the Plan tab and press Save.", s.left + 8, s.top + 30, 0xFFAAAAAA);
            return;
        }
        SavedPlan p = selected == null ? null : store.get(selected).orElse(null);
        int sx = s.left + 204, sy = s.top + 26;
        if (p == null) {
            g.text(font, "Pick a plan on the left.", sx, sy, 0xFFAAAAAA);
            return;
        }
        PlanVersion v = p.latest();
        g.text(font, p.name, sx, sy, 0xFFFFFFFF);
        g.text(font, "Target: " + (v.target() == null ? "-" : MutationPicker.label(v.target().mutation())), sx, sy + 12, 0xFFAAAAAA);
        g.text(font, "Plot " + p.greenhousePlot + ", " + (v.result() == null ? "not solved" : v.result().spots() + " spots"),
                sx, sy + 24, 0xFFAAAAAA);
        g.text(font, "Updated " + DATE.format(new Date(p.updated)), sx, sy + 36, 0xFFAAAAAA);
        if (isActive(p)) g.text(font, "★ Being planted (shown in world)", sx, sy + 48, 0xFFFFD700);
        if (!GardenState.get().greenhousePlots.contains(p.greenhousePlot))
            g.text(font, "Not a greenhouse now (read-only)", sx, sy + 58, 0xFFFF5555);
    }
}
