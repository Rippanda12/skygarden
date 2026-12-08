package dev.rippanda12.skygarden.plan;

/** A user lock: keep this plant on this cell. */
public record LockSpec(String name, int cell) {}
