package dev.rippanda12.skygarden.emi;

import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler;
import dev.rippanda12.skygarden.Planner;
import dev.rippanda12.skygarden.SkyGarden;
import dev.rippanda12.skygarden.gui.PlannerScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.List;

/**
 * Garden mutation recipes in EMI; "+" on one opens the greenhouse planner aimed at that mutation.
 * Recipes are deferred so they are built after every plugin's register(), by which point
 * SkyEMI (if installed) has published its item stacks.
 */
public final class SkyGardenEmi implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        registry.addCategory(GardenRecipe.CATEGORY);
        registry.addDeferredRecipes(add -> {
            var recipes = GardenRecipe.generateAll();
            recipes.forEach(add);
            SkyGarden.LOGGER.info("Registered {} garden mutation recipes with EMI", recipes.size());
        });
        registry.addRecipeHandler(null, new Handler<>());
        for (MenuType<?> type : List.of(MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
                MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6))
            registry.addRecipeHandler(type, new Handler<>());
    }

    /** SkyShards name of the recipe's output mutation, or null. */
    static String mutation(EmiRecipe recipe) {
        if (!(recipe instanceof GardenRecipe g)) return null;
        String name = Planner.toSolver(g.mutationId);
        return name == null ? null : Planner.resolveMutation(name);
    }

    static final class Handler<T extends AbstractContainerMenu> implements EmiRecipeHandler<T> {
        @Override
        public EmiPlayerInventory getInventory(AbstractContainerScreen<T> screen) {
            return new EmiPlayerInventory(List.of());
        }

        @Override
        public boolean supportsRecipe(EmiRecipe recipe) {
            return mutation(recipe) != null;
        }

        @Override
        public boolean canCraft(EmiRecipe recipe, EmiCraftContext<T> context) {
            return true;
        }

        @Override
        public boolean craft(EmiRecipe recipe, EmiCraftContext<T> context) {
            String m = mutation(recipe);
            if (m == null) return false;
            Minecraft.getInstance().execute(() -> PlannerScreen.open(m));
            return true;
        }

        @Override
        public List<ClientTooltipComponent> getTooltip(EmiRecipe recipe, EmiCraftContext<T> context) {
            return List.of(ClientTooltipComponent.create(Component.literal("Plan in greenhouse").getVisualOrderText()));
        }
    }
}
