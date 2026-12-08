package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.ItemCounts;
import dev.rippanda12.skygarden.solver.SolverData;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Step 1: click the mutation you want. */
final class PickTab implements PlannerScreen.TabView {
    private static final int COLS = 22, ROWS = 10, SLOT = 18;
    private static String query = "";
    private PlannerScreen s;
    private EditBox search;
    private int gx, gy, scroll;

    @Override
    public void init(PlannerScreen screen) {
        s = screen;
        gx = s.left + (PlannerScreen.PANEL_W - COLS * SLOT) / 2;
        gy = s.top + 46;
        search = new EditBox(Minecraft.getInstance().font, gx, s.top + 26, COLS * SLOT, 16, Component.literal("Search"));
        search.setHint(Component.literal("Search mutations…").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(t -> { query = t; scroll = 0; });
        s.add(search);
        s.setFocused(search);
    }

    private List<String> list() {
        String q = query.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String n : SolverData.get().mutations.keySet())
            if (n.contains(q) || MutationPicker.label(n).toLowerCase(Locale.ROOT).contains(q)) out.add(n);
        return out;
    }

    private int at(double mx, double my) {
        if (mx < gx || my < gy) return -1;
        int c = (int) ((mx - gx) / SLOT), r = (int) ((my - gy) / SLOT);
        if (c >= COLS || r >= ROWS) return -1;
        int i = (scroll + r) * COLS + c;
        return i < list().size() ? i : -1;
    }

    @Override
    public boolean click(double x, double y, int button) {
        int i = at(x, y);
        if (i < 0) return false;
        PlanTab.setTarget(list().get(i));
        s.switchTab(PlannerScreen.Tab.NEED);
        return true;
    }

    @Override
    public boolean scroll(double x, double y, double dy) {
        int rows = (list().size() + COLS - 1) / COLS;
        scroll = Math.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, rows - ROWS));
        return true;
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mx, int my) {
        Font font = Minecraft.getInstance().font;
        List<String> l = list();
        int hover = at(mx, my);
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                int x = gx + c * SLOT, y = gy + r * SLOT, i = (scroll + r) * COLS + c;
                g.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0xFF2A2A2A);
                if (i >= l.size()) continue;
                g.item(CropIcons.icon(l.get(i)), x + 1, y + 1);
                if (ItemCounts.have(l.get(i)) > 0) g.fill(x + SLOT - 5, y + 1, x + SLOT - 2, y + 4, 0xFF55FF55);
                if (i == hover) g.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0x60FFFFFF);
            }
        g.centeredText(font, Component.literal("Click what you want to grow"), s.left + PlannerScreen.PANEL_W / 2,
                gy + ROWS * SLOT + 6, 0xFFFFD700);
        g.centeredText(font, Component.literal("green dot = you already have some"), s.left + PlannerScreen.PANEL_W / 2,
                gy + ROWS * SLOT + 17, 0xFF888888);
        if (hover >= 0) {
            String n = l.get(hover);
            List<Component> t = new ArrayList<>();
            t.add(Component.literal(MutationPicker.label(n)));
            for (var req : SolverData.get().mutations.get(n).requirements())
                t.add(Component.literal(" " + req.count() + "× " + MutationPicker.label(req.crop())).withStyle(ChatFormatting.GRAY));
            g.setTooltipForNextFrame(font, t, java.util.Optional.empty(), mx, my);
        }
    }
}
