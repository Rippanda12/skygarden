package dev.rippanda12.skygarden;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ranks the farming tools you own for one crop. Owned = inventory plus SkyStorage's remembered
 * ender chest and backpack pages (read by reflection, optional). Score = "Farming Fortune" plus the
 * crop's own "<Crop> Fortune" line from each tool's lore, so reforges, enchants and tool levels count.
 * The crop's dedicated tool family (Euclid's hoe for wheat, Melon Dicer for melons...) is the
 * "best you could get": Mk. III of it, if you don't hold that already.
 */
public final class FarmingTools {
    /** fortuneName = the lore stat ("Melon Slice Fortune"), family = item id prefix, best = top tier. */
    public record Crop(String fortuneName, String family, String bestId, String bestName) {}

    public record Owned(String name, double score, String where, boolean dedicated, int tier) {}

    public record Pick(Crop crop, Owned best, String upgrade) {}

    private static final Crop WHEAT = theoretical("Wheat", "WHEAT", "Euclid's Wheat Hoe");
    private static final Crop CARROT = theoretical("Carrot", "CARROT", "Gauss Carrot Hoe");
    private static final Crop POTATO = theoretical("Potato", "POTATO", "Pythagorean Potato Hoe");
    private static final Crop WART = theoretical("Nether Wart", "WARTS", "Newton Nether Wart Hoe");
    private static final Crop CANE = theoretical("Sugar Cane", "CANE", "Turing Sugar Cane Hoe");
    private static final Crop SUNFLOWER = theoretical("Sunflower", "SUNFLOWER", "Eclipse Hoe");
    private static final Crop MOONFLOWER = theoretical("Moonflower", "SUNFLOWER", "Eclipse Hoe");
    private static final Crop ROSE = theoretical("Wild Rose", "WILD_ROSE", "Wild Rose Hoe");
    private static final Crop MELON = mk("Melon Slice", "MELON_DICER", "Melon Dicer");
    private static final Crop PUMPKIN = mk("Pumpkin", "PUMPKIN_DICER", "Pumpkin Dicer");
    private static final Crop COCOA = mk("Cocoa Beans", "COCO_CHOPPER", "Cocoa Chopper");
    private static final Crop CACTUS = mk("Cactus", "CACTUS_KNIFE", "Cactus Knife");
    private static final Crop MUSHROOM = mk("Mushroom", "FUNGI_CUTTER", "Fungi Cutter");

    /** Greenhouse scanner ids (garden.json names) and vanilla block ids. */
    private static final Map<String, Crop> CROPS = Map.ofEntries(
            Map.entry("SEEDS", WHEAT), Map.entry("wheat", WHEAT),
            Map.entry("CARROT", CARROT), Map.entry("carrots", CARROT),
            Map.entry("POTATO", POTATO), Map.entry("potatoes", POTATO),
            Map.entry("NETHER_STALK", WART), Map.entry("nether_wart", WART),
            Map.entry("SUGAR_CANE", CANE), Map.entry("sugar_cane", CANE),
            Map.entry("DOUBLE_PLANT", SUNFLOWER), Map.entry("sunflower", SUNFLOWER),
            Map.entry("MOONFLOWER", MOONFLOWER),
            Map.entry("WILD_ROSE", ROSE), Map.entry("rose_bush", ROSE),
            Map.entry("MELON_SEEDS", MELON), Map.entry("melon", MELON), Map.entry("melon_stem", MELON),
            Map.entry("attached_melon_stem", MELON),
            Map.entry("PUMPKIN_SEEDS", PUMPKIN), Map.entry("pumpkin", PUMPKIN), Map.entry("carved_pumpkin", PUMPKIN),
            Map.entry("pumpkin_stem", PUMPKIN), Map.entry("attached_pumpkin_stem", PUMPKIN),
            Map.entry("INK_SACK-3", COCOA), Map.entry("cocoa", COCOA),
            Map.entry("CACTUS", CACTUS), Map.entry("cactus", CACTUS),
            Map.entry("RED_MUSHROOM", MUSHROOM), Map.entry("red_mushroom", MUSHROOM),
            Map.entry("BROWN_MUSHROOM", MUSHROOM), Map.entry("brown_mushroom", MUSHROOM),
            Map.entry("red_mushroom_block", MUSHROOM), Map.entry("brown_mushroom_block", MUSHROOM));

    /**
     * Base crops each greenhouse mutation drops when harvested, from SkyShards Greenhouse
     * (greenhouse.skyshards.com). Mutation items themselves aren't scaled by fortune; these drops are,
     * by Farming Fortune + the held tool's fortune on each crop. Chloronite uses Mining Fortune instead.
     */
    private static final Map<String, Map<Crop, Double>> MUTATION_DROPS = Map.ofEntries(
            Map.entry("ASHWREATH", Map.ofEntries(Map.entry(WART, 180d))),
            Map.entry("CHOCONUT", Map.ofEntries(Map.entry(COCOA, 200d))),
            Map.entry("DUSTGRAIN", Map.ofEntries(Map.entry(WHEAT, 100d))),
            Map.entry("GLOOMGOURD", Map.ofEntries(Map.entry(PUMPKIN, 34d), Map.entry(MELON, 160d))),
            Map.entry("LONELILY", Map.ofEntries(Map.entry(POTATO, 525d), Map.entry(CARROT, 613d), Map.entry(PUMPKIN, 298d))),
            Map.entry("SCOURROOT", Map.ofEntries(Map.entry(POTATO, 102d), Map.entry(CARROT, 119d))),
            Map.entry("SHADEVINE", Map.ofEntries(Map.entry(CACTUS, 78d), Map.entry(CANE, 104d))),
            Map.entry("VEILSHROOM", Map.ofEntries(Map.entry(MUSHROOM, 56d))),
            Map.entry("WITHERBLOOM", Map.ofEntries(Map.entry(ROSE, 184d))),
            Map.entry("CHOCOBERRY", Map.ofEntries(Map.entry(COCOA, 440d), Map.entry(PUMPKIN, 187d), Map.entry(MELON, 1760d))),
            Map.entry("CINDERSHADE", Map.ofEntries(Map.entry(WART, 1020d), Map.entry(ROSE, 680d))),
            Map.entry("COALROOT", Map.ofEntries(Map.entry(POTATO, 510d), Map.entry(CARROT, 1190d), Map.entry(WART, 510d))),
            Map.entry("CREAMBLOOM", Map.ofEntries(Map.entry(COCOA, 2240d))),
            Map.entry("DUSKBLOOM", Map.ofEntries(Map.entry(MOONFLOWER, 720d), Map.entry(SUNFLOWER, 720d), Map.entry(WHEAT, 360d))),
            Map.entry("THORNSHADE", Map.ofEntries(Map.entry(MUSHROOM, 380d), Map.entry(ROSE, 800d))),
            Map.entry("BLASTBERRY", Map.ofEntries(Map.entry(COCOA, 800d), Map.entry(WART, 1200d))),
            Map.entry("CHEESEBITE", Map.ofEntries(Map.entry(MUSHROOM, 506d), Map.entry(CACTUS, 800d), Map.entry(CANE, 1067d))),
            Map.entry("DO_NOT_EAT_SHROOM", Map.ofEntries(Map.entry(MUSHROOM, 400d), Map.entry(POTATO, 630d), Map.entry(CARROT, 735d))),
            Map.entry("FLESHTRAP", Map.ofEntries(Map.entry(PUMPKIN, 289d), Map.entry(POTATO, 510d), Map.entry(CARROT, 595d))),
            Map.entry("MAGIC_JELLYBEAN", Map.ofEntries(Map.entry(MOONFLOWER, 600d), Map.entry(SUNFLOWER, 600d), Map.entry(CANE, 1200d))),
            Map.entry("NOCTILUME", Map.ofEntries(Map.entry(CACTUS, 1590d), Map.entry(ROSE, 2120d))),
            Map.entry("SNOOZLING", Map.ofEntries(Map.entry(MOONFLOWER, 4200d), Map.entry(SUNFLOWER, 4200d), Map.entry(CACTUS, 3150d), Map.entry(CANE, 4200d))),
            Map.entry("SOGGYBUD", Map.ofEntries(Map.entry(MELON, 1920d))),
            Map.entry("CHORUS_FRUIT", Map.ofEntries(Map.entry(POTATO, 1050d), Map.entry(CARROT, 1225d), Map.entry(CANE, 1400d))),
            Map.entry("PLANTBOY_ADVANCE", Map.ofEntries(Map.entry(MOONFLOWER, 4600d), Map.entry(SUNFLOWER, 4600d), Map.entry(WHEAT, 4600d))),
            Map.entry("PUFFERCLOUD", Map.ofEntries(Map.entry(MUSHROOM, 1140d), Map.entry(MOONFLOWER, 1200d), Map.entry(SUNFLOWER, 1200d))),
            Map.entry("SHELLFRUIT", Map.ofEntries(Map.entry(COCOA, 400d))),
            Map.entry("STARTLEVINE", Map.ofEntries(Map.entry(CACTUS, 2250d), Map.entry(CANE, 3000d))),
            Map.entry("STOPLIGHT_PETAL", Map.ofEntries(Map.entry(CACTUS, 7500d), Map.entry(ROSE, 10000d))),
            Map.entry("THUNDERLING", Map.ofEntries(Map.entry(CACTUS, 1650d), Map.entry(MELON, 4400d), Map.entry(ROSE, 4400d))),
            Map.entry("TURTLELLINI", Map.ofEntries(Map.entry(MELON, 800d))),
            Map.entry("ZOMBUD", Map.ofEntries(Map.entry(PUMPKIN, 765d), Map.entry(ROSE, 1800d))),
            Map.entry("DEVOURER", Map.ofEntries(Map.entry(MUSHROOM, 3610d), Map.entry(PUMPKIN, 3230d))),
            Map.entry("GLASSCORN", Map.ofEntries(Map.entry(POTATO, 4800d), Map.entry(CACTUS, 7200d))),
            Map.entry("GODSEED", Map.ofEntries(Map.entry(MUSHROOM, 234d), Map.entry(COCOA, 492d), Map.entry(MOONFLOWER, 492d), Map.entry(CARROT, 862d), Map.entry(SUNFLOWER, 492d), Map.entry(CACTUS, 369d), Map.entry(CANE, 492d), Map.entry(PUMPKIN, 209d), Map.entry(WHEAT, 246d), Map.entry(MELON, 985d), Map.entry(POTATO, 738d), Map.entry(WART, 738d), Map.entry(ROSE, 492d))),
            Map.entry("PHANTOMLEAF", Map.ofEntries(Map.entry(POTATO, 3000d), Map.entry(CARROT, 3500d))),
            Map.entry("TIMESTALK", Map.ofEntries(Map.entry(CACTUS, 2700d), Map.entry(CANE, 3600d))));

    /** NPC sell price per item, to weigh mixed drops the way SkyShards does (it uses Bazaar prices). */
    private static final Map<Crop, Double> PRICE = Map.ofEntries(
            Map.entry(WHEAT, 6d), Map.entry(CARROT, 3d), Map.entry(POTATO, 3d), Map.entry(WART, 4d),
            Map.entry(CANE, 4d), Map.entry(SUNFLOWER, 4d), Map.entry(MOONFLOWER, 4d), Map.entry(ROSE, 4d),
            Map.entry(MELON, 2d), Map.entry(PUMPKIN, 10d), Map.entry(COCOA, 3d), Map.entry(CACTUS, 4d),
            Map.entry(MUSHROOM, 10d));

    private static final Pattern STAT = Pattern.compile("^(.+?) Fortune: \\+([\\d,.]+)");
    private static final String[] TOOL_IDS = {"THEORETICAL_HOE", "_DICER", "COCO_CHOPPER", "CACTUS_KNIFE",
            "FUNGI_CUTTER", "GARDENING_HOE", "GARDENING_AXE", "TILLING", "BINGHOE"};
    private static final long CACHE_MS = 1000;

    private static List<Tool> cache = List.of();
    private static long cachedAt;

    /** One owned tool, its lore stats already parsed. */
    private record Tool(String id, String name, String where, Map<String, Double> fortune) {}

    private FarmingTools() {}

    private static Crop theoretical(String fortune, String key, String name) {
        return new Crop(fortune, "THEORETICAL_HOE_" + key, "THEORETICAL_HOE_" + key + "_3", name + " Mk. III");
    }

    private static Crop mk(String fortune, String family, String name) {
        return new Crop(fortune, family, family + "_3", name + " Mk. III");
    }

    /** The crop for a greenhouse id or block id, null if it isn't a farmable crop. */
    public static Crop crop(String id) {
        return id == null ? null : CROPS.get(id);
    }

    /** Best owned tool and what to get next, or null when nothing here is harvested with a tool. */
    public static Pick pick(String cropOrBlockId) {
        if (cropOrBlockId == null) return null;
        Crop crop = crop(cropOrBlockId);
        if (crop != null) return pick(Map.of(crop, 1d), crop);
        Map<Crop, Double> drops = MUTATION_DROPS.get(cropOrBlockId);
        if (drops == null) return null;
        // Weight = coins from each crop's drops; the crop worth most decides the "get" suggestion.
        Map<Crop, Double> weight = new java.util.HashMap<>();
        drops.forEach((c, n) -> weight.merge(c, n * PRICE.getOrDefault(c, 1d), Double::sum));
        Crop main = weight.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        return pick(weight, main);
    }

    /**
     * SkyShards' rule: the tool that earns most on this harvest, i.e. max of
     * sum(weight[crop] * (tool Farming Fortune + tool's crop fortune)). Score shown = weighted average fortune.
     */
    private static Pick pick(Map<Crop, Double> weight, Crop main) {
        double total = weight.values().stream().mapToDouble(Double::doubleValue).sum();
        Owned best = null;
        double bestValue = -1;
        for (Tool t : tools()) {
            double value = 0;
            for (var e : weight.entrySet())
                value += e.getValue() * (t.fortune.getOrDefault("Farming", 0d) + t.fortune.getOrDefault(e.getKey().fortuneName, 0d));
            boolean dedicated = t.id.startsWith(main.family);
            if (value > bestValue || (value == bestValue && dedicated)) {
                bestValue = value;
                best = new Owned(t.name, total > 0 ? value / total : 0, t.where, dedicated, tier(t.id));
            }
        }
        String upgrade = null;
        if (best == null || !best.dedicated) upgrade = "Get " + main.bestName + (weight.size() > 1 ? " (" + main.fortuneName + ")" : "");
        else if (best.tier < 3) upgrade = "Upgrade to " + best.name.replaceAll("Mk\\. \\w+$", "Mk. III");
        return new Pick(main, best, upgrade);
    }

    private static int tier(String id) {
        char last = id.charAt(id.length() - 1);
        return Character.isDigit(last) ? last - '0' : 1;
    }

    private static List<Tool> tools() {
        long now = System.currentTimeMillis();
        if (now - cachedAt < CACHE_MS) return cache;
        cachedAt = now;
        List<Tool> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            for (ItemStack s : mc.player.getInventory().getNonEquipmentItems()) add(out, s, "inventory");
            add(out, mc.player.getOffhandItem(), "offhand");
        }
        storage(out);
        cache = out;
        return out;
    }

    private static void add(List<Tool> out, ItemStack s, String where) {
        if (s == null || s.isEmpty()) return;
        var data = s.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;
        String id = data.copyTag().getString("id").orElse("");
        boolean tool = false;
        for (String t : TOOL_IDS) if (id.contains(t)) tool = true;
        if (!tool) return;
        Map<String, Double> fortune = new java.util.HashMap<>();
        ItemLore lore = s.get(DataComponents.LORE);
        if (lore != null) for (var line : lore.lines()) {
            Matcher m = STAT.matcher(line.getString().strip());
            if (m.find()) fortune.merge(m.group(1), parse(m.group(2)), Double::sum);
        }
        out.add(new Tool(id, s.getHoverName().getString(), where, fortune));
    }

    private static double parse(String n) {
        try {
            return Double.parseDouble(n.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------ SkyStorage (optional)

    private static boolean triedStorage;
    private static Method pages;
    private static Field items, pageId;
    private static Method label;

    private static void storage(List<Tool> out) {
        if (!triedStorage) {
            triedStorage = true;
            if (FabricLoader.getInstance().isModLoaded("skystorage")) {
                try {
                    Class<?> index = Class.forName("dev.rippanda12.skystorage.StorageIndex");
                    Class<?> page = Class.forName("dev.rippanda12.skystorage.StorageIndex$Page");
                    pages = index.getMethod("pages");
                    items = page.getField("items");
                    pageId = page.getField("id");
                    label = Class.forName("dev.rippanda12.skystorage.PageId").getMethod("label");
                } catch (Throwable t) {
                    SkyGarden.LOGGER.info("skystorage found but its pages aren't readable", t);
                }
            }
        }
        if (pages == null) return;
        try {
            for (Object p : (List<?>) pages.invoke(null)) {
                ItemStack[] stacks = (ItemStack[]) items.get(p);
                if (stacks == null) continue;
                String where = String.valueOf(label.invoke(pageId.get(p)));
                for (ItemStack s : stacks) add(out, s, where);
            }
        } catch (Throwable t) {
            SkyGarden.LOGGER.debug("skystorage read failed", t);
        }
    }

    /** Overlay lines for a crop, bottom-up order not applied: first line is the top one. */
    public static List<String> lines(Pick p) {
        List<String> out = new ArrayList<>();
        if (p.best != null) out.add("⚒ " + p.best.name + "  " + fmt(p.best.score) + " ☘  (" + p.best.where + ")");
        else out.add("⚒ No farming tool found");
        if (p.upgrade != null) out.add(p.upgrade);
        return out;
    }

    private static String fmt(double d) {
        return d == Math.floor(d) ? String.valueOf((long) d) : String.format("%.1f", d);
    }
}
