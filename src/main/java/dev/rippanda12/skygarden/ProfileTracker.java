package dev.rippanda12.skygarden;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.network.chat.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Current SkyBlock profile, from the "Profile ID: <uuid>" line Hypixel sends on every
 * SkyBlock server join (same source SkyHanni filters). The ID survives profile renames.
 */
public final class ProfileTracker {
    private static final Pattern PROFILE_ID = Pattern.compile(
            "^(?:Profile ID|You are playing on profile): ([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    private static String profileId;

    private ProfileTracker() {}

    public static String profileId() {
        return profileId;
    }

    public static void register() {
        // Other mods (SkyHanni's chat filter) may hide the line; still read it when they do.
        ClientReceiveMessageEvents.GAME.register((msg, overlay) -> { if (!overlay) onChat(msg); });
        ClientReceiveMessageEvents.GAME_CANCELED.register((msg, overlay) -> { if (!overlay) onChat(msg); });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> profileId = null);
    }

    private static void onChat(Component msg) {
        Matcher m = PROFILE_ID.matcher(GardenState.plain(msg).strip());
        if (!m.find()) return;
        String id = m.group(1);
        if (!id.equals(profileId)) {
            profileId = id;
            SkyGarden.LOGGER.info("SkyBlock profile: {}", id);
        }
    }
}
