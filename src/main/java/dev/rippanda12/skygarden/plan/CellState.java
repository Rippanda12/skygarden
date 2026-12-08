package dev.rippanda12.skygarden.plan;

/** What a greenhouse cell needs, comparing what is planted now with a plan. */
public enum CellState {
    /** Slot not unlocked (podzol). */
    LOCKED,
    /** Nothing now, nothing planned. */
    EMPTY,
    /** Plan wants what is already there. */
    KEEP,
    /** Empty now; plan puts a crop here. */
    PLANT,
    /** Something here the plan does not want. */
    CLEAR,
    /** Must stay empty: the target mutation grows here. */
    SPOT,
    /** The target mutation is already here. */
    MUTATION,
    /** Planted, but the plan does not use this cell. */
    IDLE
}
