package dev.rippanda12.skygarden.plan;

import java.util.List;

/**
 * One saved state of a plan: the inputs to the solver and what it found. uniqueCrops and freed were
 * added later, so older files read them as null.
 */
public record PlanVersion(long saved, TargetSpec target, boolean keepPlanted, List<LockSpec> userLocks,
                          List<Integer> blocked, ResultSpec result, Integer uniqueCrops, List<Integer> freed,
                          List<TargetSpec> extraTargets) {
    public PlanVersion(long saved, TargetSpec target, boolean keepPlanted, List<LockSpec> userLocks,
                       List<Integer> blocked, ResultSpec result, Integer uniqueCrops, List<Integer> freed) {
        this(saved, target, keepPlanted, userLocks, blocked, result, uniqueCrops, freed, List.of());
    }

    public PlanVersion(long saved, TargetSpec target, boolean keepPlanted, List<LockSpec> userLocks,
                       List<Integer> blocked, ResultSpec result) {
        this(saved, target, keepPlanted, userLocks, blocked, result, 0, List.of());
    }
}
