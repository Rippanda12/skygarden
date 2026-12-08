package dev.rippanda12.skygarden;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Simple on/off options screen (Mod Menu, /skygarden settings). */
public class SettingsScreen extends Screen {
    private final Screen parent;

    public SettingsScreen(Screen parent) {
        super(Component.literal("SkyGarden Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Config c = Config.get();
        int x = width / 2 - 110, y = height / 4;
        y = toggle(x, y, "Greenhouse overlay", "Slot labels and ghost blocks over your greenhouse",
                GreenhouseOverlay::enabled, v -> { if (GreenhouseOverlay.enabled() != v) GreenhouseOverlay.toggle(); });
        y = toggle(x, y, "Best tool label", "Best farming tool you own for the crop you look at (added to slot labels in the greenhouse)",
                ToolOverlay::enabled, v -> { if (ToolOverlay.enabled() != v) ToolOverlay.toggle(); });
        y = toggle(x, y, "Planting checklist", "Checklist in the top-left corner while a plan is active",
                ChecklistHud::shown, v -> { if (ChecklistHud.shown() != v) ChecklistHud.toggle(); });
        y = toggle(x, y, "Inventory \"GH\" button", "Planner button in your inventory while in the Garden (reopen inventory)",
                () -> c.inventoryButton, v -> c.inventoryButton = v);
        y = toggle(x, y, "Garden layout reminder", "Chat reminder to open /desk when your plots are unknown",
                () -> c.layoutPrompt, v -> c.layoutPrompt = v);
        y = toggle(x, y, "Debug labels", "Row/column labels and other internals (not saved)",
                () -> SkyGarden.debug, v -> SkyGarden.debug = v);
        y += 8;
        addRenderableWidget(Button.builder(Component.literal("Open planner"), b -> dev.rippanda12.skygarden.gui.PlannerScreen.open(null))
                .bounds(x, y, 108, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 112, y, 108, 20).build());
    }

    private int toggle(int x, int y, String label, String tip, Supplier<Boolean> get, Consumer<Boolean> set) {
        Button[] b = new Button[1];
        b[0] = Button.builder(text(label, get.get()), btn -> {
            set.accept(!get.get());
            Config.get().overlay = GreenhouseOverlay.enabled();
            Config.get().checklistHud = ChecklistHud.shown();
            Config.save();
            btn.setMessage(text(label, get.get()));
        }).bounds(x, y, 220, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(tip))).build();
        addRenderableWidget(b[0]);
        return y + 24;
    }

    private static Component text(String label, boolean on) {
        return Component.literal(label + ": " + (on ? "§aOn" : "§cOff"));
    }

    @Override
    public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        g.centeredText(font, title, width / 2, height / 4 - 20, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        Config.save();
        minecraft.gui.setScreen(parent);
    }
}
