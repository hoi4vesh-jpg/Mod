package com.example.craftassistant.automation;

import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CraftPlanner {
    public static final long MAX_TOTAL_CRAFTS = 10_000_000L;

    private final List<RecipeDefinition> recipes;
    private final Map<String, Long> available;
    private final List<PlanStep> steps = new ArrayList<>();
    private final Set<String> recursion = new HashSet<>();
    private final Map<String, MissingAccumulator> missing = new LinkedHashMap<>();
    private long scheduledCrafts;

    private CraftPlanner(List<RecipeDefinition> recipes, Map<String, Long> initialInventory) {
        this.recipes = recipes;
        this.available = new HashMap<>(initialInventory);
    }

    public static Plan create(List<RecipeDefinition> recipes, Map<String, Long> initialInventory,
                              ItemStack target, long targetAmount) throws PlanningException {
        if (target == null || target.isEmpty()) throw new PlanningException("Целевой предмет пустой.");
        if (targetAmount < 1) throw new PlanningException("Количество должно быть больше нуля.");
        CraftPlanner planner = new CraftPlanner(recipes, initialInventory);
        planner.ensure(target, targetAmount);
        List<MissingResource> missingItems = planner.missing.values().stream()
                .map(item -> new MissingResource(item.stack, item.count)).toList();
        return new Plan(planner.steps, planner.scheduledCrafts, missingItems);
    }

    private void ensure(ItemStack item, long wanted) throws PlanningException {
        String key = RecipeStore.fingerprint(item);
        long stock = available.getOrDefault(key, 0L);
        long fromStock = Math.min(stock, wanted);
        available.put(key, stock - fromStock);
        long deficit = wanted - fromStock;
        if (deficit <= 0) return;

        RecipeDefinition recipe = null;
        for (RecipeDefinition candidate : recipes) {
            if (RecipeStore.fingerprint(candidate.output()).equals(key)) {
                recipe = candidate;
                break;
            }
        }

        // If a recipe has not been recorded, treat the missing item as a base resource.
        // The automation will look for it in nearby storage containers.
        if (recipe == null) {
            missing.compute(key, (ignored, current) -> {
                if (current == null) return new MissingAccumulator(item.copy(), deficit);
                current.count += deficit;
                return current;
            });
            return;
        }

        if (!recursion.add(key)) {
            throw new PlanningException("Обнаружен циклический рецепт для «" + item.getName().getString() + "».");
        }

        long outputPerCraft = Math.max(1, recipe.output().getCount());
        long crafts = (deficit + outputPerCraft - 1) / outputPerCraft;
        scheduledCrafts += crafts;
        if (scheduledCrafts > MAX_TOTAL_CRAFTS) {
            recursion.remove(key);
            throw new PlanningException("План превышает лимит " + MAX_TOTAL_CRAFTS + " крафтов. Разбей задачу на части.");
        }

        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            ensure(ingredient.stack(), (long) ingredient.stack().getCount() * crafts);
        }

        recursion.remove(key);
        steps.add(new PlanStep(recipe, crafts));
        available.put(key, crafts * outputPerCraft - deficit);
    }

    public record Plan(List<PlanStep> steps, long scheduledCrafts, List<MissingResource> missingResources) {
        public Plan {
            steps = List.copyOf(steps);
            missingResources = List.copyOf(missingResources);
        }
    }

    public record PlanStep(RecipeDefinition recipe, long crafts) { }

    public record MissingResource(ItemStack stack, long count) {
        public MissingResource { stack = stack.copy(); }
        @Override public ItemStack stack() { return stack.copy(); }
    }

    private static final class MissingAccumulator {
        private final ItemStack stack;
        private long count;
        private MissingAccumulator(ItemStack stack, long count) {
            this.stack = stack.copy();
            this.count = count;
        }
    }

    public static final class PlanningException extends Exception {
        public PlanningException(String message) { super(message); }
    }
}
