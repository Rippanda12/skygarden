// SPDX-License-Identifier: AGPL-3.0-only
package dev.rippanda12.skygarden.solver;

import java.util.List;
import java.util.Map;

/** Request and result types (mirror SkyShards' GenericSolveRequest / response). */
public final class Solution {
    private Solution() {}

    /** A plant at a top-left cell. For results, locked = it was given as a lock. */
    public record Placement(String name, int position, int size, boolean locked) {
        public Placement(String name, int position, int size) {
            this(name, position, size, false);
        }
    }

    /** maximize = as many as possible; otherwise exactly count. */
    public record Target(String mutation, boolean maximize, int count) {}

    /** owned (optional): mutations you hold; among equally small layouts, the one needing fewest you don't have wins. */
    /** uniqueCrops: keep at least this many different crop groups (0 = off, max 12). */
    public record Request(List<Integer> cells, List<Target> targets, List<Placement> locks,
                          Map<String, Integer> priorities, double timeLimitSeconds, int threads, int uniqueCrops,
                          Map<String, Long> owned) {
        public Request(List<Integer> cells, List<Target> targets, List<Placement> locks,
                       Map<String, Integer> priorities, double timeLimitSeconds, int threads, int uniqueCrops) {
            this(cells, targets, locks, priorities, timeLimitSeconds, threads, uniqueCrops, null);
        }

        /** Same request, plus how many of each crop/mutation you already own (ties prefer those). */
        public Request withOwned(Map<String, Long> owned) {
            return new Request(cells, targets, locks, priorities, timeLimitSeconds, threads, uniqueCrops, owned);
        }

        public Request(List<Integer> cells, List<Target> targets, List<Placement> locks,
                       Map<String, Integer> priorities, double timeLimitSeconds, int threads) {
            this(cells, targets, locks, priorities, timeLimitSeconds, threads, 0);
        }
    }

    /**
     * Live search state, sent each time the solver finds a better layout (the SkyShards calculator's
     * "Layouts found / Best score / Could reach" panel). best is the raw layout, not pruned.
     */
    public record Progress(int found, double bestScore, double bound, int spots, int cells,
                           double seconds, double lastImproved, Result best) {}

    public record Result(String status, List<Placement> placements, List<Placement> mutations,
                         int cellsUsed, double score, Map<String, Double> rates, double seconds) {}
}
