package dev.rippanda12.skygarden.plan;

import java.util.List;

/** A stored solve result: crops to place and mutation spots. */
public record ResultSpec(String status, int spots, List<PlacementSpec> placements, List<PlacementSpec> mutations) {}
