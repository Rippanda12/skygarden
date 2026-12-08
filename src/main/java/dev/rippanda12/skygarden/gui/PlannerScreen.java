package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.GardenState;
import dev.rippanda12.skygarden.GreenhouseScanner;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** The greenhouse planner: tabs across the top, each tab draws its own content. */
public final class PlannerScreen extends Screen {
    /** The five steps in order, then two side pages. */
    public enum Tab { PICK, NEED, LAYOUT, PLANT, GROW, GARDEN, SAVED }

    /** What a tab provides to the screen. */
    interface TabView {
        void init(PlannerScreen s);

        void render(GuiGraphicsExtractor g, int mouseX, int mouseY);

        default void tick() { }

        default boolean click(double x, double y, int button) {
            return false;
        }

        default boolean drag(double x, double y, int button) {
            return false;
        }

        default boolean scroll(double x, double y, double dy) {
            return false;
        }
    }

    public static final int PANEL_W = 420, PANEL_H = 262;

    private Tab tab;
    private TabView view;
    int left, top;
    private String status = "";
    private long statusUntil;

    public PlannerScreen(Tab tab) {
        super(Component.literal("Greenhouse planner"));
        this.tab = tab;
    }

    /** Opens on the Plan tab; a mutation (SkyShards name) becomes the draft's target. */
    public static void open(String mutationOrNull) {
        Minecraft mc = Minecraft.getInstance();
        if (GardenState.get().greenhousePlots.isEmpty()) {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal(
                    "[SkyGarden] No greenhouse known yet. Open /desk > Configure Plots first.").withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (mutationOrNull != null) PlanTab.setTarget(mutationOrNull);
        mc.gui.setScreen(new PlannerScreen(mutationOrNull != null ? Tab.NEED : resume()));
    }

    /** Where to pick up: planting/growing a greenhouse, else a solved layout, else step 1. */
    static Tab resume() {
        var p = dev.rippanda12.skygarden.Lifecycle.active(defaultPlot());
        if (p.isPresent()) return "growing".equals(dev.rippanda12.skygarden.Lifecycle.stage(p.get())) ? Tab.GROW : Tab.PLANT;
        var d = dev.rippanda12.skygarden.Planner.session();
        return d != null && d.result != null ? Tab.LAYOUT : Tab.PICK;
    }

    /** The greenhouse to show: the one you stand in, else the first known. */
    static int defaultPlot() {
        var gh = GardenState.get().greenhousePlots;
        int here = GardenState.currentPlot();
        return gh.contains(here) ? here : gh.isEmpty() ? -1 : gh.getFirst();
    }

    static GreenhouseScanner.Slot[][] scan(int plot) {
        var level = Minecraft.getInstance().level;
        return level == null || plot < 0 ? null : GreenhouseScanner.cached(level, plot);
    }

    @Override
    protected void init() {
        CropIcons.clearCache();
        left = (width - PANEL_W) / 2;
        top = (height - PANEL_H) / 2;
        int x = left + 4;
        boolean hasTarget = dev.rippanda12.skygarden.Planner.session() != null;
        var active = dev.rippanda12.skygarden.Lifecycle.active(defaultPlot());
        for (Tab t : new Tab[]{Tab.PICK, Tab.NEED, Tab.LAYOUT, Tab.PLANT, Tab.GROW}) {
            String label = (t.ordinal() + 1) + " " + switch (t) {
                case PICK -> "Pick";
                case NEED -> "Need";
                case LAYOUT -> "Layout";
                case PLANT -> "Plant";
                default -> "Grow";
            };
            boolean reachable = switch (t) {
                case PICK -> true;
                case NEED, LAYOUT -> hasTarget;
                default -> active.isPresent();
            };
            Button b = Button.builder(Component.literal(t == tab ? "▶ " + label : label), btn -> switchTab(t))
                    .bounds(x, top + 4, 62, 16).build();
            b.active = t != tab && reachable;
            addRenderableWidget(b);
            x += 64;
        }
        Button garden = addRenderableWidget(Button.builder(Component.literal("Garden"), btn -> switchTab(Tab.GARDEN))
                .bounds(left + PANEL_W - 98, top + 4, 46, 16).build());
        garden.active = tab != Tab.GARDEN;
        Button saved = addRenderableWidget(Button.builder(Component.literal("Saved"), btn -> switchTab(Tab.SAVED))
                .bounds(left + PANEL_W - 50, top + 4, 46, 16).build());
        saved.active = tab != Tab.SAVED;
        view = switch (tab) {
            case PICK -> new PickTab();
            case NEED -> new NeedTab();
            case LAYOUT -> new PlanTab();
            case PLANT, GROW -> new ChecklistTab();
            case GARDEN -> new GardenTab();
            case SAVED -> new SavedPlansTab();
        };
        view.init(this);
    }

    public void switchTab(Tab t) {
        tab = t;
        rebuildWidgets();
    }

    /** Lets tabs add buttons and fields. */
    <T extends AbstractWidget> T add(T widget) {
        return addRenderableWidget(widget);
    }

    void refresh() {
        rebuildWidgets();
    }

    /** One-line message at the bottom of the panel for a few seconds. */
    void toast(String msg) {
        status = msg;
        statusUntil = System.currentTimeMillis() + 5000;
    }

    @Override
    public void tick() {
        if (view != null) view.tick();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(left, top, left + PANEL_W, top + PANEL_H, 0xE0101010);
        g.outline(left, top, PANEL_W, PANEL_H, 0xFF555555);
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (view != null) view.render(g, mouseX, mouseY);
        if (System.currentTimeMillis() < statusUntil)
            g.text(font, status, left + 6, top + PANEL_H - 11, 0xFFFFFF55);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (super.mouseClicked(e, doubleClick)) return true;
        return view != null && view.click(e.x(), e.y(), e.button());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (view != null && view.drag(e.x(), e.y(), e.button())) return true;
        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (view != null && view.scroll(x, y, dy)) return true;
        return super.mouseScrolled(x, y, dx, dy);
    }

    /** An estimate finished: redraw the Need step if it's showing. */
    public void refreshNeed() {
        if (tab == Tab.NEED) rebuildWidgets();
    }

    Tab tab() {
        return tab;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Committing a plan is pointless if its world labels are hidden, so turn them on. */
    static void showOverlay() {
        if (!dev.rippanda12.skygarden.GreenhouseOverlay.enabled()) dev.rippanda12.skygarden.GreenhouseOverlay.toggle();
    }

    /** Required ground (SkyShards "ground") of a crop or mutation, or null. */
    static String groundOf(String name) {
        var data = dev.rippanda12.skygarden.solver.SolverData.get();
        if (name == null) return null;
        if (data.crops.containsKey(name)) return data.crops.get(name).ground();
        if (data.mutations.containsKey(name)) return data.mutations.get(name).ground();
        return null;
    }

    static boolean soilOk(String soil, String ground) {
        return ground == null || soil != null && soil.startsWith(ground);
    }

    static Component line(String s, ChatFormatting f) {
        return Component.literal(s).withStyle(f);
    }

    static List<Component> lines(String... s) {
        return java.util.Arrays.stream(s).map(x -> (Component) Component.literal(x)).toList();
    }
}
