package dev.rippanda12.skygarden;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Remembered garden facts (greenhouse plot, unlocked plots) plus live scoreboard reads. */
public final class GardenState {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("skygarden.json");
    private static final Pattern PLOT_LINE = Pattern.compile("^Plot - (\\d+)");

    public static final class Data {
        /** True once Configure Plots has been read for this profile. */
        public boolean known;
        /** Greenhouse plots (a garden can have more than one). */
        public List<Integer> greenhousePlots = new ArrayList<>();
        /** Pre-0.1 single-plot field; migrated on load. */
        public Integer greenhousePlot;
        public List<Integer> unlockedPlots = new ArrayList<>();
    }

    /** Saved file: garden data per SkyBlock profile ID. */
    private static final class Store {
        Map<String, Data> profiles = new HashMap<>();
    }

    private static Store store = new Store();
    /** Used until the profile is known; never saved. */
    private static final Data UNKNOWN = new Data();

    private GardenState() {}

    /** Data for the current profile (a throwaway copy if the profile isn't known yet). */
    public static Data get() {
        String id = ProfileTracker.profileId();
        if (id == null) return UNKNOWN;
        return store.profiles.computeIfAbsent(id, k -> new Data());
    }

    public static boolean hasProfile() {
        return ProfileTracker.profileId() != null;
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) store = GSON.fromJson(Files.readString(FILE), Store.class);
        } catch (Exception e) {
            SkyGarden.LOGGER.warn("Could not read {}", FILE, e);
        }
        if (store == null || store.profiles == null) store = new Store();
        for (Data d : store.profiles.values()) {
            if (d.greenhousePlots == null) d.greenhousePlots = new ArrayList<>();
            if (d.greenhousePlot != null) {
                if (d.greenhousePlot > 0 && !d.greenhousePlots.contains(d.greenhousePlot)) d.greenhousePlots.add(d.greenhousePlot);
                d.known = true;
                d.greenhousePlot = null;
            }
        }
    }

    public static void save() {
        if (!hasProfile()) return;
        try {
            Files.writeString(FILE, GSON.toJson(store));
        } catch (Exception e) {
            SkyGarden.LOGGER.warn("Could not write {}", FILE, e);
        }
    }

    /** Sidebar lines top to bottom, formatting and Hypixel's spacer codes stripped. */
    public static List<String> scoreboardLines() {
        Minecraft mc = Minecraft.getInstance();
        List<String> out = new ArrayList<>();
        if (mc.level == null) return out;
        Scoreboard board = mc.level.getScoreboard();
        Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) return out;
        board.listPlayerScores(objective).stream()
                .filter(e -> !e.isHidden())
                .sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed())
                .forEach(e -> {
                    Component name = e.display() != null ? e.display()
                            : PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName());
                    String line = plain(name).strip();
                    if (!line.isEmpty()) out.add(line);
                });
        return out;
    }

    private static long checkedAt;
    private static boolean lastInGarden;

    /**
     * True in the player's own Garden: the sidebar's "The Garden" line, or the tab list's
     * "Area: Garden" (the sidebar can be missing or stale for a while after a lobby change,
     * or replaced by a scoreboard mod). Cached for half a second.
     */
    public static boolean inOwnGarden() {
        long now = System.currentTimeMillis();
        if (now - checkedAt < 500) return lastInGarden;
        checkedAt = now;
        lastInGarden = sidebarSaysGarden() || tabSaysGarden();
        return lastInGarden;
    }

    public static boolean sidebarSaysGarden() {
        for (String line : scoreboardLines()) if (line.contains("The Garden")) return true; // "⏣ The Garden  x6"
        return false;
    }

    public static boolean tabSaysGarden() {
        var conn = Minecraft.getInstance().getConnection();
        if (conn == null) return false;
        for (var info : conn.getListedOnlinePlayers()) {
            String s = plain(info.getTabListDisplayName()).strip();
            if (s.startsWith("Area: Garden")) return true;
        }
        return false;
    }

    /** Plot number from the "Plot - N" sidebar line, else from where the player stands, or -1. */
    public static int currentPlot() {
        for (String line : scoreboardLines()) {
            Matcher m = PLOT_LINE.matcher(line);
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        var p = Minecraft.getInstance().player;
        return p == null || !inOwnGarden() ? -1 : GardenPlots.plotAt(p.getBlockX(), p.getBlockZ());
    }

    public static String plain(Component c) {
        if (c == null) return "";
        // Hypixel splits lines with §-codes that are not real formatting (e.g. §z); strip any.
        return ChatFormatting.stripFormatting(c.getString()).replaceAll("§.", "");
    }
}
