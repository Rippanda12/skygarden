package dev.rippanda12.skygarden.plan;

import java.util.ArrayList;
import java.util.List;

/** A named plan for one greenhouse, with every saved version (oldest first). */
public class SavedPlan {
    public String id;
    public String name;
    public int greenhousePlot;
    public long created;
    public long updated;
    public List<PlanVersion> versions = new ArrayList<>();
    /** Set when this plan is one step of a chain; steps share the id and are ordered by chainStep. */
    public String chainId;
    public int chainStep;
    /** Where the committed plan is: "planting", "growing" or "done" (null = never planted). */
    public String stage;
    /** When "Done planting" was pressed (ms), 0 before. */
    public long growingSince;
    /** Mutations harvested while growing (a grown spot that went empty). */
    public int harvested;

    public PlanVersion latest() {
        return versions.isEmpty() ? null : versions.get(versions.size() - 1);
    }
}
