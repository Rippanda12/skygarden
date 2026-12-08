package dev.rippanda12.skygarden.emi;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.rippanda12.skygarden.Mutations;
import dev.rippanda12.skygarden.SkyGarden;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Garden mutation: the plot layout of neighbouring crops that grows the mutation. */
final class GardenRecipe extends BasicEmiRecipe {
    static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
            Identifier.fromNamespaceAndPath("skygarden", "garden"), EmiStack.of(Items.WHEAT));

    private static final int WIDTH = 160;
    private static final int MAX_LINES = 6;
    private static final int TEXT = 0xFF404040;

    final String mutationId;
    private final String name;
    private final EmiStack[][] grid;
    private final List<Component> info;
    private final Identifier ground;

    private GardenRecipe(String id, String name, String surface, EmiStack[][] grid, List<EmiStack> in,
                         EmiStack out, List<Component> info) {
        super(CATEGORY, Identifier.fromNamespaceAndPath("skygarden", "garden/" + id.toLowerCase(Locale.ROOT)),
                WIDTH, 12 + grid.length * 18);
        this.mutationId = id;
        this.name = name;
        this.grid = grid;
        this.info = info;
        this.ground = groundTexture(surface);
        inputs.addAll(in);
        outputs.add(out);
    }

    /** One recipe per mutation in the bundled garden.json. */
    static List<EmiRecipe> generateAll() {
        List<EmiRecipe> out = new ArrayList<>();
        JsonObject root;
        try (var in = GardenRecipe.class.getResourceAsStream("/assets/skygarden/garden.json")) {
            root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            SkyGarden.LOGGER.error("Could not read garden.json for EMI", e);
            return out;
        }
        Map<String, EmiStack> index = skyEmiIndex();
        JsonObject display = root.has("icons") ? root.getAsJsonObject("icons") : new JsonObject();
        JsonObject effects = root.getAsJsonObject("buffs");
        JsonObject mutations = new JsonObject();
        for (JsonElement el : root.getAsJsonArray("crops"))
            mutations.add(el.getAsJsonObject().get("id").getAsString(), el);
        for (var e : mutations.entrySet()) {
            try {
                String id = e.getKey();
                JsonObject m = e.getValue().getAsJsonObject();
                EmiStack result = stackFor(id, index, display, mutations);
                JsonObject layout = m.getAsJsonObject("plot");
                JsonObject legend = layout.getAsJsonObject("key");
                var rows = layout.getAsJsonArray("map");
                int h = rows.size(), w = 0;
                for (JsonElement r : rows) w = Math.max(w, r.getAsString().length());
                EmiStack[][] grid = new EmiStack[h][w];
                List<EmiStack> in = new ArrayList<>();
                for (int r = 0; r < h; r++) {
                    String row = rows.get(r).getAsString();
                    for (int c = 0; c < w; c++) {
                        char ch = c < row.length() ? row.charAt(c) : '-';
                        EmiStack cell = EmiStack.EMPTY;
                        if (ch == 'X') cell = result;
                        else if (legend.has(String.valueOf(ch))) {
                            cell = stackFor(legend.get(String.valueOf(ch)).getAsString(), index, display, mutations);
                            EmiStack c0 = cell;
                            EmiStack have = in.stream().filter(c0::equals).findFirst().orElse(null);
                            if (have == null) in.add(cell.copy().setAmount(1));
                            else have.setAmount(have.getAmount() + 1);
                        }
                        grid[r][c] = cell;
                    }
                }
                String surface = Mutations.soilText(m);
                out.add(new GardenRecipe(id, m.get("label").getAsString(), surface, grid, in, result,
                        infoLines(m, effects)));
            } catch (Exception ex) {
                SkyGarden.LOGGER.warn("Skipping garden mutation {} in EMI", e.getKey(), ex);
            }
        }
        return out;
    }

    /** SkyEMI's id → stack index (SkyEmiPlugin.indexStacks()), or empty without SkyEMI. */
    @SuppressWarnings("unchecked")
    private static Map<String, EmiStack> skyEmiIndex() {
        if (!FabricLoader.getInstance().isModLoaded("skyemi")) return Map.of();
        try {
            Object m = Class.forName("dev.rippanda12.skyemi.emi.SkyEmiPlugin").getMethod("indexStacks").invoke(null);
            return m instanceof Map<?, ?> map ? (Map<String, EmiStack>) map : Map.of();
        } catch (ReflectiveOperationException | LinkageError e) {
            SkyGarden.LOGGER.warn("Could not read SkyEMI's item stacks; using simple stacks", e);
            return Map.of();
        }
    }

    private static EmiStack stackFor(String id, Map<String, EmiStack> index, JsonObject display, JsonObject mutations) {
        // Vanilla-named crops resolve to the placed block in the repo; prefer the item form.
        EmiStack s = index.get(id + "_ITEM");
        if (s == null) s = index.get(id);
        if (s != null && !s.isEmpty()) return s.copy().setAmount(1);
        ItemStack stack = new ItemStack(Items.PAPER);
        String name = null;
        if (display.has(id)) {
            JsonObject d = display.getAsJsonObject(id);
            var item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(d.get("item").getAsString()));
            if (item.isPresent()) stack = new ItemStack(item.get());
            if (d.has("label")) name = d.get("label").getAsString();
        }
        if (name == null && mutations.has(id)) name = mutations.getAsJsonObject(id).get("label").getAsString();
        if (name == null) name = pretty(id);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(ChatFormatting.WHITE));
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return EmiStack.of(stack);
    }

    private static String pretty(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (!b.isEmpty()) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    private static List<Component> infoLines(JsonObject m, JsonObject effects) {
        List<Component> info = new ArrayList<>();
        StringBuilder head = new StringBuilder("On " + Mutations.soilText(m));
        if (m.has("water") && m.get("water").getAsBoolean()) head.append(", needs water");
        long cost = m.has("price") ? m.get("price").getAsLong() : 0;
        if (cost > 0) head.append(", ").append(String.format("%,d", cost)).append(" coins");
        info.add(Component.literal(head.toString()).withStyle(ChatFormatting.DARK_AQUA));
        for (JsonElement r : m.getAsJsonArray("needs")) {
            JsonObject o = r.getAsJsonObject();
            // Crop counts are already shown by the grid; only notes need text.
            String text = o.has("note") && !o.get("note").isJsonNull() ? o.get("note").getAsString() : "";
            if (!text.isBlank())
                info.add(Component.literal(text).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (m.has("notes") && !m.get("notes").isJsonNull())
            info.add(Component.literal(m.get("notes").getAsString()).withStyle(ChatFormatting.DARK_GRAY));
        if (m.has("buffs")) for (JsonElement e : m.getAsJsonArray("buffs")) {
            JsonObject eff = effects.has(e.getAsString()) ? effects.getAsJsonObject(e.getAsString()) : null;
            if (eff == null) continue;
            info.add(Component.literal(eff.get("label").getAsString() + ": " + eff.get("text").getAsString())
                    .withStyle(eff.get("harmful").getAsBoolean() ? ChatFormatting.RED : ChatFormatting.DARK_GREEN));
        }
        return info;
    }

    private static Identifier groundTexture(String surface) {
        String s = surface == null ? "" : surface.toLowerCase(Locale.ROOT);
        String tex = s.startsWith("farmland") ? "farmland"
                : s.contains("soul sand") ? "soul_sand"
                : s.contains("end stone") ? "end_stone"
                : s.contains("mycelium") ? "mycelium_top"
                : s.contains("sand") ? "sand"
                : "dirt";
        return Identifier.withDefaultNamespace("textures/block/" + tex + ".png");
    }

    private List<FormattedCharSequence> wrapped;

    private List<FormattedCharSequence> wrapped() {
        if (wrapped == null) {
            List<FormattedCharSequence> l = new ArrayList<>();
            for (Component c : info) l.addAll(Minecraft.getInstance().font.split(c, WIDTH));
            wrapped = l;
        }
        return wrapped;
    }

    @Override
    public int getDisplayHeight() {
        return 12 + grid.length * 18 + 4 + Math.min(wrapped().size(), MAX_LINES) * 10;
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        widgets.addText(Component.literal(name), 0, 0, TEXT, false);
        int top = 12;
        int left = grid.length > 0 ? (WIDTH - grid[0].length * 18) / 2 : 0;
        for (int r = 0; r < grid.length; r++) {
            for (int c = 0; c < grid[r].length; c++) {
                var slot = widgets.add(new GroundSlot(grid[r][c], left + c * 18, top + r * 18, ground));
                if (grid[r][c] == outputs.getFirst()) slot.recipeContext(this);
            }
        }
        int y = top + grid.length * 18 + 4;
        List<FormattedCharSequence> lines = wrapped();
        boolean more = lines.size() > MAX_LINES;
        int shown = more ? MAX_LINES - 1 : lines.size();
        for (int i = 0; i < shown; i++) widgets.addText(lines.get(i), 0, y + i * 10, TEXT, false);
        if (more) {
            widgets.addText(Component.literal("+ more (hover)").withStyle(ChatFormatting.DARK_GRAY),
                    0, y + shown * 10, TEXT, false);
            widgets.addTooltipText(info, 0, y, WIDTH, MAX_LINES * 10);
        }
    }

    /** Normal slot frame with the planting surface drawn inside it. */
    private static final class GroundSlot extends SlotWidget {
        private final Identifier ground;

        GroundSlot(EmiIngredient stack, int x, int y, Identifier ground) {
            super(stack, x, y);
            this.ground = ground;
        }

        @Override
        public void drawBackground(GuiGraphicsExtractor draw, int mouseX, int mouseY, float delta) {
            super.drawBackground(draw, mouseX, mouseY, delta);
            var b = getBounds();
            draw.blit(RenderPipelines.GUI_TEXTURED, ground, b.x() + 1, b.y() + 1, 0, 0, 16, 16, 16, 16);
            draw.fill(b.x() + 1, b.y() + 1, b.x() + 17, b.y() + 17, 0x40000000);
        }
    }
}
