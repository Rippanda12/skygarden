package dev.rippanda12.skygarden.plan;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlanChainTest {
    private static PlanDraft target(String m) {
        PlanDraft d = new PlanDraft();
        d.plot = 5;
        d.target = new TargetSpec(m, true, 0);
        return d;
    }

    private static List<String> names(PlanChain c) {
        return c.steps.stream().flatMap(s -> s.targets().stream()).map(TargetSpec::mutation).toList();
    }

    @Test void ingredientsComeFirstFinalLast() {
        PlanChain c = PlanChain.build(target("phantomleaf"), List.of(5));
        List<String> n = names(c);
        assertEquals("phantomleaf", n.getLast());
        assertTrue(n.indexOf("chloronite") <= n.indexOf("chorus_fruit"));
        assertTrue(n.indexOf("chorus_fruit") < n.indexOf("phantomleaf"));
        assertTrue(n.contains("shellfruit"));
        assertEquals(n.size(), n.stream().distinct().count());
        assertEquals(0, c.index);
    }

    @Test void countsComeFromTheSolvedNextStep() {
        PlanDraft fin = target("coalroot");
        fin.result = new ResultSpec("OPTIMAL", 12, List.of(
                new PlacementSpec("ashwreath", 0, 1, false), new PlacementSpec("ashwreath", 1, 1, false),
                new PlacementSpec("scourroot", 2, 1, false), new PlacementSpec("wheat", 3, 1, false)), List.of());
        PlanChain c = PlanChain.build(fin, List.of(5));
        TargetSpec ash = c.steps.stream().flatMap(s -> s.targets().stream())
                .filter(t -> t.mutation().equals("ashwreath")).findFirst().orElseThrow();
        assertFalse(ash.maximize());
        assertEquals(2, ash.count());
    }

    @Test void ingredientStepsUseOtherGreenhouses() {
        PlanChain c = PlanChain.build(target("coalroot"), List.of(5, 6));
        assertEquals(5, c.steps.getLast().plot);
        assertEquals(6, c.steps.getFirst().plot);
    }

    @Test void sameDepthIngredientsShareOneGreenhouse() {
        PlanChain c = PlanChain.build(target("coalroot"), List.of(5));
        // coalroot needs ashwreath and scourroot: one plot grows both at once, then coalroot.
        assertEquals(2, c.steps.size());
        assertEquals(2, c.steps.getFirst().targets().size());
    }

    @Test void sameDepthIngredientsSplitOverGreenhouses() {
        PlanChain c = PlanChain.build(target("coalroot"), List.of(5, 6));
        assertEquals(3, c.steps.size());
        assertNotEquals(c.steps.get(0).plot, c.steps.get(1).plot);
        assertTrue(c.dependsOn(2).containsAll(List.of(0, 1)));
        assertTrue(c.dependsOn(1).isEmpty());
    }

    @Test void noMutationIngredientsMeansSingleStep() {
        assertEquals(1, PlanChain.build(target("ashwreath"), List.of(5)).steps.size());
    }

    @Test void removeStepKeepsIndexValid() {
        PlanChain c = PlanChain.build(target("coalroot"), List.of(5));
        c.index = c.steps.size() - 1;
        c.remove(c.index);
        assertTrue(c.index < c.steps.size());
    }
}
