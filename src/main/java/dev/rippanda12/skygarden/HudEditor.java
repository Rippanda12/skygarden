package dev.rippanda12.skygarden;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** /skygarden hud: drag the checklist and best-tool boxes, toggle their backgrounds. */
public class HudEditor extends Screen {
    private static final int CW = 202, CH = 44, TW = 190, TH = 36;
    private int dragging = -1;
    private double offX, offY;

    public HudEditor() {
        super(Component.literal("SkyGarden HUD"));
    }

    @Override
    protected void init() {
        int x = width / 2 - 155, y = height - 28;
        addRenderableWidget(Button.builder(bgText("Checklist", Config.get().checklistBg), b -> {
            Config.get().checklistBg = !Config.get().checklistBg;
            b.setMessage(bgText("Checklist", Config.get().checklistBg));
        }).bounds(x, y, 100, 20).build());
        addRenderableWidget(Button.builder(bgText("Tool", Config.get().toolBg), b -> {
            Config.get().toolBg = !Config.get().toolBg;
            b.setMessage(bgText("Tool", Config.get().toolBg));
        }).bounds(x + 105, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
            Config c = Config.get();
            c.checklistX = 4; c.checklistY = 40; c.toolX = -1; c.toolY = -1;
            c.checklistBg = true; c.toolBg = true;
            rebuildWidgets();
        }).bounds(x + 210, y, 50, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 265, y, 50, 20).build());
    }

    private static Component bgText(String what, boolean on) {
        return Component.literal(what + " bg: " + (on ? "on" : "off"));
    }

    private int toolX() { return Config.get().toolX < 0 ? width / 2 + 12 : Config.get().toolX; }
    private int toolY() { return Config.get().toolY < 0 ? height / 2 - 6 : Config.get().toolY; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        Config c = Config.get();
        box(g, c.checklistX, c.checklistY, CW, CH, c.checklistBg, "Planting checklist", "☐ Plant Wheat ×4", 0xFFFFD700);
        box(g, toolX(), toolY(), TW, TH, c.toolBg, "Best tool", "⚒ Melon Dicer Mk. III  148 ☘", 0xFFFFD700);
        g.centeredText(font, "Drag the boxes. Tool box: Reset puts it back by the crosshair.", width / 2, 8, 0xFFFFFFFF);
    }

    private void box(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean bg, String title, String line, int color) {
        g.fill(x - 3, y - 3, x + w, y + h, bg ? 0xA0000000 : 0x30FFFFFF);
        g.text(font, title, x, y, 0xFFAAAAAA);
        g.text(font, line, x, y + 11, color);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (super.mouseClicked(e, doubleClick)) return true;
        Config c = Config.get();
        if (in(e.x(), e.y(), toolX(), toolY(), TW, TH)) { dragging = 1; offX = e.x() - toolX(); offY = e.y() - toolY(); return true; }
        if (in(e.x(), e.y(), c.checklistX, c.checklistY, CW, CH)) { dragging = 0; offX = e.x() - c.checklistX; offY = e.y() - c.checklistY; return true; }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (dragging < 0) return super.mouseDragged(e, dx, dy);
        int x = (int) Math.max(3, Math.min(width - 20, e.x() - offX)), y = (int) Math.max(3, Math.min(height - 20, e.y() - offY));
        if (dragging == 0) { Config.get().checklistX = x; Config.get().checklistY = y; }
        else { Config.get().toolX = x; Config.get().toolY = y; }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        dragging = -1;
        return super.mouseReleased(e);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x - 3 && mx <= x + w && my >= y - 3 && my <= y + h;
    }

    @Override
    public void onClose() {
        Config.save();
        super.onClose();
    }
}
