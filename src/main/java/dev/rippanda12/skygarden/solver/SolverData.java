// SPDX-License-Identifier: AGPL-3.0-only
// Ported from SkyShards-Solver (gamedata.py, models/crops.py, engine.py priorities).
package dev.rippanda12.skygarden.solver;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Crop and mutation definitions from SkyShards' data.json, plus default crop priorities. */
public final class SolverData {
    public record Req(String crop, int count) {}

    public record Crop(String name, int size, String ground) {}

    public record Mutation(String name, int size, String ground, List<Req> requirements,
                           boolean requiresZeroAdjacent, String special, double spawnWeight) {}

    public final Map<String, Crop> crops = new LinkedHashMap<>();
    public final Map<String, Mutation> mutations = new LinkedHashMap<>();
    public final Map<String, Integer> defaultPriorities = new LinkedHashMap<>();

    private static SolverData instance;

    public static synchronized SolverData get() {
        if (instance == null) instance = load();
        return instance;
    }

    private static SolverData load() {
        SolverData d = new SolverData();
        JsonObject root = read("data.json").getAsJsonObject();
        for (var e : root.getAsJsonObject("crops").entrySet()) {
            JsonObject c = e.getValue().getAsJsonObject();
            d.crops.put(e.getKey(), new Crop(e.getKey(), intOr(c, "size", 1), strOr(c, "ground", "farmland")));
        }
        for (var e : root.getAsJsonObject("mutations").entrySet()) {
            JsonObject m = e.getValue().getAsJsonObject();
            List<Req> reqs = new ArrayList<>();
            if (m.has("requirements")) {
                for (JsonElement r : m.getAsJsonArray("requirements")) {
                    JsonObject o = r.getAsJsonObject();
                    reqs.add(new Req(o.get("crop").getAsString(), o.get("count").getAsInt()));
                }
            }
            String special = m.has("special") && !m.get("special").isJsonNull() ? m.get("special").getAsString() : null;
            d.mutations.put(e.getKey(), new Mutation(e.getKey(), intOr(m, "size", 1), strOr(m, "ground", "farmland"),
                    Collections.unmodifiableList(reqs), "requires_zero_adjacent".equals(special), special,
                    m.has("spawn_weight") ? m.get("spawn_weight").getAsDouble() : 0));
        }
        for (var e : read("default_priorities.json").getAsJsonObject().entrySet())
            d.defaultPriorities.put(e.getKey(), e.getValue().getAsInt());
        return d;
    }

    private static JsonElement read(String file) {
        try (InputStream in = SolverData.class.getResourceAsStream("/assets/skygarden/solver/" + file)) {
            if (in == null) throw new IllegalStateException("missing solver resource " + file);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int intOr(JsonObject o, String k, int d) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsInt() : d;
    }

    private static String strOr(JsonObject o, String k, String d) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : d;
    }

    public int sizeOf(String name) {
        if (crops.containsKey(name)) return crops.get(name).size();
        if (mutations.containsKey(name)) return mutations.get(name).size();
        throw new IllegalArgumentException("Unknown crop/mutation '" + name + "'");
    }
}
