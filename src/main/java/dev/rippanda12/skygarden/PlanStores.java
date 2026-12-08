package dev.rippanda12.skygarden;

import dev.rippanda12.skygarden.plan.PlanStore;
import net.fabricmc.loader.api.FabricLoader;

import java.util.Optional;

/** The saved-plans store of the current SkyBlock profile (loaded once per profile). */
public final class PlanStores {
    private static String loadedFor;
    private static PlanStore store;

    private PlanStores() {}

    /** Empty when the profile is not known yet: nothing may be saved without one. */
    public static Optional<PlanStore> current() {
        String profile = ProfileTracker.profileId();
        if (profile == null) return Optional.empty();
        if (!profile.equals(loadedFor)) {
            store = PlanStore.load(PlanStore.fileFor(FabricLoader.getInstance().getConfigDir(), profile));
            loadedFor = profile;
        }
        return Optional.of(store);
    }

    /** Saves, reporting failure instead of throwing. Returns true on success. */
    public static boolean save(PlanStore s) {
        try {
            s.save();
            return true;
        } catch (Exception e) {
            SkyGarden.LOGGER.error("Could not save plans", e);
            return false;
        }
    }
}
