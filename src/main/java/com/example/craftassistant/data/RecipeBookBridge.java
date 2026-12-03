package com.example.craftassistant.data;

import net.minecraft.client.MinecraftClient;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.ShapelessRecipe;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Bridges recorded visible recipes to the server-synchronised vanilla recipe
 * book. When possible, automation asks the server to fill the grid itself
 * (the same operation as shift-clicking a recipe-book entry).
 */
public final class RecipeBookBridge {
    private RecipeBookBridge() { }

    public static String findRecipeId(MinecraftClient client,
                                      CraftingScreenHandler handler,
                                      ItemStack expectedOutput) {
        if (client == null || client.world == null || handler == null
                || expectedOutput == null || expectedOutput.isEmpty()) return "";

        CraftingInventory input = inventoryFromHandler(handler);
        List<CraftingRecipe> matches = client.world.getRecipeManager()
                .getAllMatches(RecipeType.CRAFTING, input, client.world);

        for (CraftingRecipe candidate : matches) {
            ItemStack candidateOutput = candidate.getOutput(client.world.getRegistryManager());
            if (RecipeStore.matches(candidateOutput, expectedOutput)) {
                return candidate.getId().toString();
            }
        }
        return "";
    }

    public static Optional<Recipe<?>> resolve(MinecraftClient client,
                                               ScreenHandler currentHandler,
                                               RecipeDefinition definition,
                                               RecipeStore store) {
        if (client == null || client.world == null || currentHandler == null
                || definition == null || definition.output().isEmpty()) {
            return Optional.empty();
        }

        CraftingInventory input = inventoryFromDefinition(currentHandler, definition);

        if (!definition.recipeId().isBlank()) {
            Identifier id = Identifier.tryParse(definition.recipeId());
            if (id != null) {
                Optional<? extends Recipe<?>> stored = client.world.getRecipeManager().get(id);
                if (stored.isPresent() && isMatchingRecipe(stored.get(), input, client, definition)) {
                    return Optional.of(stored.get());
                }
            }
        }

        List<CraftingRecipe> matches = client.world.getRecipeManager()
                .getAllMatches(RecipeType.CRAFTING, input, client.world);

        for (CraftingRecipe candidate : matches) {
            if (isMatchingRecipe(candidate, input, client, definition)) {
                String discoveredId = candidate.getId().toString();
                if (!discoveredId.equals(definition.recipeId())) {
                    definition.setRecipeId(discoveredId);
                    if (store != null) store.save();
                }
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    public static boolean gridMatchesInputs(Recipe<?> recipe,
                                             MinecraftClient client,
                                             CraftingScreenHandler handler) {
        if (recipe == null || client == null || client.world == null || handler == null) return false;
        return matchesCraftingRecipe(recipe, inventoryFromHandler(handler), client.world);
    }

    public static boolean gridMatches(Recipe<?> recipe,
                                      MinecraftClient client,
                                      CraftingScreenHandler handler,
                                      int resultSlot) {
        if (!gridMatchesInputs(recipe, client, handler)) return false;
        ItemStack expected = recipe.getOutput(client.world.getRegistryManager());
        ItemStack shown = handler.getSlot(resultSlot).getStack();
        return !shown.isEmpty() && RecipeStore.matches(expected, shown);
    }

    public static long craftsAvailableInGrid(Recipe<?> serverRecipe,
                                              RecipeDefinition definition,
                                              CraftingScreenHandler handler,
                                              int gridStart) {
        if (serverRecipe instanceof ShapelessRecipe) {
            Map<String, Long> required = new LinkedHashMap<>();
            Map<String, Long> available = new LinkedHashMap<>();

            for (RecipeDefinition.Ingredient ingredient : definition.ingredients()) {
                required.merge(RecipeStore.matchKey(ingredient.stack()),
                        (long) Math.max(1, ingredient.stack().getCount()), Long::sum);
            }
            for (int position = 0; position < 9; position++) {
                ItemStack actual = handler.getSlot(gridStart + position).getStack();
                if (!actual.isEmpty()) {
                    available.merge(RecipeStore.matchKey(actual), (long) actual.getCount(), Long::sum);
                }
            }

            long crafts = Long.MAX_VALUE;
            for (Map.Entry<String, Long> entry : required.entrySet()) {
                crafts = Math.min(crafts, available.getOrDefault(entry.getKey(), 0L) / entry.getValue());
            }
            return crafts == Long.MAX_VALUE ? 0 : crafts;
        }

        // Shaped recipes must satisfy every saved grid position separately.
        long crafts = Long.MAX_VALUE;
        boolean found = false;
        for (RecipeDefinition.Ingredient ingredient : definition.ingredients()) {
            ItemStack actual = handler.getSlot(gridStart + ingredient.gridPosition()).getStack();
            if (actual.isEmpty()) return 0;
            int perCraft = Math.max(1, ingredient.stack().getCount());
            crafts = Math.min(crafts, actual.getCount() / perCraft);
            found = true;
        }
        return found && crafts != Long.MAX_VALUE ? crafts : 0;
    }

    @SuppressWarnings("unchecked")
    private static boolean matchesCraftingRecipe(Recipe<?> recipe,
                                                  CraftingInventory input,
                                                  net.minecraft.world.World world) {
        // Recipe<?> erases the inventory type. This bridge is only called after
        // verifying the crafting recipe type, whose input is CraftingInventory.
        return ((Recipe<CraftingInventory>) recipe).matches(input, world);
    }

    private static boolean isMatchingRecipe(Recipe<?> candidate,
                                             CraftingInventory input,
                                             MinecraftClient client,
                                             RecipeDefinition definition) {
        if (!candidate.getType().equals(RecipeType.CRAFTING)
                || !matchesCraftingRecipe(candidate, input, client.world)) return false;
        ItemStack output = candidate.getOutput(client.world.getRegistryManager());
        return RecipeStore.matches(output, definition.output());
    }

    private static CraftingInventory inventoryFromDefinition(ScreenHandler handler,
                                                               RecipeDefinition definition) {
        CraftingInventory input = new CraftingInventory(handler, 3, 3);
        for (RecipeDefinition.Ingredient ingredient : definition.ingredients()) {
            if (ingredient.gridPosition() >= 0 && ingredient.gridPosition() < 9) {
                input.setStack(ingredient.gridPosition(), ingredient.stack().copy());
            }
        }
        return input;
    }

    private static CraftingInventory inventoryFromHandler(CraftingScreenHandler handler) {
        CraftingInventory input = new CraftingInventory(handler, 3, 3);
        int start = handler.getCraftingResultSlotIndex() + 1;
        for (int position = 0; position < 9; position++) {
            input.setStack(position, handler.getSlot(start + position).getStack().copy());
        }
        return input;
    }
}
