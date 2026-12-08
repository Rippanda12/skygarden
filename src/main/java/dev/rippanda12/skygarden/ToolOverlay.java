package dev.rippanda12.skygarden;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Best farming tool for the crop or mutation under the crosshair, drawn as a small HUD box next
 * to the crosshair. Independent of the greenhouse slot labels: greenhouse slots (including head
 * crops on armor stands) are read with GreenhouseScanner directly.
 */
public final class ToolOverlay {
    static final int BEST = 0xFFFFD700;
    static final int UPGRADE = 0xFFFFAA55;
    private static final int TITLE = 0xFFAAAAAA;

    private static List<String> lines = List.of();
    private static String title;

    private ToolOverlay() {}

    public static boolean enabled() {
        return Config.get().toolOverlay;
    }

    public static boolean toggle() {
        Config.get().toolOverlay = !Config.get().toolOverlay;
        Config.save();
        return enabled();
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            lines = List.of();
            title = null;
            if (!enabled() || mc.level == null || !GardenState.inOwnGarden()) return;
            String crop = cropAt(mc);
            if (crop == null) return;
            List<String> out = new ArrayList<>();
            if ("CHLORONITE".equals(crop)) out.add("⛏ Max Mining Fortune");
            else {
                FarmingTools.Pick p = FarmingTools.pick(crop);
                if (p == null) return;
                out.addAll(FarmingTools.lines(p));
            }
            title = GreenhouseOverlay.displayName(crop);
            lines = out;
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("skygarden", "best_tool"), ToolOverlay::render);
    }

    /** Greenhouse id of the slot under the crosshair; null outside the greenhouse. */
    private static String cropAt(Minecraft mc) {
        BlockPos hit = switch (mc.hitResult) {
            case BlockHitResult b when b.getType() == HitResult.Type.BLOCK -> b.getBlockPos();
            case EntityHitResult e -> e.getEntity().blockPosition();
            case null, default -> null;
        };
        if (hit == null) return null;
        int y = GardenPlots.GREENHOUSE_SOIL_Y, n = GardenPlots.GREENHOUSE_SIZE;
        if (hit.getY() >= y && hit.getY() <= y + 2) {
            for (int plot : GardenState.get().greenhousePlots) {
                int c = hit.getX() - GardenPlots.greenhouseX(plot, 0), r = hit.getZ() - GardenPlots.greenhouseZ(plot, 0);
                if (r < 0 || r >= n || c < 0 || c >= n) continue;
                var g = GreenhouseScanner.cached(mc.level, plot);
                return g == null ? null : g[r][c].crop();
            }
        }
        return null; // greenhouse only
    }

    private static void render(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta) {
        if (lines.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) return;
        var font = mc.font;
        int lh = font.lineHeight + 2;
        int x = Config.get().toolX < 0 ? g.guiWidth() / 2 + 12 : Config.get().toolX;
        int y = Config.get().toolY < 0 ? g.guiHeight() / 2 - 6 : Config.get().toolY;
        int w = font.width(title);
        for (String s : lines) w = Math.max(w, font.width(s));
        if (Config.get().toolBg) g.fill(x - 3, y - 3, x + w + 3, y + lh * (lines.size() + 1) + 1, 0xA0000000);
        g.text(font, title, x, y, TITLE);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x, y + lh * (i + 1), i == 0 ? BEST : UPGRADE);
    }
}
