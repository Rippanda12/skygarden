package dev.rippanda12.skygarden.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * Whole-number slider drawn like SkyHanni's (MoulConfig) settings sliders: dark rounded track,
 * lighter filled part, notches per step, green knob, value box on the right. Drawn with fills.
 */
final class MoulSlider extends AbstractWidget {
    private static final int BORDER = 0xFF151517, SHADOW = 0xFF09090B, ON = 0xFF353535, OFF = 0xFF282828,
            KNOB_RING = 0xFF33984B, KNOB = 0xFF5AC54F, BOX_W = 26;
    private final int min, max;
    private final IntConsumer onRelease;
    private final IntFunction<String> format;
    private int value;

    MoulSlider(int x, int y, int w, int min, int max, int value, IntFunction<String> format, IntConsumer onRelease) {
        super(x, y, w, 16, Component.empty());
        this.min = min;
        this.max = max;
        this.value = Math.clamp(value, min, max);
        this.format = format;
        this.onRelease = onRelease;
    }

    private int trackW() {
        return getWidth() - BOX_W - 4;
    }

    private void setFromMouse(double mx) {
        double t = (mx - getX() - 4) / (trackW() - 8);
        value = Math.clamp(min + (int) Math.round(t * (max - min)), min, max);
    }

    @Override
    public void onClick(MouseButtonEvent e, boolean doubleClick) {
        if (e.x() < getX() + trackW()) setFromMouse(e.x());
    }

    @Override
    protected void onDrag(MouseButtonEvent e, double dx, double dy) {
        setFromMouse(e.x());
    }

    @Override
    public void onRelease(MouseButtonEvent e) {
        onRelease.accept(value);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        int x = getX(), y = getY(), w = trackW();
        int knobX = x + 4 + (int) Math.round((double) (value - min) / Math.max(1, max - min) * (w - 8)) - 4;
        // Track: border, fill (lighter left of the knob), bottom shadow.
        g.fill(x, y + 4, x + w, y + 5, BORDER);
        g.fill(x, y + 10, x + w, y + 11, BORDER);
        g.fill(x, y + 11, x + w, y + 12, SHADOW);
        g.fill(x, y + 5, x + 1, y + 10, BORDER);
        g.fill(x + w - 1, y + 5, x + w, y + 10, BORDER);
        g.fill(x + 1, y + 5, knobX + 4, y + 10, ON);
        g.fill(knobX + 4, y + 5, x + w - 1, y + 10, OFF);
        // Notches, one per step when there's room.
        int steps = max - min;
        if (steps > 0 && (w - 8) / steps >= 4)
            for (int i = 0; i <= steps; i++) {
                int nx = x + 4 + (int) Math.round((double) i / steps * (w - 8)) - 1;
                g.fill(nx, y + 6, nx + 2, y + 9, nx < knobX ? OFF : ON);
            }
        // Knob.
        g.fill(knobX + 1, y, knobX + 7, y + 15, BORDER);
        g.fill(knobX + 1, y + 15, knobX + 7, y + 16, SHADOW);
        g.fill(knobX + 2, y + 1, knobX + 6, y + 14, KNOB_RING);
        g.fill(knobX + 3, y + 2, knobX + 5, y + 13, isHovered() ? 0xFF7FE070 : KNOB);
        // Value box.
        int bx = x + getWidth() - BOX_W;
        g.fill(bx, y + 1, bx + BOX_W, y + 15, BORDER);
        g.fill(bx + 1, y + 2, bx + BOX_W - 1, y + 14, OFF);
        var font = Minecraft.getInstance().font;
        String s = format.apply(value);
        g.text(font, s, bx + (BOX_W - font.width(s)) / 2, y + 4, 0xFFFFFFFF);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        out.add(NarratedElementType.TITLE, Component.literal(format.apply(value)));
    }
}
