package dev.rippanda12.skygarden;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/**
 * On entering the Garden, if this profile's greenhouse layout is unknown, tells the player to
 * open /desk > Configure Plots (the message is clickable). Once per Garden visit.
 */
public final class GardenPrompt {
    private static final int CHECK_EVERY = 20;

    private static int ticks;
    private static boolean inGarden;
    private static boolean promptedThisVisit;

    private GardenPrompt() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null || ++ticks % CHECK_EVERY != 0) return;
            boolean now = GardenState.inOwnGarden();
            if (now != inGarden) {
                inGarden = now;
                SkyGarden.LOGGER.info("Garden {} (profile {}, greenhouse plots {})", now ? "entered" : "left",
                        ProfileTracker.profileId(), GardenState.get().greenhousePlots);
                promptedThisVisit = false;
            }
            // Wait for the profile ID: it arrives a moment after the island loads.
            if (!inGarden || promptedThisVisit || !GardenState.hasProfile()) return;
            promptedThisVisit = true;
            if (!GardenState.get().known && Config.get().layoutPrompt) send(mc);
        });
    }

    private static void send(Minecraft mc) {
        Component link = Component.literal("[Open /desk]").withStyle(s -> s
                .withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent.RunCommand("/desk"))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("Runs /desk"))));
        mc.player.sendSystemMessage(Component.literal("[SkyGarden] ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal("I don't know your Garden layout yet. ").withStyle(ChatFormatting.YELLOW))
                .append(link)
                .append(Component.literal(" then click Configure Plots so I can find your Greenhouse.")
                        .withStyle(ChatFormatting.YELLOW)));
    }
}
