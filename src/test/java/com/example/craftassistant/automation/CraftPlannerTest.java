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

    @Test void furnaceTierTwoUsesExistingNinetyFurnacesBeforePlanningMore() throws Exception {
        var tierOne = recipe(new ItemStack(Items.FURNACE), new ItemStack(Items.COBBLESTONE, 8));
        var higher = new ItemStack(Items.FURNACE);
        higher.setCustomName(net.minecraft.text.Text.literal("Печь II"));
        ItemStack[] inputs = new ItemStack[9];
        java.util.Arrays.setAll(inputs, i -> new ItemStack(Items.FURNACE));
        var target = recipe(higher, inputs);
        var inventory = Map.of(RecipeStore.matchKey(tierOne.output()), 90L);
        var plan = CraftPlanner.createInventoryFirst(List.of(tierOne, target), inventory, target, 100);
        assertEquals(1, plan.steps().size());
        assertSame(target, plan.steps().get(0).recipe());
        assertEquals(10, plan.steps().get(0).crafts());
        assertTrue(plan.missingResources().isEmpty());
        var next = CraftPlanner.createInventoryFirst(List.of(tierOne, target),
                Map.of(RecipeStore.matchKey(target.output()), 10L), target, 100);
        assertSame(tierOne, next.steps().get(0).recipe());
        assertEquals(810, next.steps().get(0).crafts());
    }

    @Test void inventoryFirstDoesNotExceedTargetRemainder() throws Exception {
        var target = recipe(new ItemStack(Items.STICK, 4), new ItemStack(Items.OAK_PLANKS));
        var plan = CraftPlanner.createInventoryFirst(List.of(target),
                Map.of(RecipeStore.matchKey(target.output()), 7L,
                       RecipeStore.matchKey(new ItemStack(Items.OAK_PLANKS)), 64L), target, 10);
        assertEquals(1, plan.steps().get(0).crafts());
    }

    @Test void inventoryFirstFallsBackToDependenciesWhenNoFullGridPossible() throws Exception {
        var intermediate = recipe(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_LOG));
        var target = recipe(new ItemStack(Items.STICK), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS));
        var plan = CraftPlanner.createInventoryFirst(List.of(intermediate, target),
                Map.of(RecipeStore.matchKey(intermediate.output()), 1L), target, 10);
        assertSame(intermediate, plan.steps().get(0).recipe());
        assertEquals(19, plan.steps().get(0).crafts());
    }

    @Test void drainsIntermediateBeforeReturningToTarget() {
        var tierOne = recipe(new ItemStack(Items.FURNACE), new ItemStack(Items.COBBLESTONE, 8));
        var higher = new ItemStack(Items.FURNACE);
        higher.setCustomName(net.minecraft.text.Text.literal("Печь II"));
        ItemStack[] inputs = new ItemStack[9];
        java.util.Arrays.setAll(inputs, i -> new ItemStack(Items.FURNACE));
        var target = recipe(higher, inputs);
        var inventory = Map.of(RecipeStore.matchKey(tierOne.output()), 64L,
                               RecipeStore.matchKey(new ItemStack(Items.COBBLESTONE)), 1024L);
        var tranche = CraftPlanner.continueIntermediate(tierOne, target, inventory, 100);
        assertNotNull(tranche);
        assertSame(tierOne, tranche.steps().get(0).recipe());
        assertEquals(128, tranche.steps().get(0).crafts());
        assertNull(CraftPlanner.continueIntermediate(tierOne, target,
                Map.of(RecipeStore.matchKey(tierOne.output()), 192L), 100));
        assertNull(CraftPlanner.continueIntermediate(tierOne, target,
                Map.of(RecipeStore.matchKey(target.output()), 100L,
                       RecipeStore.matchKey(new ItemStack(Items.COBBLESTONE)), 1024L), 100));
    }

    @Test void quickCraftCountsAllInventoryInputsRegardlessOfExistingOutput() {
        var target = recipe(new ItemStack(Items.STICK, 4), new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS));
        assertEquals(128, CraftPlanner.directCrafts(target,
                Map.of(RecipeStore.matchKey(new ItemStack(Items.OAK_PLANKS)), 256L,
                       RecipeStore.matchKey(target.output()), 999L)));
        assertEquals(0, CraftPlanner.directCrafts(target, Map.of()));
    }

    @Test void fourthTierUsesStockOfFirstTierBeforeSearchingForRawMaterials() throws Exception {
        var one = recipe(new ItemStack(Items.FURNACE), new ItemStack(Items.COBBLESTONE, 8));
        var twoItem = new ItemStack(Items.FURNACE);
        twoItem.setCustomName(net.minecraft.text.Text.literal("Печь II"));
        var threeItem = new ItemStack(Items.FURNACE);
        threeItem.setCustomName(net.minecraft.text.Text.literal("Печь III"));
        var fourItem = new ItemStack(Items.FURNACE);
        fourItem.setCustomName(net.minecraft.text.Text.literal("Печь IV"));
        var two = recipe(twoItem, new ItemStack(one.output().getItem(), 9));
        var threeInput = twoItem.copy(); threeInput.setCount(9);
        var fourInput = threeItem.copy(); fourInput.setCount(9);
        var three = recipe(threeItem, threeInput);
        var four = recipe(fourItem, fourInput);
        var recipes = List.of(one,two,three,four);
        var stock = Map.of(RecipeStore.matchKey(one.output()), 35L*64);
        var plan = CraftPlanner.createInventoryFirst(recipes, stock, four, 100);
        assertSame(two,plan.steps().get(0).recipe());
        assertEquals(248,plan.steps().get(0).crafts());
        var next = Map.of(RecipeStore.matchKey(twoItem),248L);
        assertSame(three,CraftPlanner.createInventoryFirst(recipes,next,four,100).steps().get(0).recipe());
        var finalStock = Map.of(RecipeStore.matchKey(threeItem),27L);
        assertSame(four,CraftPlanner.createInventoryFirst(recipes,finalStock,four,100).steps().get(0).recipe());
    }

    @Test void capacitySelectionUsesOnlyReadyRecipesInTargetPlan() throws Exception {
        var one = recipe(new ItemStack(Items.FURNACE), new ItemStack(Items.COBBLESTONE, 8));
        var higher = new ItemStack(Items.FURNACE);
        higher.setCustomName(net.minecraft.text.Text.literal("Печь II"));
        var two = recipe(higher,new ItemStack(Items.FURNACE,9));
        var unrelated = recipe(new ItemStack(Items.STICK),new ItemStack(Items.COBBLESTONE));
        var stock = Map.of(RecipeStore.matchKey(one.output()),64L,
                           RecipeStore.matchKey(new ItemStack(Items.COBBLESTONE)),64L);
        var full = CraftPlanner.create(List.of(one,two,unrelated),stock,two,100);
        assertSame(two,CraftPlanner.readyDownstream(full,stock).steps().get(0).recipe());
        assertNull(CraftPlanner.readyDownstream(full,Map.of()));
    }

    @Test void rejectsCyclicRecipes() {
        var a = recipe(new ItemStack(Items.STICK), new ItemStack(Items.OAK_PLANKS));
        var b = recipe(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.STICK));
        assertThrows(CraftPlanner.PlanningException.class,
                () -> CraftPlanner.create(List.of(a, b), Map.of(), a, 1));
    }
}
