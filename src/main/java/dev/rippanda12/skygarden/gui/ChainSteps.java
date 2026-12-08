package dev.rippanda12.skygarden.gui;

import dev.rippanda12.skygarden.Lifecycle;
import dev.rippanda12.skygarden.PlanStores;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.plan.PlanChain;
import dev.rippanda12.skygarden.plan.PlanDraft;
import dev.rippanda12.skygarden.plan.TargetSpec;

import java.util.ArrayList;
import java.util.List;

/** Where each plan of the chain stands, and which can be started now (in parallel on free greenhouses). */
final class ChainSteps {
    private ChainSteps() {}

    /** null (not started), "planting", "growing" or "done". */
    static String state(PlanDraft d) {
        if (d.savedPlanId == null) return null;
        return PlanStores.current().flatMap(st -> st.get(d.savedPlanId)).map(p -> p.stage).orElse(null);
    }

    /** Every ingredient step it needs is harvested. */
    static boolean ready(PlanChain c, int k) {
        for (int j : c.dependsOn(k)) if (!"done".equals(state(c.steps.get(j)))) return false;
        return true;
    }

    /** Names of the unfinished steps step k waits for. */
    static String waitingFor(PlanChain c, int k) {
        List<String> out = new ArrayList<>();
        for (int j : c.dependsOn(k)) if (!"done".equals(state(c.steps.get(j)))) out.add(label(c.steps.get(j)));
        return String.join(", ", out);
    }

    /** Steps other than the open one that can be planted right now on a free greenhouse. */
    static List<Integer> startable(PlanChain c) {
        List<Integer> out = new ArrayList<>();
        for (int k = 0; k < c.steps.size(); k++) {
            PlanDraft d = c.steps.get(k);
            if (k == c.index || state(d) != null || !ready(c, k)) continue;
            if (Lifecycle.active(d.plot).isPresent()) continue;
            out.add(k);
        }
        return out;
    }

    static String label(PlanDraft d) {
        StringBuilder sb = new StringBuilder();
        for (TargetSpec t : d.targets()) {
            if (sb.length() > 0) sb.append(" + ");
            sb.append(MutationPicker.label(t.mutation()));
        }
        return sb.toString();
    }

    static PlanChain chain() {
        return Planner.chain();
    }
}
