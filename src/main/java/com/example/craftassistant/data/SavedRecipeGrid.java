package com.example.craftassistant.data;

import net.minecraft.item.ItemStack;
import net.minecraft.screen.CraftingScreenHandler;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side recipe grid for recipes observed on multiplayer servers.
 *
 * This is intentionally independent from RecipeManager: server-specific
 * recipes are saved from a live 3x3 crafting table and matched against the
 * actual player crafting handler. The server still remains authoritative for
 * producing the result.
 */
public final class SavedRecipeGrid {
    private SavedRecipeGrid() { }

    public record Inspection(boolean matches, int position, String message) { }

    public static Inspection inspect(CraftingScreenHandler handler,
                                     RecipeDefinition recipe,
                                     int gridStart) {
        if (handler == null || recipe == null) {
            return new Inspection(false, -1, "нет обработчика сетки или рецепта");
        }

        Map<Integer, ItemStack> expected = expectedCells(recipe);
        if (expected == null) {
            return new Inspection(false, -1, "рецепт содержит повторную или неверную позицию ячейки");
        }

        for (int position = 0; position < 9; position++) {
            ItemStack wanted = expected.getOrDefault(position, ItemStack.EMPTY);
            ItemStack actual = handler.getSlot(gridStart + position).getStack();

            if (wanted.isEmpty()) {
                if (!actual.isEmpty()) {
                    return new Inspection(false, position,
                            "ячейка " + cellName(position) + " должна быть пустой, но содержит "
                                    + actual.getName().getString() + " ×" + actual.getCount());
                }
                continue;
            }

            if (actual.isEmpty()) {
                return new Inspection(false, position,
                        "ячейка " + cellName(position) + " пуста; ожидалось "
                                + wanted.getName().getString() + " ×" + wanted.getCount());
            }

            if (!RecipeStore.matches(actual, wanted)) {
                return new Inspection(false, position,
                        "в ячейке " + cellName(position) + " лежит "
                                + actual.getName().getString() + ", ожидалось "
                                + wanted.getName().getString());
            }

            if (actual.getCount() < wanted.getCount()) {
                return new Inspection(false, position,
                        "в ячейке " + cellName(position) + " недостаточно предметов: "
                                + actual.getCount() + "/" + wanted.getCount());
            }
        }

        return new Inspection(true, -1, "все 9 ячеек совпадают с локальным рецептом");
    }

    /**
     * Returns the number of complete repetitions represented by the current
     * grid, or zero when any cell differs from the saved server recipe.
     */
    public static long craftsAvailable(CraftingScreenHandler handler,
                                       RecipeDefinition recipe,
                                       int gridStart) {
        if (handler == null || recipe == null) return 0;
        Inspection inspection = inspect(handler, recipe, gridStart);
        if (!inspection.matches()) return 0;

        Map<Integer, ItemStack> expected = expectedCells(recipe);
        long crafts = Long.MAX_VALUE;
        boolean hasIngredients = false;

        for (Map.Entry<Integer, ItemStack> entry : expected.entrySet()) {
            ItemStack actual = handler.getSlot(gridStart + entry.getKey()).getStack();
            int perCraft = Math.max(1, entry.getValue().getCount());
            crafts = Math.min(crafts, actual.getCount() / perCraft);
            hasIngredients = true;
        }

        return hasIngredients && crafts != Long.MAX_VALUE ? crafts : 0;
    }

    /** Exact per-cell quantity, including intentionally empty cells. */
    public static boolean exactBatch(CraftingScreenHandler handler, RecipeDefinition recipe,
                                     int gridStart, long batch) {
        if (batch < 1 || craftsAvailable(handler, recipe, gridStart) != batch) return false;
        for (int position = 0; position < 9; position++) {
            ItemStack wanted = expectedAt(recipe, position);
            ItemStack actual = handler.getSlot(gridStart + position).getStack();
            if (actual.getCount() != (long) wanted.getCount() * batch) return false;
        }
        return true;
    }

    public static ItemStack expectedAt(RecipeDefinition recipe, int position) {
        if (recipe == null || position < 0 || position >= 9) return ItemStack.EMPTY;
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            if (ingredient.gridPosition() == position) return ingredient.stack();
        }
        return ItemStack.EMPTY;
    }

    private static Map<Integer, ItemStack> expectedCells(RecipeDefinition recipe) {
        Map<Integer, ItemStack> expected = new HashMap<>();
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            int position = ingredient.gridPosition();
            if (position < 0 || position >= 9 || expected.containsKey(position)) return null;
            ItemStack stack = ingredient.stack();
            if (stack.isEmpty()) return null;
            expected.put(position, stack);
        }
        return expected;
    }

    private static String cellName(int position) {
        return "(" + (position % 3 + 1) + "," + (position / 3 + 1) + ")";
    }
}
