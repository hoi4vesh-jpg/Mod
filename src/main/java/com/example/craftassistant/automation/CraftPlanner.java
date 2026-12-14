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

/** Builds a dependency-ordered plan and reports missing base materials without cancelling it. */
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
                              RecipeDefinition selectedRecipe, long targetAmount) throws PlanningException {
        if (selectedRecipe == null || selectedRecipe.output().isEmpty())
            throw new PlanningException("Не выбран корректный рецепт.");
        if (targetAmount < 1) throw new PlanningException("Количество должно быть больше нуля.");
        CraftPlanner planner = new CraftPlanner(recipes, initialInventory);
        planner.ensure(selectedRecipe.output(), targetAmount, selectedRecipe);
        List<MissingResource> missingItems = planner.missing.values().stream()
                .map(item -> new MissingResource(item.stack, item.count)).toList();
        return new Plan(compactAdjacentSteps(planner.steps), planner.scheduledCrafts, missingItems);
    }

    /** Plan a bounded tranche while retaining the whole order in the runner.
     * Only the expansion limit is retryable; cycles must remain visible. */
    public static Plan window(List<RecipeDefinition> recipes, Map<String,Long> stock,
                              RecipeDefinition target,long amount) throws PlanningException {
        if(target==null || amount<1)return create(recipes,stock,target,amount);
        long held=stock.getOrDefault(RecipeStore.matchKey(target.output()),0L);
        long needed=Math.max(0,amount-held);
        while(true){
            try { return create(recipes,stock,target,held+needed); }
            catch(ExpansionLimit limit){
                if(needed<=1)throw limit;
                needed/=2;
            }
        }
    }

    /** Count outstanding crafts of this particular producer after spending
     * stock, including any higher-tier intermediates already present. */
    public static long remainingDemand(List<RecipeDefinition> recipes, Map<String,Long> stock,
                                       RecipeDefinition target, long amount, RecipeDefinition producer)
            throws PlanningException {
        var full=window(recipes,stock,target,amount);
        return full.steps().stream().filter(step -> step.recipe()==producer
                || RecipeStore.signature(step.recipe()).equals(RecipeStore.signature(producer)))
                .mapToLong(PlanStep::crafts).sum();
    }

    /** Count direct repetitions without a target-amount or grid-size cap. */
    public static long directCrafts(RecipeDefinition recipe, Map<String, Long> inventory) {
        if (recipe == null || recipe.ingredients().isEmpty()) return 0;
        Map<String, Long> perCraft = new LinkedHashMap<>();
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            perCraft.merge(RecipeStore.matchKey(ingredient.stack()), (long) ingredient.stack().getCount(), Long::sum);
        }
        long result = MAX_TOTAL_CRAFTS;
        for (var entry : perCraft.entrySet())
            result = Math.min(result, inventory.getOrDefault(entry.getKey(), 0L) / Math.max(1, entry.getValue()));
        return result;
    }

    /** A later stage can compress stock even when earlier inputs are missing.
     * Only consider recipes from the selected target's dependency plan.
     */
    public static Plan readyDownstream(Plan dependencyPlan, Map<String, Long> inventory) {
        for (int i = dependencyPlan.steps().size() - 1; i >= 0; i--) {
            RecipeDefinition recipe = dependencyPlan.steps().get(i).recipe();
            long count = directCrafts(recipe, inventory);
            if (count > 0) return new Plan(List.of(new PlanStep(recipe, count)), count, List.of());
        }
        return null;
    }

    /** Preserve a started producer until its existing inputs are exhausted.
     * Do not start it if the final target is already reached.
     */
    public static Plan continueIntermediate(RecipeDefinition producer, RecipeDefinition target,
                                            Map<String, Long> inventory, long targetAmount) {
        if (producer == null || target == null || RecipeStore.matches(producer.output(), target.output())
                || inventory.getOrDefault(RecipeStore.matchKey(target.output()), 0L) >= targetAmount)
            return null;
        long crafts = directCrafts(producer, inventory);
        // Self-consuming recipes must not be allowed to create an endless stage.
        if (producer.ingredients().stream().anyMatch(i -> RecipeStore.matches(i.stack(), producer.output()))) return null;
        return crafts > 0 ? new Plan(List.of(new PlanStep(producer, crafts)), crafts, List.of()) : null;
    }

    /** Prefer any immediately craftable selected output to making its missing
     * intermediates. Replan from live stock when the returned tranche ends.
     */
    public static Plan createInventoryFirst(List<RecipeDefinition> recipes, Map<String, Long> inventory,
                                            RecipeDefinition selected, long targetAmount) throws PlanningException {
        if (selected == null || selected.output().isEmpty() || targetAmount < 1)
            return create(recipes, inventory, selected, targetAmount);
        long deficit = targetAmount - inventory.getOrDefault(RecipeStore.matchKey(selected.output()), 0L);
        if (deficit <= 0) return new Plan(List.of(), 0, List.of());
        long requiredCrafts = (deficit + selected.output().getCount() - 1) / selected.output().getCount();
        Map<String, Long> perCraft = new LinkedHashMap<>();
        for (RecipeDefinition.Ingredient ingredient : selected.ingredients()) {
            perCraft.merge(RecipeStore.matchKey(ingredient.stack()), (long) ingredient.stack().getCount(), Long::sum);
        }
        long direct = perCraft.isEmpty() ? 0 : requiredCrafts;
        for (var entry : perCraft.entrySet()) {
            direct = Math.min(direct, inventory.getOrDefault(entry.getKey(), 0L) / Math.max(1, entry.getValue()));
        }
        if (direct > 0) return new Plan(List.of(new PlanStep(selected, direct)), direct, List.of());
        Plan full = window(recipes, inventory, selected, targetAmount);
        if (!full.steps().isEmpty() && (full.steps().get(0).recipe().output().getCount()>1
                || directCrafts(full.steps().get(0).recipe(), inventory) == 0)) {
            Plan ready = readyDownstream(full, inventory);
            if (ready != null) return ready;
        }
        return full;
    }

    /**
     * When separate ingredient runs resolve to the same producer and the
     * same recipe is emitted by consecutive ensure() calls, merge those steps
     * into one batch so a 3x3 recipe requiring nine identical items can craft
     * all nine together instead of reopening/rechecking resources nine times.
     * Only adjacent identical recipes are merged; dependency order is retained.
     */
    private static List<PlanStep> compactAdjacentSteps(List<PlanStep> source) {
        List<PlanStep> compact = new ArrayList<>();
        for (PlanStep step : source) {
            if (!compact.isEmpty()) {
                int lastIndex = compact.size() - 1;
                PlanStep previous = compact.get(lastIndex);
                if (RecipeStore.signature(previous.recipe())
                        .equals(RecipeStore.signature(step.recipe()))) {
                    compact.set(lastIndex,
                            new PlanStep(previous.recipe(), previous.crafts() + step.crafts()));
                    continue;
                }
            }
            compact.add(step);
        }
        return List.copyOf(compact);
    }

    private void ensure(ItemStack item, long wanted) throws PlanningException {
        ensure(item, wanted, null);
    }

    private void ensure(ItemStack item, long wanted, RecipeDefinition preferredRecipe) throws PlanningException {
        String key = RecipeStore.matchKey(item);
        long stock = available.getOrDefault(key, 0L);
        long fromStock = Math.min(stock, wanted);
        available.put(key, stock - fromStock);
        long deficit = wanted - fromStock;
        if (deficit <= 0) return;

        RecipeDefinition recipe = preferredRecipe != null
                && RecipeStore.matches(preferredRecipe.output(), item) ? preferredRecipe : null;
        if (recipe == null) {
            // Prefer an exact saved ItemStack (including custom NBT). If the server
            // mutates harmless NBT, prefer the highest configured recipe level,
            // then the most recently recorded matching recipe.
            String exactKey = RecipeStore.fingerprint(item);
            for (int i = recipes.size() - 1; i >= 0; i--) {
                RecipeDefinition candidate = recipes.get(i);
                if (RecipeStore.fingerprint(candidate.output()).equals(exactKey)) {
                    recipe = candidate;
                    break;
                }
            }
        }
        if (recipe == null) {
            for (int i = recipes.size() - 1; i >= 0; i--) {
                RecipeDefinition candidate = recipes.get(i);
                if (RecipeStore.matches(candidate.output(), item)) {
                    if (recipe == null || candidate.level() > recipe.level()) recipe = candidate;
                }
            }
        }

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
            throw new ExpansionLimit();
        }

        // Merge consecutive physically identical inputs BEFORE expanding the
        // next tier. Preserve dependency order, custom NBT and per-slot counts.
        ItemStack run = ItemStack.EMPTY;
        long units = 0;
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            ItemStack stack = ingredient.stack();
            if (units > 0 && !ItemStack.canCombine(run, stack)) {
                ensure(run, units * crafts);
                units = 0;
            }
            run = stack;
            units += stack.getCount();
        }
        if (units > 0) ensure(run, units * crafts);

        recursion.remove(key);
        steps.add(new PlanStep(recipe, crafts));
        long surplus = crafts * outputPerCraft - deficit;
        available.put(key, available.getOrDefault(key, 0L) + surplus);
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

    private static final class ExpansionLimit extends PlanningException {
        ExpansionLimit() { super("Слишком большая цепочка для расчёта одной партии."); }
    }

    public static class PlanningException extends Exception {
        public PlanningException(String message) { super(message); }
    }
}
