package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.GreenhouseOverlay;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.solver.SolverData;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** An EMI-style grid of item icons with a search box; clicking one picks it and returns to the parent. */
public final class MutationPicker extends Screen {
    private static final int COLS = 12, ROWS = 6, SLOT = 18;

    private final Screen parent;
    private final List<String> names;
    private final Consumer<String> onPick;
    private EditBox search;
    private int scroll, gx, gy;

    public MutationPicker(Screen parent, String title, List<String> names, Consumer<String> onPick) {
        super(Component.literal(title));
        this.parent = parent;
        this.names = names;
        this.onPick = onPick;
    }

    private List<String> filtered() {
        String q = search == null ? "" : search.getValue().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String n : names)
            if (n.contains(q) || label(n).toLowerCase(Locale.ROOT).contains(q)) out.add(n);
        return out;
    }

    static String label(String name) {
        return GreenhouseOverlay.displayName(Planner.fromSolver(name));
    }

    @Override
    protected void init() {
        CropIcons.clearCache();
        gx = width / 2 - COLS * SLOT / 2;
        gy = 52;
        String q = search == null ? "" : search.getValue();
        search = new EditBox(font, gx, 30, COLS * SLOT, 16, Component.literal("Search"));
        search.setValue(q);
        search.setResponder(s -> scroll = 0);
        addRenderableWidget(search);
        setInitialFocus(search);
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> minecraft.gui.setScreen(parent))
                .bounds(gx, gy + ROWS * SLOT + 6, COLS * SLOT, 18).build());
    }

    private int indexAt(double mx, double my) {
        int c = (int) Math.floor((mx - gx) / SLOT), r = (int) Math.floor((my - gy) / SLOT);
        if (mx < gx || my < gy || c >= COLS || r >= ROWS) return -1;
        int i = (scroll + r) * COLS + c;
        return i < filtered().size() ? i : -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        int i = indexAt(e.x(), e.y());
        if (i >= 0) {
            onPick.accept(filtered().get(i));
            if (minecraft.gui.screen() == this) minecraft.gui.setScreen(parent);
            return true;
        }
        return super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int rows = (filtered().size() + COLS - 1) / COLS;
        scroll = Math.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, rows - ROWS));
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.centeredText(font, title, width / 2, 16, 0xFFFFFFFF);
        List<String> list = filtered();
        int hover = indexAt(mouseX, mouseY);
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int x = gx + c * SLOT, y = gy + r * SLOT, i = (scroll + r) * COLS + c;
                g.fill(x, y, x + SLOT, y + SLOT, 0xFF8B8B8B);
                g.fill(x, y, x + SLOT - 1, y + 1, 0xFF373737);
                g.fill(x, y, x + 1, y + SLOT - 1, 0xFF373737);
                g.fill(x + 1, y + SLOT - 1, x + SLOT, y + SLOT, 0xFFFFFFFF);
                g.fill(x + SLOT - 1, y + 1, x + SLOT, y + SLOT, 0xFFFFFFFF);
                if (i >= list.size()) continue;
                g.item(CropIcons.icon(list.get(i)), x + 1, y + 1);
                if (i == hover) g.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x80FFFFFF);
            }
        }
        if (hover >= 0) g.setTooltipForNextFrame(font, tooltip(list.get(hover)), java.util.Optional.empty(), mouseX, mouseY);
    }

    private static List<Component> tooltip(String name) {
        List<Component> t = new ArrayList<>();
        t.add(Component.literal(label(name)));
        var m = SolverData.get().mutations.get(name);
        if (m != null) {
            t.add(Component.literal("Soil: " + m.ground().replace('_', ' ')).withStyle(ChatFormatting.GRAY));
            for (var req : m.requirements())
                t.add(Component.literal(" " + req.count() + "x " + label(req.crop())).withStyle(ChatFormatting.DARK_GRAY));
        } else {
            var c = SolverData.get().crops.get(name);
            if (c != null) t.add(Component.literal("Soil: " + c.ground().replace('_', ' ')).withStyle(ChatFormatting.GRAY));
        }
        return t;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
