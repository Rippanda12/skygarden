package dev.rippanda12.skygarden;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;

/**
 * Reads what is planted in each greenhouse slot. Vanilla crops are plain blocks; mutations and
 * some vanilla crops (pumpkin, melon, cocoa, cactus, sunflower...) are a named player head on an
 * invisible armor stand, often over a stand-in block, so a head always wins over the block.
 */
public final class GreenhouseScanner {
    /** What one slot holds. crop is a SkyBlock ID (mutation or vanilla), null when empty. */
    public record Slot(boolean locked, String soil, String crop, int stage, String source) {
        public boolean empty() {
            return !locked && crop == null;
        }
    }

    /** Vanilla crop blocks to SkyBlock IDs as garden.json names them. */
    private static final Map<String, String> BLOCKS = Map.ofEntries(
            Map.entry("wheat", "SEEDS"), Map.entry("carrots", "CARROT"), Map.entry("potatoes", "POTATO"),
            Map.entry("nether_wart", "NETHER_STALK"), Map.entry("fire", "FIRE"), Map.entry("soul_fire", "FIRE"),
            Map.entry("sugar_cane", "SUGAR_CANE"), Map.entry("cactus", "CACTUS"),
            Map.entry("red_mushroom", "RED_MUSHROOM"), Map.entry("brown_mushroom", "BROWN_MUSHROOM"),
            Map.entry("pumpkin_stem", "PUMPKIN_SEEDS"), Map.entry("melon_stem", "MELON_SEEDS"),
            Map.entry("cocoa", "INK_SACK-3"), Map.entry("dead_bush", "DEAD_PLANT"));
    /** Head model names (letters only) for vanilla crops. */
    private static final Map<String, String> HEADS = Map.ofEntries(
            Map.entry("pumpkin", "PUMPKIN_SEEDS"), Map.entry("melon", "MELON_SEEDS"),
            Map.entry("coco", "INK_SACK-3"), Map.entry("cocoa", "INK_SACK-3"), Map.entry("cactus", "CACTUS"),
            Map.entry("sunflower", "DOUBLE_PLANT"), Map.entry("moonflower", "MOONFLOWER"),
            Map.entry("wildrose", "WILD_ROSE"), Map.entry("rose", "WILD_ROSE"), Map.entry("fermento", "FERMENTO"),
            Map.entry("deadplant", "DEAD_PLANT"), Map.entry("wheat", "SEEDS"), Map.entry("carrot", "CARROT"),
            Map.entry("potato", "POTATO"), Map.entry("netherwart", "NETHER_STALK"),
            Map.entry("redmushroom", "RED_MUSHROOM"), Map.entry("brownmushroom", "BROWN_MUSHROOM"));

    private GreenhouseScanner() {}

    /** Last good read per "profile:plot", so the grid survives unloaded chunks and lobby changes. */
    private static final Map<String, Slot[][]> CACHE = new HashMap<>();

    /**
     * Fresh scan when the greenhouse is loaded, else the last good one (null if never seen).
     * A read counts as good only when every corner chunk is loaded and some soil isn't air.
     */
    public static Slot[][] cached(ClientLevel level, int plot) {
        String key = ProfileTracker.profileId() + ":" + plot;
        if (level != null && plot > 0 && loaded(level, plot)) {
            Slot[][] fresh = scan(level, plot);
            if (looksReal(fresh)) {
                CACHE.put(key, fresh);
                return fresh;
            }
        }
        return CACHE.get(key);
    }

    private static boolean loaded(ClientLevel level, int plot) {
        int n = GardenPlots.GREENHOUSE_SIZE - 1, y = GardenPlots.GREENHOUSE_SOIL_Y;
        int x0 = GardenPlots.greenhouseX(plot, 0), z0 = GardenPlots.greenhouseZ(plot, 0);
        return level.hasChunkAt(new BlockPos(x0, y, z0)) && level.hasChunkAt(new BlockPos(x0 + n, y, z0))
                && level.hasChunkAt(new BlockPos(x0, y, z0 + n)) && level.hasChunkAt(new BlockPos(x0 + n, y, z0 + n));
    }

    private static boolean looksReal(Slot[][] g) {
        for (Slot[] row : g) for (Slot s : row) if (s.soil() != null && !s.soil().endsWith("air")) return true;
        return false;
    }

    /** Slots by [row][col]; row = z (north first), col = x (west first). */
    public static Slot[][] scan(ClientLevel level, int plot) {
        int n = GardenPlots.GREENHOUSE_SIZE, y = GardenPlots.GREENHOUSE_SOIL_Y;
        int x0 = GardenPlots.greenhouseX(plot, 0), z0 = GardenPlots.greenhouseZ(plot, 0);
        String[][] headCrop = new String[n][n];
        int[][] headStage = new int[n][n];
        String[][] headName = new String[n][n];

        AABB box = new AABB(x0 - 2, y - 2, z0 - 2, x0 + n + 2, y + 6, z0 + n + 2);
        for (Entity e : level.getEntitiesOfClass(ArmorStand.class, box, s -> true)) {
            ItemStack head = ((ArmorStand) e).getItemBySlot(EquipmentSlot.HEAD);
            if (head.isEmpty()) continue;
            // Stands are offset so tilted heads render over the slot; snap into the grid.
            int c = Math.clamp((int) Math.floor(e.getX()) - x0, 0, n - 1);
            int r = Math.clamp((int) Math.floor(e.getZ()) - z0, 0, n - 1);
            String name = GardenState.plain(head.getHoverName()).strip();
            String crop = Mutations.fromHeadName(name);
            if (crop == null) crop = HEADS.get(Mutations.key(name));
            if (crop == null) {
                headName[r][c] = name; // unknown head: remember for display
                continue;
            }
            headCrop[r][c] = crop;
            // The trailing digit is a model variant, not growth: a fully grown Do-not-eat-shroom
            // is still "donoteatshroom3" (checked with Crop Diagnostics).
            headStage[r][c] = -1;
            headName[r][c] = name;
        }

        Slot[][] out = new Slot[n][n];
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                BlockPos soilPos = new BlockPos(x0 + c, y, z0 + r);
                String soil = id(level.getBlockState(soilPos));
                if (soil.equals("podzol")) {
                    out[r][c] = new Slot(true, soil, null, -1, null);
                } else if (headCrop[r][c] != null) {
                    out[r][c] = new Slot(false, soil, headCrop[r][c], headStage[r][c], "head " + headName[r][c]);
                } else {
                    BlockState above = level.getBlockState(soilPos.above());
                    String block = id(above);
                    String crop = BLOCKS.get(block);
                    int stage = above.getValues()
                            .filter(v -> v.property().getName().equals("age")).findFirst()
                            .map(v -> ((Number) v.value()).intValue()).orElse(-1);
                    if (crop == null && headName[r][c] != null) {
                        out[r][c] = new Slot(false, soil, null, -1, "unknown head " + headName[r][c]);
                    } else {
                        out[r][c] = new Slot(false, soil, crop, stage, crop == null ? null : "block " + block);
                    }
                }
            }
        }
        return out;
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }
}
