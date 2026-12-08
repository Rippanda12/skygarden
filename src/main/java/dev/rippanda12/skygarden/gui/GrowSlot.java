package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.plan.CellState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** One greenhouse cell drawn as an EMI-style slot: soil texture, crop icon, state tint and markers. */
public final class GrowSlot {
    public static final int SIZE = 18;

    private final int x, y;
    private Identifier soil;
    private ItemStack icon = ItemStack.EMPTY;
    private CellState state = CellState.EMPTY;
    private boolean userLocked, blocked, soilWarn;
    private List<Component> tooltip = List.of();

    public GrowSlot(int x, int y) {
        this.x = x;
        this.y = y;
    }

    /**
     * @param soilBlock block id path under the cell ("farmland", "soul_sand", "podzol"...)
     * @param iconName  SkyShards name of what to draw, or null
     */
    public void set(String soilBlock, String iconName, CellState state, boolean userLocked, boolean blocked,
                    List<Component> tooltip) {
        this.soil = soilTexture(soilBlock);
        this.icon = CropIcons.icon(iconName);
        this.state = state;
        this.userLocked = userLocked;
        this.blocked = blocked;
        this.tooltip = tooltip;
    }

    /** Same soil mapping as skyemi's garden recipe view. */
    static Identifier soilTexture(String block) {
        String s = block == null ? "" : block;
        String tex = s.startsWith("farmland") ? "farmland"
                : s.contains("soul_sand") ? "soul_sand"
                : s.contains("end_stone") ? "end_stone"
                : s.contains("mycelium") ? "mycelium_top"
                : s.contains("sand") ? "sand"
                : "dirt";
        return Identifier.withDefaultNamespace("textures/block/" + tex + ".png");
    }

    /** Orange bar along the bottom: the soil under this cell must change. */
    public void soilWarn(boolean warn) {
        this.soilWarn = warn;
    }

    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        // Vanilla slot frame.
        g.fill(x, y, x + SIZE, y + SIZE, 0xFF8B8B8B);
        g.fill(x, y, x + SIZE - 1, y + 1, 0xFF373737);
        g.fill(x, y, x + 1, y + SIZE - 1, 0xFF373737);
        g.fill(x + 1, y + SIZE - 1, x + SIZE, y + SIZE, 0xFFFFFFFF);
        g.fill(x + SIZE - 1, y + 1, x + SIZE, y + SIZE, 0xFFFFFFFF);
        if (state == CellState.LOCKED) {
            g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, 0xC0303030);
            return;
        }
        g.blit(RenderPipelines.GUI_TEXTURED, soil, x + 1, y + 1, 0, 0, 16, 16, 16, 16);
        int tint = switch (state) {
            case KEEP -> 0x6055FF55;
            case PLANT -> 0x60FFFF55;
            case CLEAR -> 0x60FF5555;
            case MUTATION -> 0x60AA55FF;
            default -> 0x30000000;
        };
        g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, tint);
        if (state == CellState.SPOT) dashedBorder(g, 0xFFAA55FF);
        if (!icon.isEmpty()) g.item(icon, x + 1, y + 1);
        if (soilWarn) g.fill(x + 1, y + SIZE - 4, x + SIZE - 1, y + SIZE - 1, 0xFFFF9900);
        if (userLocked) { // small padlock mark, top-right
            g.fill(x + SIZE - 6, y + 2, x + SIZE - 2, y + 6, 0xFFFFD700);
            g.fill(x + SIZE - 5, y + 1, x + SIZE - 3, y + 3, 0xFFFFD700);
        }
        if (blocked) { // dark X
            for (int i = 2; i < SIZE - 2; i++) {
                g.fill(x + i, y + i, x + i + 1, y + i + 1, 0xFF202020);
                g.fill(x + SIZE - 1 - i, y + i, x + SIZE - i, y + i + 1, 0xFF202020);
            }
        }
        if (isMouseOver(mouseX, mouseY)) {
            g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, 0x40FFFFFF);
            if (!tooltip.isEmpty())
                g.setTooltipForNextFrame(Minecraft.getInstance().font, tooltip, java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    private void dashedBorder(GuiGraphicsExtractor g, int color) {
        for (int i = 1; i < SIZE - 1; i += 3) {
            g.fill(x + i, y + 1, x + i + 2, y + 2, color);
            g.fill(x + i, y + SIZE - 2, x + i + 2, y + SIZE - 1, color);
            g.fill(x + 1, y + i, x + 2, y + i + 2, color);
            g.fill(x + SIZE - 2, y + i, x + SIZE - 1, y + i + 2, color);
        }
    }

    public boolean isMouseOver(double mx, double my) {
        return mx >= x && my >= y && mx < x + SIZE && my < y + SIZE;
    }
}
