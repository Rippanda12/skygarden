// SPDX-License-Identifier: AGPL-3.0-only
package dev.rippanda12.skygarden.solver;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs one solve from a SkyShards-format request JSON (same file solve.py takes), printing a
 * result in the same shape. Used to diff the port against the Python solver.
 * Usage: SolverCli request.json [timeLimitSeconds]
 */
public final class SolverCli {
    public static void main(String[] args) throws Exception {
        JsonObject req = JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
        List<Integer> cells = new ArrayList<>();
        for (JsonElement c : req.getAsJsonArray("cells"))
            cells.add(Grid.cell(c.getAsJsonArray().get(0).getAsInt(), c.getAsJsonArray().get(1).getAsInt()));
        List<Solution.Target> targets = new ArrayList<>();
        for (JsonElement t : req.getAsJsonArray("targets")) {
            JsonObject o = t.getAsJsonObject();
            targets.add(new Solution.Target(o.get("mutation").getAsString(),
                    o.has("maximize") && o.get("maximize").getAsBoolean(),
                    o.has("count") && !o.get("count").isJsonNull() ? o.get("count").getAsInt() : 0));
        }
        List<Solution.Placement> locks = new ArrayList<>();
        if (req.has("locks"))
            for (JsonElement l : req.getAsJsonArray("locks")) {
                JsonObject o = l.getAsJsonObject();
                JsonArray p = o.getAsJsonArray("position");
                locks.add(new Solution.Placement(o.get("name").getAsString(),
                        Grid.cell(p.get(0).getAsInt(), p.get(1).getAsInt()), o.get("size").getAsInt(), true));
            }
        Map<String, Integer> prio = new HashMap<>();
        if (req.has("priorities")) req.getAsJsonObject("priorities").entrySet().forEach(e -> prio.put(e.getKey(), e.getValue().getAsInt()));
        double limit = args.length > 1 ? Double.parseDouble(args[1])
                : req.has("time_limit") ? req.get("time_limit").getAsDouble() : 0;

        Solution.Request request = new Solution.Request(cells, targets, locks, prio, limit, 8);
        if (req.has("owned")) {
            Map<String, Long> owned = new HashMap<>();
            req.getAsJsonObject("owned").entrySet().forEach(e -> owned.put(e.getKey(), e.getValue().getAsLong()));
            request = request.withOwned(owned);
        }
        Solution.Result r = GreenhouseSolver.solve(request);

        JsonObject out = new JsonObject();
        out.addProperty("status", r.status());
        out.addProperty("total_cells_used", r.cellsUsed());
        out.addProperty("score", Math.round(r.score() * 10000) / 10000.0);
        out.add("placements", toJson(r.placements(), "crop"));
        out.add("mutations", toJson(r.mutations(), "mutation"));
        out.addProperty("seconds", r.seconds());
        Gson gson = new GsonBuilder().create();
        System.out.println(gson.toJson(out));
    }

    private static JsonArray toJson(List<Solution.Placement> list, String key) {
        JsonArray a = new JsonArray();
        for (Solution.Placement p : list) {
            JsonObject o = new JsonObject();
            o.addProperty(key, p.name());
            JsonArray pos = new JsonArray();
            pos.add(Grid.row(p.position()));
            pos.add(Grid.col(p.position()));
            o.add("position", pos);
            o.addProperty("size", p.size());
            if (p.locked()) o.addProperty("locked", true);
            a.add(o);
        }
        return a;
    }
}
