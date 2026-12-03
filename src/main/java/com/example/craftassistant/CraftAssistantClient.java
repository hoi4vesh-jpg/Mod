package com.example.craftassistant;

import com.example.craftassistant.automation.CraftAutomation;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import com.example.craftassistant.ui.CraftAssistantScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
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
    private KeyBinding stopBinding;

    @Override
    public void onInitializeClient() {
        STORE.load();

        openBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G,
                "category.craft_assistant"));
        stopBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.stop", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H,
                "category.craft_assistant"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openBinding.wasPressed()) {
                if (client.player != null) client.setScreen(new CraftAssistantScreen());
            }
            while (stopBinding.wasPressed()) {
                AUTOMATION.stop(client);
            }
            AUTOMATION.tick(client);
        });

        /*
         * Container screens process their own keyboard events. Listen on the
         * actual CraftingScreen instance before vanilla handles the key, and
         * also provide a visible button so recording never depends on a
         * global KeyBinding being polled while a GUI is open.
         */
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof CraftingScreen)) return;

            int buttonX = Math.max(4, scaledWidth - 142);
            ButtonWidget recordButton = ButtonWidget.builder(
                    Text.literal("Записать рецепт [R]"),
                    button -> recordCurrentRecipe(client))
                    .dimensions(buttonX, 8, 138, 20)
                    .build();
            Screens.getButtons(screen).add(recordButton);

            ButtonWidget assistantButton = ButtonWidget.builder(
                    Text.literal("Craft Assistant [G]"),
                    button -> client.setScreen(new CraftAssistantScreen()))
                    .dimensions(buttonX, 32, 138, 20)
                    .build();
            Screens.getButtons(screen).add(assistantButton);

            ScreenKeyboardEvents.beforeKeyPress(screen).register((currentScreen, key, scancode, modifiers) -> {
                if (key == GLFW.GLFW_KEY_R) {
                    recordCurrentRecipe(client);
                } else if (key == GLFW.GLFW_KEY_H) {
                    AUTOMATION.stop(client);
                }
            });
        });
    }

    /**
     * Records the recipe currently displayed by the server in a normal 3x3
     * crafting table. ItemStack NBT is preserved by RecipeStore.
     */
    public static void recordCurrentRecipe(MinecraftClient client) {
        if (client.player == null
                || !(client.currentScreen instanceof CraftingScreen)
                || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
            if (client.player != null) {
                client.player.sendMessage(Text.literal(
                        "[Craft Assistant] Открой обычный верстак 3×3, положи ингредиенты и дождись результата."), false);
            }
            return;
        }

        if (handler.getCraftingWidth() != 3 || handler.getCraftingHeight() != 3) {
            client.player.sendMessage(Text.literal(
                    "[Craft Assistant] Запись доступна только в обычном верстаке 3×3."), false);
            return;
        }

        int resultSlot = handler.getCraftingResultSlotIndex();
        ItemStack output = handler.getSlot(resultSlot).getStack();
        if (output.isEmpty()) {
            client.player.sendMessage(Text.literal(
                    "[Craft Assistant] Не вижу результат в выходном слоте. Заполни рецепт и дождись, пока сервер покажет готовый предмет."), false);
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
            client.player.sendMessage(Text.literal(
                    "[Craft Assistant] Сетка верстака пуста — нечего записывать."), false);
            return;
        }

        String defaultLabel = output.getName().getString();
        RecipeDefinition recipe = new RecipeDefinition(
                defaultLabel, "default", 0, output.copy(), ingredients);
        STORE.add(recipe);

        client.player.sendMessage(Text.literal(
                "[Craft Assistant] Рецепт сохранён: " + defaultLabel
                        + ". Всего в библиотеке: " + STORE.size()
                        + ". Нажми G или кнопку Craft Assistant, чтобы настроить рецепт."), false);
    }
}
