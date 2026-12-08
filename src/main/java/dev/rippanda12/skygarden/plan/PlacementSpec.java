package dev.rippanda12.skygarden.plan;

/** A plant or mutation spot at a top-left cell. */
public record PlacementSpec(String name, int cell, int size, boolean locked) {}
