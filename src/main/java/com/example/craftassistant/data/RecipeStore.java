package com.example.craftassistant.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.StringNbtReader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class RecipeStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-recipes.json");
    private final List<RecipeDefinition> recipes = new ArrayList<>();
    private int chestSearchRadius = 4;
    private int actionDelayTicks = 0;
    private int clickBurstSize = 8;
    private boolean interfaceHidden;
    public boolean isInterfaceHidden() { return interfaceHidden; }
    public void setInterfaceHidden(boolean hidden) { interfaceHidden = hidden; save(); }
    private boolean autoSpeedEnabled = true;
    private String quickRecipeSignature = "";
    private String lastSelectedRecipeSignature = "";
    private int maxContainerSweeps = 3;
    private ResourceSource resourceSource = ResourceSource.CONTAINERS;
    private String pickaxeStorageTitle = "";
    private int pickaxeStorageRows;

    private final java.util.Map<String,List<BlockPos>> craftChests=new java.util.LinkedHashMap<>();

    public List<BlockPos> craftChests(String scope,RecipeDefinition recipe){
        return recipe==null ? List.of() : craftChests.getOrDefault(scope+"|"+signature(recipe),List.of());
    }

    public BlockPos craftChest(String scope,RecipeDefinition recipe){
        var pins=craftChests(scope,recipe);
        return pins.isEmpty()?null:pins.get(0);
    }

    public void bindCraftChest(String scope,RecipeDefinition recipe,BlockPos pos){
        if(scope.isEmpty()||recipe==null)return;
        String key=scope+"|"+signature(recipe);
        if(pos==null)craftChests.remove(key);
        else {
            var pins=new ArrayList<>(craftChests(scope,recipe));
            if(pins.contains(pos))return;
            pins.add(pos.toImmutable());
            craftChests.put(key,List.copyOf(pins));
        }
        save();
    }

    public void removeCraftChest(String scope,RecipeDefinition recipe,BlockPos pos){
        var pins=new ArrayList<>(craftChests(scope,recipe));
        if(!pins.remove(pos))return;
        String key=scope+"|"+signature(recipe);
        if(pins.isEmpty())craftChests.remove(key);
        else craftChests.put(key,List.copyOf(pins));
        save();
    }

    public void load() {
        craftChests.clear();
        recipes.clear();
        if (!Files.exists(file)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            chestSearchRadius = Math.max(1, Math.min(5, intOr(root, "chestSearchRadius", 4)));
            actionDelayTicks = Math.max(0, Math.min(20, intOr(root, "actionDelayTicks", 0)));
            clickBurstSize = Math.max(1, Math.min(32, intOr(root, "clickBurstSize", 8)));
            interfaceHidden = boolOr(root, "interfaceHidden", false);
            autoSpeedEnabled = boolOr(root, "autoSpeedEnabled", true);
            quickRecipeSignature = stringOr(root, "quickRecipeSignature", "");
            lastSelectedRecipeSignature = stringOr(root, "lastSelectedRecipeSignature", "");
            maxContainerSweeps = Math.max(1, Math.min(20, intOr(root, "maxContainerSweeps", 3)));
            resourceSource = ResourceSource.parse(stringOr(root, "resourceSource", "CONTAINERS"));
            pickaxeStorageTitle = stringOr(root, "pickaxeStorageTitle", "");
            pickaxeStorageRows = Math.max(0, Math.min(6, intOr(root, "pickaxeStorageRows", 0)));
            if(root.has("craftChests")&&root.get("craftChests").isJsonObject()){
                for(var entry:root.getAsJsonObject("craftChests").entrySet()){
                    try{
                        var pins=new java.util.LinkedHashSet<BlockPos>();
                        var value=entry.getValue();
                        if(value.isJsonArray()){
                            for(var pin:value.getAsJsonArray())pins.add(BlockPos.fromLong(pin.getAsLong()));
                        }else pins.add(BlockPos.fromLong(value.getAsLong()));
                        if(!pins.isEmpty())craftChests.put(entry.getKey(),List.copyOf(pins));
                    }
                    catch(RuntimeException ignored){ /* skip damaged coordinates */ }
                }
            }
            JsonArray array = root.getAsJsonArray("recipes");
            if (array == null) return;
            for (JsonElement element : array) {
                try {
                    JsonObject object = element.getAsJsonObject();
                    ItemStack output = decodeStack(object.get("output").getAsString());
                    JsonArray input = object.getAsJsonArray("ingredients");
                    List<RecipeDefinition.Ingredient> ingredients = new ArrayList<>();
                    for (JsonElement ingredientElement : input) {
                        JsonObject ingredient = ingredientElement.getAsJsonObject();
                        int position = ingredient.get("slot").getAsInt();
                        ItemStack stack = decodeStack(ingredient.get("stack").getAsString());
                        if (position >= 0 && position < 9 && !stack.isEmpty()) {
                            ingredients.add(new RecipeDefinition.Ingredient(position, stack));
                        }
                    }
                    if (!output.isEmpty() && !ingredients.isEmpty()) {
                        recipes.add(new RecipeDefinition(
                                stringOr(object, "label", output.getName().getString()),
                                stringOr(object, "group", "default"),
                                intOr(object, "level", 0), output, ingredients,
                                stringOr(object, "recipeId", "")));
                    }
                } catch (Exception ignored) {
                    // Ignore a damaged entry without losing the remaining recipes.
                }
            }
        } catch (Exception exception) {
            System.err.println("[Craft Assistant] Could not read recipe file: " + exception.getMessage());
        }
    }

    public void save() {
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("format", 10);
            root.addProperty("lastSelectedRecipeSignature", lastSelectedRecipeSignature);
            root.addProperty("resourceSource", resourceSource.name());
            root.addProperty("pickaxeStorageTitle", pickaxeStorageTitle);
            root.addProperty("pickaxeStorageRows", pickaxeStorageRows);
            root.addProperty("chestSearchRadius", chestSearchRadius);
            root.addProperty("actionDelayTicks", actionDelayTicks);
            root.addProperty("clickBurstSize", clickBurstSize);
            root.addProperty("interfaceHidden", interfaceHidden);
            root.addProperty("autoSpeedEnabled", autoSpeedEnabled);
            root.addProperty("quickRecipeSignature", quickRecipeSignature);
            root.addProperty("maxContainerSweeps", maxContainerSweeps);
            JsonObject bindings=new JsonObject();
            craftChests.forEach((key,pins)->{
                if(pins.size()==1)bindings.addProperty(key,pins.get(0).asLong());
                else {
                    JsonArray list=new JsonArray();
                    for(var pos:pins)list.add(pos.asLong());
                    bindings.add(key,list);
                }
            });
            root.add("craftChests",bindings);
            JsonArray array = new JsonArray();
            for (RecipeDefinition recipe : recipes) {
                JsonObject object = new JsonObject();
                object.addProperty("label", recipe.label());
                object.addProperty("group", recipe.group());
                object.addProperty("level", recipe.level());
                object.addProperty("output", encodeStack(recipe.output()));
                if (!recipe.recipeId().isBlank()) object.addProperty("recipeId", recipe.recipeId());
                JsonArray ingredients = new JsonArray();
                for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
                    JsonObject entry = new JsonObject();
                    entry.addProperty("slot", ingredient.gridPosition());
                    entry.addProperty("stack", encodeStack(ingredient.stack()));
                    ingredients.add(entry);
                }
                object.add("ingredients", ingredients);
                array.add(object);
            }
            root.add("recipes", array);
            Files.writeString(file, GSON.toJson(root));
        } catch (IOException exception) {
            System.err.println("[Craft Assistant] Could not save recipes: " + exception.getMessage());
        }
    }

    public ResourceSource getResourceSource() { return resourceSource; }

    public void toggleResourceSource() {
        resourceSource = resourceSource.next();
        save();
    }

    public boolean hasPickaxeStorage() {
        return ResourceSource.matchesStorage(pickaxeStorageTitle, pickaxeStorageRows,
                pickaxeStorageTitle, pickaxeStorageRows);
    }

    public boolean matchesPickaxeStorage(String title, int rows) {
        return ResourceSource.matchesStorage(pickaxeStorageTitle, pickaxeStorageRows, title, rows);
    }

    public void learnPickaxeStorage(String title, int rows) {
        if (title == null || title.isBlank() || rows < 1 || rows > 6) return;
        pickaxeStorageTitle = title;
        pickaxeStorageRows = rows;
        save();
    }

    public int getChestSearchRadius() { return chestSearchRadius; }

    public void setChestSearchRadius(int radius) {
        chestSearchRadius = Math.max(1, Math.min(5, radius));
        save();
    }

    /** Fixed interval between click bursts. Zero means no extra tick wait. */
    public int getActionDelayTicks() { return actionDelayTicks; }

    public void setActionDelayTicks(int ticks) {
        actionDelayTicks = Math.max(0, Math.min(20, ticks));
        save();
    }

    /** Maximum click packets in one client tick; auto mode adapts up to this cap. */
    public int getClickBurstSize() { return clickBurstSize; }

    public void setClickBurstSize(int size) {
        clickBurstSize = Math.max(1, Math.min(32, size));
        save();
    }

    public int getMaxContainerSweeps() { return maxContainerSweeps; }

    public void setMaxContainerSweeps(int sweeps) {
        maxContainerSweeps = Math.max(1, Math.min(20, sweeps));
        save();
    }

    public boolean isAutoSpeedEnabled() { return autoSpeedEnabled; }

    public void setAutoSpeedEnabled(boolean enabled) {
        autoSpeedEnabled = enabled;
        save();
    }

    public void add(RecipeDefinition recipe) {
        String signature = signature(recipe);
        recipes.removeIf(existing -> signature(existing).equals(signature));
        recipes.add(recipe);
        save();
    }

    public void remove(int index) {
        if (index >= 0 && index < recipes.size()) {
            recipes.remove(index);
            save();
        }
    }

    public void update(int index, String label, String group, int level) {
        if (index >= 0 && index < recipes.size()) {
            recipes.get(index).setMetadata(label, group, level);
            save();
        }
    }

    public RecipeDefinition get(int index) {
        return index >= 0 && index < recipes.size() ? recipes.get(index) : null;
    }

    public List<RecipeDefinition> all() { return Collections.unmodifiableList(recipes); }
    public int size() { return recipes.size(); }

    public RecipeDefinition findByOutput(ItemStack output) {
        for (RecipeDefinition recipe : recipes) {
            if (matches(recipe.output(), output)) return recipe;
        }
        return null;
    }

    /** Item id + displayed name lets chest lookup tolerate harmless variable NBT. */
    /**
     * Server custom items often have the same item id but inconsistent letter
     * casing/spacing in their display names. Keep the display name in the key
     * (different furnace tiers remain distinct), but normalise harmless text
     * differences so inventory, recipes and container stacks match reliably.
     */
    public static String normaliseDisplayName(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        String name = stack.getName().getString();
        name = name.replaceAll("(?i)§[0-9A-FK-OR]", "");
        return name.replace('\u00A0', ' ').trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static String matchKey(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "empty";
        return stack.getItem().toString() + "|" + normaliseDisplayName(stack);
    }

    public static boolean matches(ItemStack first, ItemStack second) {
        if (first == null || second == null || first.isEmpty() || second.isEmpty()) return false;
        if (ItemStack.canCombine(first, second)) return true;
        return first.getItem() == second.getItem()
                && normaliseDisplayName(first).equals(normaliseDisplayName(second));
    }

    public static String fingerprint(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "empty";
        ItemStack single = stack.copy();
        single.setCount(1);
        return single.writeNbt(new NbtCompound()).toString();
    }

    public void rememberSelectedRecipe(int index) {
        RecipeDefinition recipe = get(index);
        String selected = recipe == null ? "" : signature(recipe);
        if (!selected.equals(lastSelectedRecipeSignature)) {
            lastSelectedRecipeSignature = selected;
            save();
        }
    }

    public int lastSelectedRecipeIndex() {
        for (int i = 0; i < recipes.size(); i++)
            if (signature(recipes.get(i)).equals(lastSelectedRecipeSignature)) return i;
        return recipes.isEmpty() ? -1 : 0;
    }

    public void setQuickRecipe(RecipeDefinition recipe) {
        quickRecipeSignature = recipe == null ? "" : signature(recipe);
        save();
    }

    public RecipeDefinition getQuickRecipe() {
        if (quickRecipeSignature.isBlank()) return null;
        for (RecipeDefinition recipe : recipes) {
            if (signature(recipe).equals(quickRecipeSignature)) return recipe;
        }
        return null;
    }

    public boolean isQuickRecipe(RecipeDefinition recipe) {
        return recipe != null && !quickRecipeSignature.isBlank()
                && signature(recipe).equals(quickRecipeSignature);
    }

    public static String signature(RecipeDefinition recipe) {
        return recipe.signature();
    }

    static String computeSignature(RecipeDefinition recipe) {
        StringBuilder builder = new StringBuilder(fingerprint(recipe.output()))
                .append(":out=").append(recipe.output().getCount());
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            builder.append('|').append(ingredient.gridPosition()).append(':')
                    .append(fingerprint(ingredient.stack())).append(':').append(ingredient.stack().getCount());
        }
        return builder.toString();
    }

    private static String encodeStack(ItemStack stack) {
        return stack.writeNbt(new NbtCompound()).toString();
    }

    private static ItemStack decodeStack(String snbt) throws Exception {
        return ItemStack.fromNbt(StringNbtReader.parse(snbt));
    }

    private static String stringOr(JsonObject object, String key, String fallback) {
        return object.has(key) ? object.get(key).getAsString() : fallback;
    }

    private static int intOr(JsonObject object, String key, int fallback) {
        return object.has(key) ? object.get(key).getAsInt() : fallback;
    }

    private static boolean boolOr(JsonObject object, String key, boolean fallback) {
        return object.has(key) ? object.get(key).getAsBoolean() : fallback;
    }
}
