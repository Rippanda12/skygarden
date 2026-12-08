package dev.rippanda12.skygarden;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the /desk "Configure Plots" menu, the way SkyHanni's GardenPlotApi does: plots are
 * identified by inventory slot (players can rename plots), a "Cost:" lore line means locked,
 * and a "Greenhouse Plot" line marks the greenhouse. Re-read on every open.
 */
public final class PlotsMenuReader {
    private PlotsMenuReader() {}

    public static boolean isPlotsMenu(AbstractContainerScreen<?> screen) {
        return GardenState.plain(screen.getTitle()).strip().equals("Configure Plots");
    }

    /** Menu slot of a plot: the 5x5 garden map sits at columns 2-6 of the 54-slot chest. */
    static int slotOf(int plot) {
        int[] rc = GardenPlots.cell(plot);
        return 2 + rc[0] * 9 + rc[1];
    }

    /**
     * Returns true once every plot item has arrived and was read (items come in a few ticks
     * after the screen opens, so the caller retries each tick until then).
     */
    public static boolean read(AbstractContainerScreen<?> screen) {
        List<Slot> slots = screen.getMenu().slots;
        List<Integer> greenhouses = new ArrayList<>();
        List<Integer> unlocked = new ArrayList<>();
        for (int plot = 1; plot <= 24; plot++) {
            int idx = slotOf(plot);
            if (idx >= slots.size()) return false;
            ItemStack stack = slots.get(idx).getItem();
            if (stack.isEmpty()) return false; // not fully loaded yet
            List<String> lore = lore(stack);
            if (lore.isEmpty()) return false;
            boolean locked = false;
            for (String line : lore) {
                if (line.startsWith("Cost:")) locked = true;
                if (line.equals("Greenhouse Plot")) greenhouses.add(plot);
            }
            if (!locked) unlocked.add(plot);
        }

        GardenState.Data d = GardenState.get();
        boolean first = !d.known;
        boolean changed = first || !d.greenhousePlots.equals(greenhouses) || !d.unlockedPlots.equals(unlocked);
        if (!changed) return true;
        d.known = true;
        d.greenhousePlots = greenhouses;
        d.unlockedPlots = unlocked;
        GardenState.save();
        SkyGarden.LOGGER.info("Plots read: greenhouses={}, unlocked={}", greenhouses, unlocked);
        notify(first, greenhouses, unlocked.size());
        return true;
    }

    private static void notify(boolean first, List<Integer> greenhouses, int unlocked) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        String where = greenhouses.isEmpty() ? "no Greenhouse plot found"
                : (greenhouses.size() == 1 ? "Greenhouse on Plot " : "Greenhouses on Plots ")
                + String.join(", ", greenhouses.stream().map(String::valueOf).toList());
        String msg = (first ? "Learned your Garden layout: " : "Garden layout updated: ")
                + where + ", " + unlocked + " plots unlocked."
                + (GardenState.hasProfile() ? "" : " (Profile unknown, so this isn't saved yet.)");
        player.sendSystemMessage(Component.literal("[SkyGarden] ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(msg).withStyle(ChatFormatting.YELLOW)));
    }

    static List<String> lore(ItemStack stack) {
        List<String> out = new ArrayList<>();
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) for (Component c : lore.lines()) out.add(GardenState.plain(c).strip());
        return out;
    }
}
