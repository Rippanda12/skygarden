package dev.rippanda12.skygarden;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How many of an item you have. With skyemi installed this is its tracker (inventory, sacks,
 * storage, ender chest pages), read by reflection so skyemi stays optional; else the inventory only.
 */
public final class ItemCounts {
    /** Other ids the same item goes by (NEU vs Hypixel vs sack names). */
    private static final Map<String, List<String>> ALIASES = Map.of(
            "INK_SACK-3", List.of("INK_SACK:3", "COCOA_BEANS"),
            "NETHER_STALK", List.of("NETHER_WART"),
            "SEEDS", List.of("WHEAT_SEEDS"));
    private static Method amounts;
    private static boolean tried;

    private ItemCounts() {}

    /** True when sacks and storage are counted (skyemi present). */
    public static boolean tracksStorage() {
        return method() != null;
    }

    /** Amount of a SkyShards crop/mutation name you hold anywhere we can see. */
    public static long have(String solverName) {
        String id = Planner.fromSolver(solverName);
        Map<String, Long> all = all();
        long n = all.getOrDefault(id, 0L);
        for (String a : ALIASES.getOrDefault(id, List.of())) n += all.getOrDefault(a, 0L);
        return n;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Long> all() {
        Method m = method();
        if (m != null) {
            try {
                return (Map<String, Long>) m.invoke(null);
            } catch (Throwable t) {
                SkyGarden.LOGGER.debug("skyemi amounts failed", t);
            }
        }
        Map<String, Long> out = new HashMap<>();
        var p = Minecraft.getInstance().player;
        if (p == null) return out;
        for (ItemStack s : p.getInventory().getNonEquipmentItems()) {
            if (s.isEmpty()) continue;
            var data = s.get(DataComponents.CUSTOM_DATA);
            if (data == null) continue;
            data.copyTag().getString("id").ifPresent(id -> out.merge(id, (long) s.getCount(), Long::sum));
        }
        return out;
    }

    private static Method method() {
        if (!tried) {
            tried = true;
            if (FabricLoader.getInstance().isModLoaded("skyemi")) {
                try {
                    amounts = Class.forName("dev.rippanda12.skyemi.emi.SkyInventory").getMethod("amounts");
                } catch (Throwable t) {
                    SkyGarden.LOGGER.info("skyemi found but its item counts aren't readable", t);
                }
            }
        }
        return amounts;
    }
}
