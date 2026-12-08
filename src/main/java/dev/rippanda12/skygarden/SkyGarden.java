package dev.rippanda12.skygarden;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.SharedSuggestionProvider;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SkyGarden implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("skygarden");
    /** /skygarden debug: shows row/column labels and other internals. */
    public static boolean debug;

    @Override
    public void onInitializeClient() {
        UpdateChecker.register();
        Config.migrate();
        GardenState.load();
        Mutations.load();
        Planner.preloadNatives();
        ProfileTracker.register();
        GardenPrompt.register();
        GreenhouseOverlay.register();
        ToolOverlay.register();
        registerEntryPoints();
        if (Config.get().overlay && !GreenhouseOverlay.enabled()) GreenhouseOverlay.toggle();
        if (!Config.get().checklistHud && ChecklistHud.shown()) ChecklistHud.toggle();
        ChecklistHud.register();

        // Configure Plots items arrive after the screen opens, so retry each tick until read.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> gui)) return;
            boolean[] done = {false};
            ScreenEvents.afterTick(screen).register(s -> {
                if (!done[0] && PlotsMenuReader.isPlotsMenu(gui)) done[0] = PlotsMenuReader.read(gui);
            });
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
            for (String name : new String[]{"skygarden", "skygh"}) dispatcher.register(
                ClientCommands.literal(name)
                        .executes(c -> openGui(null))
                        .then(ClientCommands.literal("settings").executes(c -> {
                            Minecraft mc = Minecraft.getInstance();
                            mc.execute(() -> mc.gui.setScreen(new SettingsScreen(null)));
                            return 1;
                        }))
                        .then(ClientCommands.literal("status").executes(SkyGarden::status))
                        .then(ClientCommands.literal("debug").executes(c -> {
                            debug = !debug;
                            say(c, "Debug labels " + (debug ? "on" : "off"));
                            return 1;
                        }))
                        .then(ClientCommands.literal("done").executes(c -> {
                            say(c, Lifecycle.advanceHere());
                            return 1;
                        }))
                        .then(ClientCommands.literal("overlay").executes(c -> {
                            say(c, "Greenhouse slot labels " + (GreenhouseOverlay.toggle() ? "on" : "off"));
                            Config.get().overlay = GreenhouseOverlay.enabled();
                            Config.save();
                            return 1;
                        }))
                        .then(ClientCommands.literal("hud").executes(c -> {
                            Minecraft mc = Minecraft.getInstance();
                            mc.execute(() -> mc.gui.setScreen(new HudEditor()));
                            return 1;
                        }))
                        .then(ClientCommands.literal("tools").executes(c -> {
                            say(c, "Best farming tool labels " + (ToolOverlay.toggle() ? "on" : "off"));
                            return 1;
                        }))
                        .then(ClientCommands.literal("gui")
                                .executes(c -> openGui(null))
                                .then(ClientCommands.argument("mutation", StringArgumentType.word())
                                        .suggests((sctx, b) -> SharedSuggestionProvider.suggest(
                                                dev.rippanda12.skygarden.solver.SolverData.get().mutations.keySet(), b))
                                        .executes(c -> openGui(StringArgumentType.getString(c, "mutation")))))
                        .then(ClientCommands.literal("plan")
                                .then(ClientCommands.literal("clear").executes(c -> {
                                    Planner.clear();
                                    say(c, "Plan cleared.");
                                    return 1;
                                }))
                                .then(ClientCommands.argument("mutation", StringArgumentType.word())
                                        .suggests((sctx, b) -> SharedSuggestionProvider.suggest(
                                                dev.rippanda12.skygarden.solver.SolverData.get().mutations.keySet(), b))
                                        .executes(c -> plan(c, 0, true))
                                        .then(ClientCommands.argument("count", IntegerArgumentType.integer(0, 100))
                                                .executes(c -> plan(c, IntegerArgumentType.getInteger(c, "count"), true))
                                                .then(ClientCommands.literal("fresh")
                                                        .executes(c -> plan(c, IntegerArgumentType.getInteger(c, "count"), false))))))
                        .then(ClientCommands.literal("dump")
                                .executes(c -> dump(c, -1))
                                .then(ClientCommands.argument("plot", IntegerArgumentType.integer(1, 24))
                                        .executes(c -> dump(c, IntegerArgumentType.getInteger(c, "plot"))))));
        });
    }

    private static void registerEntryPoints() {
        KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping("Open greenhouse planner",
                InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(),
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("skygarden", "greenhouse"))));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (key.consumeClick()) if (mc.gui.screen() == null) dev.rippanda12.skygarden.gui.PlannerScreen.open(null);
        });
        // Inventory button in the Garden, top-left next to the AI chat button.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof InventoryScreen inv) || !Config.get().inventoryButton || !GardenState.inOwnGarden()) return;
            Button b = Button.builder(Component.literal("GH"), btn -> dev.rippanda12.skygarden.gui.PlannerScreen.open(null))
                    .bounds(28, 4, 22, 16).tooltip(Tooltip.create(Component.literal("Greenhouse planner"))).build();
            Screens.getWidgets(inv).add(b);
        });
    }

    private static int status(CommandContext<FabricClientCommandSource> c) {
        GardenState.Data d = GardenState.get();
        var p = Minecraft.getInstance().player;
        int here = p == null ? -1 : GardenPlots.plotAt(p.getBlockX(), p.getBlockZ());
        say(c, "Profile: " + (ProfileTracker.profileId() == null ? "unknown (rejoin SkyBlock)" : ProfileTracker.profileId())
                + " | in own Garden: " + GardenState.inOwnGarden()
                + " (sidebar " + GardenState.sidebarSaysGarden() + ", tab " + GardenState.tabSaysGarden() + ")");
        say(c, "Overlay: " + (GreenhouseOverlay.enabled() ? "on" : "off") + " | debug: " + debug);
        say(c, "Scoreboard plot: " + GardenState.currentPlot() + " | plot by position: " + here);
        say(c, "Greenhouse plots: " + (!d.known ? "unknown (open /desk > Configure Plots)" : d.greenhousePlots)
                + " | unlocked plots: " + d.unlockedPlots);
        return 1;
    }

    /** /skygarden plan <mutation> [count|0=max] [fresh]: solve for the greenhouse you're in. */
    private static int plan(CommandContext<FabricClientCommandSource> c, int count, boolean keep) {
        String mutation = Planner.resolveMutation(StringArgumentType.getString(c, "mutation"));
        if (mutation == null) {
            say(c, "Unknown mutation. Use tab completion.");
            return 0;
        }
        var gh = GardenState.get().greenhousePlots;
        int here = GardenState.currentPlot();
        int plot = gh.contains(here) ? here : gh.isEmpty() ? -1 : gh.getFirst();
        var level = Minecraft.getInstance().level;
        if (plot < 0 || level == null) {
            say(c, "No greenhouse known. Open /desk > Configure Plots first.");
            return 0;
        }
        var scan = GreenhouseScanner.cached(level, plot);
        if (scan == null) {
            say(c, "Greenhouse not seen yet: walk to it once so it can be read.");
            return 0;
        }
        Planner.start(plot, scan, mutation, count, keep, 30, msg -> say(c, msg));
        if (!GreenhouseOverlay.enabled()) GreenhouseOverlay.toggle();
        return 1;
    }

    /** Opened on the next tick: the chat screen closes right after a command runs. */
    private static int openGui(String typed) {
        String m = typed == null ? null : Planner.resolveMutation(typed);
        Minecraft.getInstance().execute(() -> dev.rippanda12.skygarden.gui.PlannerScreen.open(m));
        return 1;
    }

    private static int dump(CommandContext<FabricClientCommandSource> c, int plot) {
        if (plot < 0) {
            // Prefer the greenhouse you're standing in, else the first one.
            var gh = GardenState.get().greenhousePlots;
            int here = GardenState.currentPlot();
            plot = gh.contains(here) ? here : gh.isEmpty() ? -1 : gh.getFirst();
        }
        if (plot < 0) plot = GardenState.currentPlot();
        if (plot < 0 || GardenPlots.cell(plot) == null) {
            say(c, "No greenhouse plot known. Open /desk > Configure Plots, or use /skygarden dump <plot>.");
            return 0;
        }
        try {
            for (String line : GreenhouseDump.run(plot)) say(c, line);
        } catch (Exception e) {
            LOGGER.error("Greenhouse dump failed", e);
            say(c, "Dump failed: " + e);
        }
        return 1;
    }

    private static void say(CommandContext<FabricClientCommandSource> c, String msg) {
        c.getSource().sendFeedback(Component.literal("[SkyGarden] " + msg));
    }
}
