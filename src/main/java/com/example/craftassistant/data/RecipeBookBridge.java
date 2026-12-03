package com.example.craftassistant.data;

import net.minecraft.client.MinecraftClient;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeType;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.Identifier;

import java.util.List;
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
            if (ItemStack.canCombine(candidateOutput, expectedOutput) && candidateOutput.getCount() == expectedOutput.getCount()) {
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
        // Some servers synchronize a normal recipe shape with a plain item
        // output and then decorate its NBT server-side. Only try a unique
        // matching shape and output item/count; never collect an unverified result.
        List<CraftingRecipe> possible = matches.stream().filter(candidate -> {
            ItemStack out = candidate.getOutput(client.world.getRegistryManager());
            return out.getItem() == definition.output().getItem()
                    && out.getCount() == definition.output().getCount()
                    && definition.ingredients().stream().allMatch(i -> i.stack().getCount() == 1);
        }).toList();
        return possible.size() == 1 ? Optional.of(possible.get(0)) : Optional.empty();
    }

    /** RecipeManager IDs alone are not evidence of availability in the actual book. */
    public static boolean canUseNativeBook(MinecraftClient client, Recipe<?> recipe, RecipeDefinition definition) {
        if (client == null || client.player == null || client.world == null || recipe == null) return false;
        ItemStack output = recipe.getOutput(client.world.getRegistryManager());
        return com.example.craftassistant.automation.BatchPolicy.nativeBookAllowed(
                recipe.getId().getNamespace(), client.player.getRecipeBook().contains(recipe),
                recipe.isIgnoredInRecipeBook(), ItemStack.canCombine(output, definition.output())
                        && output.getCount() == definition.output().getCount());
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
        // Vanilla matching already validated the shape (including offsets and mirror)
        // or shapeless ingredient multiset. Each occupied vanilla input consumes one.
        if (definition.ingredients().stream().anyMatch(i -> i.stack().getCount() != 1)) return 0;
        long crafts = Long.MAX_VALUE;
        int occupied = 0;
        for (int position = 0; position < 9; position++) {
            ItemStack actual = handler.getSlot(gridStart + position).getStack();
            if (!actual.isEmpty()) {
                occupied++;
                crafts = Math.min(crafts, actual.getCount());
            }
        }
        return occupied == definition.ingredients().size() && occupied > 0 ? crafts : 0;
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
        return ItemStack.canCombine(output, definition.output()) && output.getCount() == definition.output().getCount()
                && definition.ingredients().stream().allMatch(i -> i.stack().getCount() == 1);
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
