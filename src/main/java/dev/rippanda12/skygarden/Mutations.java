package dev.rippanda12.skygarden;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Mutation rules from the bundled assets/skygarden/garden.json. */
public final class Mutations {
    public record Req(String item, int count) {}

    public record Mutation(String id, String name, String surface, int width, int height,
                           List<Req> reqs, boolean lonely, boolean special) {
        public boolean allowsSoil(String soil) {
            if (soil == null) return false;
            String s = soil.replace('_', ' ');
            for (String part : surface.toLowerCase(Locale.ROOT).split(",")) {
                if (s.equals(part.strip())) return true;
            }
            return false;
        }
    }

    private static final Map<String, Mutation> BY_ID = new LinkedHashMap<>();
    /** Normalised name ("donoteatshroom") to ID. */
    private static final Map<String, String> BY_KEY = new HashMap<>();

    private Mutations() {}

    public static void load() {
        try (var in = Mutations.class.getResourceAsStream("/assets/skygarden/garden.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement el : root.getAsJsonArray("crops")) {
                JsonObject m = el.getAsJsonObject();
                String id = m.get("id").getAsString();
                List<Req> reqs = new ArrayList<>();
                boolean lonely = false, special = false;
                for (JsonElement r : m.getAsJsonArray("needs")) {
                    JsonObject o = r.getAsJsonObject();
                    if (o.has("crop")) reqs.add(new Req(o.get("crop").getAsString(), o.get("n").getAsInt()));
                    else if (o.get("note").getAsString().contains("0 adjacent")) lonely = true;
                    else special = true;
                }
                int w = 1, h = 1;
                if (m.has("footprint")) {
                    w = m.getAsJsonArray("footprint").get(0).getAsInt();
                    h = m.getAsJsonArray("footprint").get(1).getAsInt();
                }
                String name = m.get("label").getAsString();
                BY_ID.put(id, new Mutation(id, name, soilText(m), w, h, reqs, lonely, special));
                BY_KEY.put(key(name), id);
                BY_KEY.put(key(id), id);
            }
            SkyGarden.LOGGER.info("Loaded {} mutations", BY_ID.size());
        } catch (Exception e) {
            SkyGarden.LOGGER.error("Could not load garden.json", e);
        }
    }

    /** "Farmland, Sand" from the soil list. */
    public static String soilText(JsonObject crop) {
        List<String> parts = new ArrayList<>();
        for (JsonElement s : crop.getAsJsonArray("soil")) {
            StringBuilder b = new StringBuilder();
            for (String w : s.getAsString().split(" ")) {
                if (w.isEmpty()) continue;
                if (!b.isEmpty()) b.append(' ');
                b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
            parts.add(b.toString());
        }
        return String.join(", ", parts);
    }

    public static Iterable<Mutation> all() {
        return BY_ID.values();
    }

    public static Mutation get(String id) {
        return BY_ID.get(id);
    }

    /** Mutation ID for a head name like "donoteatshroom3" or "ashwreath", or null. */
    public static String fromHeadName(String headName) {
        return BY_KEY.get(key(headName));
    }

    /** Lowercase letters only: drops case, punctuation, spaces and growth-stage digits. */
    public static String key(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }
}
