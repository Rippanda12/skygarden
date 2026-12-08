package dev.rippanda12.skygarden.plan;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Saved plans for one SkyBlock profile, with the active plan per greenhouse plot. */
public final class PlanStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** On-disk shape: {"plans": [...], "active": {"5": "id"}}. */
    private static final class Data {
        List<SavedPlan> plans = new ArrayList<>();
        Map<String, String> active = new HashMap<>();
    }

    private final Path file;
    private final Data data;

    private PlanStore(Path file, Data data) {
        this.file = file;
        this.data = data;
    }

    public static Path fileFor(Path configDir, String profileId) {
        return configDir.resolve("skygarden/plans/" + profileId + ".json");
    }

    /** Missing or unreadable files give an empty store (a broken file is left in place). */
    public static PlanStore load(Path file) {
        Data d = null;
        try {
            if (Files.exists(file)) d = GSON.fromJson(Files.readString(file), Data.class);
        } catch (Exception e) {
            LoggerFactory.getLogger("skygarden").warn("Could not read plans {}", file, e);
        }
        if (d == null) d = new Data();
        if (d.plans == null) d.plans = new ArrayList<>();
        if (d.active == null) d.active = new HashMap<>();
        d.plans.removeIf(p -> p == null || p.id == null || p.versions == null || p.versions.isEmpty());
        return new PlanStore(file, d);
    }

    /** Writes to a temp file then moves it over, so a crash never leaves half a file. */
    public void save() throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(data));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public List<SavedPlan> plans() {
        return data.plans;
    }

    public Optional<SavedPlan> get(String id) {
        return data.plans.stream().filter(p -> p.id.equals(id)).findFirst();
    }

    public SavedPlan create(String name, int plot, PlanVersion v) {
        SavedPlan p = new SavedPlan();
        p.id = UUID.randomUUID().toString();
        p.name = name;
        p.greenhousePlot = plot;
        p.created = p.updated = System.currentTimeMillis();
        p.versions.add(v);
        data.plans.add(p);
        return p;
    }

    public void addVersion(String id, PlanVersion v) {
        SavedPlan p = get(id).orElseThrow();
        p.versions.add(v);
        p.updated = System.currentTimeMillis();
    }

    public void rename(String id, String name) {
        get(id).orElseThrow().name = name;
    }

    public SavedPlan duplicate(String id) {
        SavedPlan src = get(id).orElseThrow();
        SavedPlan p = create(src.name + " (copy)", src.greenhousePlot, src.latest());
        p.versions.clear();
        p.versions.addAll(src.versions);
        return p;
    }

    public void delete(String id) {
        data.plans.removeIf(p -> p.id.equals(id));
        data.active.values().removeIf(id::equals);
    }

    /** Makes this plan the active one for its greenhouse, replacing any other, and starts planting. */
    public void commit(String id) {
        SavedPlan p = get(id).orElseThrow();
        data.active.put(String.valueOf(p.greenhousePlot), id);
        p.stage = "planting";
        p.growingSince = 0;
    }

    /** Planting finished: waiting for the mutations to appear. */
    public void startGrowing(String id) {
        SavedPlan p = get(id).orElseThrow();
        p.stage = "growing";
        p.growingSince = System.currentTimeMillis();
    }

    /** Harvested: the greenhouse is free again. Returns the chain's next step, if any. */
    public Optional<SavedPlan> finish(String id) {
        SavedPlan p = get(id).orElseThrow();
        p.stage = "done";
        data.active.values().removeIf(id::equals);
        if (p.chainId == null) return Optional.empty();
        // The next step nobody has started yet (others may already be planted in parallel).
        return data.plans.stream().filter(o -> p.chainId.equals(o.chainId) && o.chainStep > p.chainStep
                && o.stage == null).min(java.util.Comparator.comparingInt(o -> o.chainStep));
    }

    public Optional<SavedPlan> active(int plot) {
        String id = data.active.get(String.valueOf(plot));
        return id == null ? Optional.empty() : get(id);
    }

    /** Appends a copy of an older version as the newest, keeping the full history. */
    public void restore(String id, int versionIndex) {
        SavedPlan p = get(id).orElseThrow();
        PlanVersion old = p.versions.get(versionIndex);
        addVersion(id, new PlanVersion(System.currentTimeMillis(), old.target(), old.keepPlanted(),
                old.userLocks(), old.blocked(), old.result(), old.uniqueCrops(), old.freed(), old.extraTargets()));
    }
}
