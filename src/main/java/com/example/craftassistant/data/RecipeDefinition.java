package com.example.craftassistant.data;

import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A recipe captured from the live 3x3 crafting table. */
public final class RecipeDefinition {
    private String label;
    private String group;
    private int level;
    private final ItemStack output;
    private final List<Ingredient> ingredients;
    private String recipeId;
    private final String signature;

    public RecipeDefinition(String label, String group, int level, ItemStack output, List<Ingredient> ingredients) {
        this(label, group, level, output, ingredients, "");
    }

    public RecipeDefinition(String label, String group, int level, ItemStack output,
                            List<Ingredient> ingredients, String recipeId) {
        this.label = label == null ? "" : label;
        this.group = group == null ? "default" : group;
        this.level = Math.max(0, level);
        this.output = output.copy();
        this.recipeId = recipeId == null ? "" : recipeId.trim();
        this.ingredients = new ArrayList<>();
        for (Ingredient ingredient : ingredients) {
            this.ingredients.add(ingredient);
        }
        // Physical ingredients/output are immutable. Renaming or relinking a
        // recipe must not change its saved chest key or re-serialize its NBT.
        this.signature = RecipeStore.computeSignature(this);
    }

    String signature() { return signature; }
    public String label() { return label; }
    public String group() { return group; }
    public int level() { return level; }
    public ItemStack output() { return output.copy(); }
    public List<Ingredient> ingredients() { return Collections.unmodifiableList(ingredients); }
    public String recipeId() { return recipeId; }

    public void setRecipeId(String id) {
        this.recipeId = id == null ? "" : id.trim();
    }

    public void setMetadata(String newLabel, String newGroup, int newLevel) {
        this.label = newLabel == null ? "" : newLabel.trim();
        this.group = newGroup == null || newGroup.isBlank() ? "default" : newGroup.trim();
        this.level = Math.max(0, newLevel);
    }

    public record Ingredient(int gridPosition, ItemStack stack) {
        @Override public ItemStack stack() { return stack.copy(); }
        public Ingredient {
            stack = stack.copy();
        }
    }
}
