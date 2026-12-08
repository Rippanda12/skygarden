package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.GreenhouseOverlay;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.SkyGarden;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Item icons for crops and mutations by SkyShards name. Uses skyemi's NEU items when skyemi is
 * installed (by reflection, so it stays optional), else vanilla stand-ins.
 */
public final class CropIcons {
    private static final Map<String, Item> VANILLA = Map.ofEntries(
            Map.entry("wheat", Items.WHEAT), Map.entry("carrot", Items.CARROT), Map.entry("potato", Items.POTATO),
            Map.entry("pumpkin", Items.PUMPKIN), Map.entry("melon", Items.MELON_SLICE),
            Map.entry("cocoa_beans", Items.COCOA_BEANS), Map.entry("sugar_cane", Items.SUGAR_CANE),
            Map.entry("cactus", Items.CACTUS), Map.entry("nether_wart", Items.NETHER_WART),
            Map.entry("red_mushroom", Items.RED_MUSHROOM), Map.entry("brown_mushroom", Items.BROWN_MUSHROOM),
            Map.entry("sunflower", Items.SUNFLOWER), Map.entry("moonflower", Items.BLUE_ORCHID),
            Map.entry("wild_rose", Items.ROSE_BUSH), Map.entry("fire", Items.FIRE_CHARGE),
            Map.entry("dead_plant", Items.DEAD_BUSH));
    private static final Map<String, ItemStack> CACHE = new HashMap<>();
    private static Method indexStacks;
    private static boolean reflectionTried;

    private CropIcons() {}

    public static ItemStack icon(String name) {
        if (name == null) return ItemStack.EMPTY;
        return CACHE.computeIfAbsent(name, CropIcons::build).copy();
    }

    private static ItemStack build(String name) {
        ItemStack neu = fromSkyemi(Planner.fromSolver(name));
        if (neu != null && !neu.isEmpty()) return neu;
        Item vanilla = VANILLA.get(name);
        if (vanilla != null) return new ItemStack(vanilla);
        ItemStack paper = new ItemStack(Items.PAPER);
        paper.set(DataComponents.CUSTOM_NAME, Component.literal(GreenhouseOverlay.displayName(Planner.fromSolver(name)))
                .withStyle(ChatFormatting.WHITE));
        return paper;
    }

    /** SkyEMI's index stack for a SkyBlock id (item form first), or null without SkyEMI or before it loads. */
    private static ItemStack fromSkyemi(String skyblockId) {
        if (skyblockId == null || !FabricLoader.getInstance().isModLoaded("skyemi")) return null;
        try {
            if (!reflectionTried) {
                reflectionTried = true;
                indexStacks = Class.forName("dev.rippanda12.skyemi.emi.SkyEmiPlugin").getMethod("indexStacks");
            }
            if (indexStacks == null) return null;
            if (!(indexStacks.invoke(null) instanceof java.util.Map<?, ?> index)) return null;
            Object emiStack = index.get(skyblockId + "_ITEM");
            if (emiStack == null) emiStack = index.get(skyblockId);
            if (!(emiStack instanceof dev.emi.emi.api.stack.EmiStack es)) return null;
            ItemStack stack = es.getItemStack();
            return stack == null || stack.isEmpty() ? null : stack;
        } catch (Throwable t) {
            SkyGarden.LOGGER.debug("No skyemi icon for {}", skyblockId, t);
            return null;
        }
    }

    /** Drops cached icons, e.g. after skyemi finishes loading NEU data. */
    public static void clearCache() {
        CACHE.clear();
    }
}
