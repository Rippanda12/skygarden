package dev.rippanda12.skygarden;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** User options, saved to config/skygarden/settings.json. Edited from Mod Menu or /skygarden settings. */
public final class Config {
    /** Slot labels and ghost blocks over the greenhouse. */
    public boolean overlay = false;
    /** Best farming tool label over the crop you look at in your Garden. */
    public boolean toolOverlay = true;
    /** HUD positions (gui pixels; tool box -1 = next to the crosshair) and backgrounds, set in /skygarden hud. */
    public int checklistX = 4, checklistY = 40, toolX = -1, toolY = -1;
    public boolean checklistBg = true, toolBg = true;
    /** The planting checklist in the top-left corner. */
    public boolean checklistHud = true;
    /** "GH" button in the inventory while in your Garden. */
    public boolean inventoryButton = true;
    /** Chat reminder to open /desk when the Garden layout is unknown. */
    public boolean layoutPrompt = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config instance;

    public static Config get() {
        if (instance == null) {
            try {
                Path f = file();
                if (Files.exists(f)) instance = GSON.fromJson(Files.readString(f), Config.class);
            } catch (Exception e) {
                SkyGarden.LOGGER.warn("Bad SkyGarden settings, using defaults", e);
            }
            if (instance == null) instance = new Config();
        }
        return instance;
    }

    public static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(get()));
        } catch (Exception e) {
            SkyGarden.LOGGER.warn("Could not save SkyGarden settings", e);
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("skygarden/settings.json");
    }

    /** Moves files from the old name (skygreenhouse) once. */
    static void migrate() {
        Path dir = FabricLoader.getInstance().getConfigDir();
        move(dir.resolve("skygreenhouse.json"), dir.resolve("skygarden.json"));
        move(dir.resolve("skygreenhouse"), dir.resolve("skygarden"));
    }

    private static void move(Path from, Path to) {
        try {
            if (Files.exists(from) && !Files.exists(to)) Files.move(from, to);
        } catch (Exception e) {
            SkyGarden.LOGGER.warn("Couldn't move {} to {}", from, to, e);
        }
    }
}
