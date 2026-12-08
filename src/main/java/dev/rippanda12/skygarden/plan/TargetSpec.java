package dev.rippanda12.skygarden.plan;

/** What to grow: maximize, or exactly count (SkyShards name). */
public record TargetSpec(String mutation, boolean maximize, int count) {}
