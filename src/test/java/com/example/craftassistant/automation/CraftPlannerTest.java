package com.example.craftassistant.automation;

import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class CraftPlannerTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    private static RecipeDefinition recipe(ItemStack output, ItemStack... ingredients) {
        var cells = new java.util.ArrayList<RecipeDefinition.Ingredient>();
        for (int i = 0; i < ingredients.length; i++) cells.add(new RecipeDefinition.Ingredient(i, ingredients[i]));
        return new RecipeDefinition("test", "default", 0, output, cells);
    }

    @Test void targetAlreadyInInventoryNeedsNoCraft() throws Exception {
        var target = recipe(new ItemStack(Items.STICK, 4), new ItemStack(Items.OAK_PLANKS));
        var plan = CraftPlanner.create(List.of(target),
                Map.of(RecipeStore.matchKey(target.output()), 8L), target, 8);
        assertTrue(plan.steps().isEmpty());
        assertTrue(plan.missingResources().isEmpty());
    }

    @Test void aggregatesRepeatedIntermediateRecipesInDependencyOrder() throws Exception {
        var intermediate = recipe(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_LOG));
        var target = recipe(new ItemStack(Items.STICK), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS));
        var plan = CraftPlanner.create(List.of(intermediate, target), Map.of(), target, 3);
        assertEquals(2, plan.steps().size());
        assertSame(intermediate, plan.steps().get(0).recipe());
        assertEquals(6, plan.steps().get(0).crafts());
        assertSame(target, plan.steps().get(1).recipe());
        assertEquals(3, plan.steps().get(1).crafts());
        assertEquals(6, plan.missingResources().get(0).count());
    }

    @Test void usesExistingIngredientsAndRoundsOutputBatchesUp() throws Exception {
        var target = recipe(new ItemStack(Items.STICK, 4), new ItemStack(Items.OAK_PLANKS, 2));
        var plan = CraftPlanner.create(List.of(target),
                Map.of(RecipeStore.matchKey(new ItemStack(Items.OAK_PLANKS)), 3L), target, 5);
        assertEquals(2, plan.steps().get(0).crafts());
        assertEquals(1, plan.missingResources().get(0).count());
    }

    @Test void rejectsCyclicRecipes() {
        var a = recipe(new ItemStack(Items.STICK), new ItemStack(Items.OAK_PLANKS));
        var b = recipe(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.STICK));
        assertThrows(CraftPlanner.PlanningException.class,
                () -> CraftPlanner.create(List.of(a, b), Map.of(), a, 1));
    }
}
