package dev.rippanda12.skygarden;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Debug dump of everything in the greenhouse grid: blocks in each slot column and every entity
 * above the grid. Used to learn how Hypixel renders crops before writing the real detector.
 */
public final class GreenhouseDump {
    private static final int SCAN_UP = 4;

    private GreenhouseDump() {}

    /** Writes the dump to config/skygarden/dumps and returns a short chat summary. */
    public static List<String> run(int plot) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return List.of("Not in a world.");

        StringBuilder sb = new StringBuilder();
        int x0 = GardenPlots.greenhouseX(plot, 0), z0 = GardenPlots.greenhouseZ(plot, 0);
        int y = GardenPlots.GREENHOUSE_SOIL_Y, n = GardenPlots.GREENHOUSE_SIZE;
        sb.append("Greenhouse plot ").append(plot).append(" grid x ").append(x0).append("..").append(x0 + n - 1)
                .append(" z ").append(z0).append("..").append(z0 + n - 1).append(" soil y ").append(y).append("\n\n");

        // Map: '#' locked (podzol), '.' unlocked & empty, letter = something above the soil.
        sb.append("Map (row = z, col = x; # locked, . empty, * something above soil):\n");
        int locked = 0, occupied = 0;
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                BlockState soil = level.getBlockState(new BlockPos(x0 + c, y, z0 + r));
                BlockState above = level.getBlockState(new BlockPos(x0 + c, y + 1, z0 + r));
                char ch = isPodzol(soil) ? '#' : above.isAir() ? '.' : '*';
                if (ch == '#') locked++;
                if (ch == '*') occupied++;
                sb.append(ch).append(' ');
            }
            sb.append('\n');
        }

        sb.append("\nBlocks per slot (y").append(y - 1).append("..y").append(y + SCAN_UP).append("):\n");
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                sb.append(String.format("[r%d c%d] (%d,%d):", r, c, x0 + c, z0 + r));
                for (int dy = -1; dy <= SCAN_UP; dy++) {
                    BlockState s = level.getBlockState(new BlockPos(x0 + c, y + dy, z0 + r));
                    if (!s.isAir()) sb.append(" y").append(y + dy).append('=').append(s);
                }
                sb.append('\n');
            }
        }

        AABB box = new AABB(x0 - 1, y - 1, z0 - 1, x0 + n + 1, y + 8, z0 + n + 1);
        List<Entity> entities = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) if (e.getBoundingBox().intersects(box)) entities.add(e);
        sb.append("\nEntities in/above grid: ").append(entities.size()).append('\n');
        for (Entity e : entities) {
            int c = (int) Math.floor(e.getX()) - x0, r = (int) Math.floor(e.getZ()) - z0;
            sb.append(String.format("- %s at (%.2f, %.2f, %.2f) slot r%d c%d",
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()), e.getX(), e.getY(), e.getZ(), r, c));
            if (e.getCustomName() != null) sb.append(" name=\"").append(GardenState.plain(e.getCustomName())).append('"');
            if (e.isInvisible()) sb.append(" invisible");
            if (e instanceof LivingEntity le) {
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    ItemStack it = le.getItemBySlot(slot);
                    if (!it.isEmpty()) sb.append("\n    ").append(slot).append(": ").append(describe(it));
                }
            }
            if (e instanceof Display.ItemDisplay) {
                ItemStack it = (ItemStack) call(e, "getItemStack");
                if (it != null) sb.append("\n    item: ").append(describe(it));
            }
            if (e instanceof Display.BlockDisplay) sb.append("\n    block: ").append(call(e, "getBlockState"));
            if (e instanceof Display.TextDisplay) sb.append("\n    text: ").append(call(e, "getText"));
            sb.append('\n');
        }

        Path dir = FabricLoader.getInstance().getConfigDir().resolve("skygarden/dumps");
        Files.createDirectories(dir);
        Path file = dir.resolve("greenhouse-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt");
        Files.writeString(file, sb.toString());

        return List.of(
                "Plot " + plot + ": " + (n * n - locked) + " unlocked, " + locked + " locked, "
                        + occupied + " with a block above soil, " + entities.size() + " entities.",
                "Saved " + FabricLoader.getInstance().getGameDir().relativize(file));
    }

    private static boolean isPodzol(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().equals("podzol");
    }

    private static String describe(ItemStack it) {
        StringBuilder sb = new StringBuilder(BuiltInRegistries.ITEM.getKey(it.getItem()).toString())
                .append(" \"").append(GardenState.plain(it.getHoverName())).append('"');
        String tex = skinUrl(it);
        if (tex != null) sb.append(" skin=").append(tex);
        else sb.append(" components=").append(it.getComponentsPatch());
        return sb.toString();
    }

    /** Texture URL of a player head, or null. Compared against NEU's SkullOwner textures. */
    static String skinUrl(ItemStack it) {
        var profile = it.get(net.minecraft.core.component.DataComponents.PROFILE);
        if (profile == null) return null;
        for (var prop : profile.partialProfile().properties().get("textures")) {
            String json = new String(java.util.Base64.getDecoder().decode(prop.value()));
            var m = java.util.regex.Pattern.compile("\"url\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
            if (m.find()) return m.group(1).substring(m.group(1).lastIndexOf('/') + 1);
        }
        return null;
    }

    /** Display getters are private; 26.x is unobfuscated so names are stable. */
    private static Object call(Object target, String name) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name);
                m.setAccessible(true);
                return m.invoke(target);
            } catch (NoSuchMethodException ignored) {
            } catch (Exception e) {
                return "<" + e + ">";
            }
        }
        return null;
    }
}
