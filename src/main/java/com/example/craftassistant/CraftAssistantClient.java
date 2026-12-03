package com.example.craftassistant;

import com.example.craftassistant.automation.CraftAutomation;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import com.example.craftassistant.ui.CraftAssistantScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class CraftAssistantClient implements ClientModInitializer {
    public static final RecipeStore STORE = new RecipeStore();
    public static final CraftAutomation AUTOMATION = new CraftAutomation(STORE);

    private KeyBinding openBinding;
    private KeyBinding recordBinding;
    private KeyBinding stopBinding;

    @Override
    public void onInitializeClient() {
        STORE.load();

        openBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G,
                "category.craft_assistant"));
        recordBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.record", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R,
                "category.craft_assistant"));
        stopBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.stop", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H,
                "category.craft_assistant"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openBinding.wasPressed()) {
                if (client.player != null) client.setScreen(new CraftAssistantScreen());
            }
            while (recordBinding.wasPressed()) {
                recordCurrentRecipe(client);
            }
            while (stopBinding.wasPressed()) {
                AUTOMATION.stop(client);
            }
            AUTOMATION.tick(client);
        });
    }

    private void recordCurrentRecipe(net.minecraft.client.MinecraftClient client) {
        if (client.player == null || !(client.currentScreen instanceof CraftingScreen)
                || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
            if (client.player != null) {
                client.player.sendMessage(Text.literal("[Craft Assistant] Открой обычный верстак 3×3, положи ингредиенты до появления результата и нажми R."), false);
            }
            return;
        }

        int resultSlot = handler.getCraftingResultSlotIndex();
        int width = handler.getCraftingWidth();
        int height = handler.getCraftingHeight();
        if (width != 3 || height != 3) {
            client.player.sendMessage(Text.literal("[Craft Assistant] Для записи нужен верстак 3×3, не сетка инвентаря."), false);
            return;
        }
        ItemStack output = handler.getSlot(resultSlot).getStack();
        if (output.isEmpty()) {
            client.player.sendMessage(Text.literal("[Craft Assistant] Результат не найден. Заполни рецепт так, чтобы результат появился в слоте вывода."), false);
            return;
        }

        List<RecipeDefinition.Ingredient> ingredients = new ArrayList<>();
        for (int position = 0; position < 9; position++) {
            ItemStack ingredient = handler.getSlot(resultSlot + 1 + position).getStack();
            if (!ingredient.isEmpty()) {
                ingredients.add(new RecipeDefinition.Ingredient(position, ingredient.copy()));
            }
        }
        if (ingredients.isEmpty()) {
            client.player.sendMessage(Text.literal("[Craft Assistant] В сетке не обнаружены ингредиенты."), false);
            return;
        }

        String defaultLabel = output.getName().getString();
        RecipeDefinition recipe = new RecipeDefinition(defaultLabel, "default", 0, output.copy(), ingredients);
        STORE.add(recipe);
        client.player.sendMessage(Text.literal("[Craft Assistant] Рецепт записан: " + defaultLabel
                + ". Нажми G, чтобы изменить метку/уровень и запустить цепочку."), false);
    }
}
