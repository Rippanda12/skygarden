package dev.rippanda12.skygarden;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Top-left checklist while standing in a greenhouse that has a plan. With chat open, clicking a
 * "Plant" line runs /gfs for what is still missing.
 */
public final class ChecklistHud {
    private static int X = 4, Y = 40;
    private static final int LINE = 10;
    private static List<Guidance.Task> tasks = List.of();
    private static String title;
    private static boolean hidden;
    private static String harvestLine = "";
    /** Set while the plan is growing: {grown, total} spots. */
    private static int[] growing;

    private ChecklistHud() {}

    public static boolean shown() {
        return !hidden;
    }

    public static boolean toggle() {
        hidden = !hidden;
        return !hidden;
    }

    public static List<Guidance.Task> tasks() {
        return tasks;
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null || mc.player.tickCount % 20 != 0) return;
            tasks = List.of();
            title = null;
            growing = null;
            if (hidden || !GardenState.inOwnGarden()) return;
            int plot = GardenState.currentPlot();
            if (!GardenState.get().greenhousePlots.contains(plot)) return;
            Planner.Plan plan = Planner.forPlot(plot);
            if (plan == null) return;
            var g = GreenhouseScanner.cached(mc.level, plot);
            if (g == null) return;
            var saved = Lifecycle.active(plot);
            if (saved.isPresent() && "growing".equals(Lifecycle.stage(saved.get()))) {
                growing = Lifecycle.spots(plan, g);
                Lifecycle.track(saved.get(), plan, g);
                var tv = saved.get().latest();
                harvestLine = "Harvested: " + saved.get().harvested
                        + (tv == null || tv.target() == null || tv.target().maximize() ? " (max: until they decay)"
                        : "/" + tv.target().count());
                title = "Growing (plot " + plot + ")";
                return;
            }
            tasks = Guidance.tasks(plan, g);
            title = "Planting (plot " + plot + ")";
            Lifecycle.checkPlanted(plot, tasks.stream().allMatch(Guidance.Task::finished));
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("skygarden", "checklist"), ChecklistHud::render);
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> {
                String cmd = commandAt(e.x(), e.y());
                if (cmd == null) return true;
                var conn = Minecraft.getInstance().getConnection();
                if (conn != null) conn.sendCommand(cmd);
                return false;
            });
        });
    }

    private static List<Guidance.Task> visible() {
        List<Guidance.Task> out = new ArrayList<>();
        for (Guidance.Task t : tasks) if (!t.finished()) out.add(t);
        return out;
    }

    private static String commandAt(double x, double y) {
        if (title == null) return null;
        X = Config.get().checklistX;
        Y = Config.get().checklistY;
        if (growing != null || visible().isEmpty()) {
            int h = LINE * (growing != null ? 4 : 3) + 4;
            return x >= X && x <= X + 200 && y >= Y && y <= Y + h ? "skygh done" : null;
        }
        List<Guidance.Task> v = visible();
        int i = (int) Math.floor((y - (Y + LINE)) / LINE);
        if (x < X || x > X + 200 || i < 0 || i >= v.size()) return null;
        return Guidance.gfs(v.get(i));
    }

    private static void render(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta) {
        if (title == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof HudEditor) return;
        X = Config.get().checklistX;
        Y = Config.get().checklistY;
        var font = mc.font;
        List<Guidance.Task> v = visible();
        boolean chat = mc.gui.screen() instanceof ChatScreen;
        if (growing != null) {
            bg(g, X - 2, Y - 2, X + 200, Y + LINE * 4 + 4, 0x90000000);
            g.text(font, title, X, Y, 0xFFFFD700);
            g.text(font, "Mutations grown: " + growing[0] + "/" + growing[1], X, Y + LINE,
                    growing[0] >= growing[1] ? 0xFF55FF55 : 0xFFCC99FF);
            g.text(font, harvestLine, X, Y + LINE * 2, 0xFF55FFFF);
            g.text(font, chat ? "[click: finish]" : "Done? /skygarden done", X, Y + LINE * 3, 0xFFAAAAAA);
            return;
        }
        int h = LINE * (v.size() + 1) + 4;
        bg(g, X - 2, Y - 2, X + 200, Y + h, 0x90000000);
        g.text(font, title, X, Y, 0xFFFFD700);
        if (v.isEmpty()) {
            g.text(font, "✔ All planted", X, Y + LINE, 0xFF55FF55);
            bg(g, X - 2, Y + h - 2, X + 200, Y + h + LINE, 0x90000000);
            g.text(font, chat ? "[click: done planting]" : "/skygarden done to start growing", X, Y + LINE * 2, 0xFFAAAAAA);
            return;
        }
        for (int i = 0; i < v.size(); i++) {
            Guidance.Task t = v.get(i);
            int color = switch (t.kind()) {
                case SOIL -> 0xFFFF9900;
                case CLEAR -> 0xFFFF5555;
                case PLANT -> 0xFFFFFF55;
            };
            String s = "☐ " + Guidance.label(t) + (chat && Guidance.gfs(t) != null ? "  [click: /gfs]" : "");
            g.text(font, s, X, Y + LINE * (i + 1), color);
        }
    }

    private static void bg(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
        if (Config.get().checklistBg) g.fill(x0, y0, x1, y1, color);
    }
}
