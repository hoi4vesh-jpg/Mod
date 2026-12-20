package com.example.craftassistant;

import com.example.craftassistant.automation.CraftAutomation;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import com.example.craftassistant.data.RecipeBookBridge;
import com.example.craftassistant.ui.CraftAssistantScreen;
import com.example.craftassistant.ui.CraftChestPicker;
import com.example.craftassistant.farm.BrewRun;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PickaxeItem;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import com.example.craftassistant.data.ResourceSource;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class CraftAssistantClient implements ClientModInitializer {
    public static final RecipeStore STORE = new RecipeStore();
    public static final CraftAutomation AUTOMATION = new CraftAutomation(STORE);
    /** Standalone quick-craft runner with its own plan and state machine. */
    public static final CraftAutomation QUICK_AUTOMATION = new CraftAutomation(STORE);

    private KeyBinding openBinding;
    private static KeyBinding stopBinding, visibilityBinding;
    private static boolean stopRequested, keypadHeld;
    private static boolean busy() {
        return BrewRun.active() || FARM.active() || SORTER.hasJob() || AUTOMATION.isActive() || QUICK_AUTOMATION.isActive()
                || CraftChestPicker.active() || com.example.craftassistant.farm.FarmEdit.active()
                || com.example.craftassistant.storage.StorageEdit.active()
                || com.example.craftassistant.ui.BuildingScreen.editingWorld();
    }

    private void drainStartKeys() {
        while(quickCraftBinding.wasPressed()) { }
        while(farmBinding.wasPressed()) { }
        while(storageBinding.wasPressed()) { }
        while(openBinding.wasPressed()) { }
    }
    private static final java.util.List<ButtonWidget> overlayButtons = new java.util.ArrayList<>();
    private KeyBinding quickCraftBinding;
    private KeyBinding logsBinding;
    private KeyBinding storageBinding,farmBinding;
    public static final com.example.craftassistant.farm.FarmAssistant FARM=new com.example.craftassistant.farm.FarmAssistant();
    public static final com.example.craftassistant.storage.StorageAssistant SORTER = new com.example.craftassistant.storage.StorageAssistant(STORE);

    @Override
    public void onInitializeClient() {
        com.example.craftassistant.diagnostics.InventoryEvents.start();
        STORE.load();
        CraftChestPicker.register();
        SORTER.config().load();
        FARM.config().load();com.example.craftassistant.farm.FarmEdit.register();
        com.example.craftassistant.storage.StorageEdit.register();

        openBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G,
                "category.craft_assistant"));
        stopBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.stop", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_KP_1,
                "category.craft_assistant"));
        visibilityBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.visibility", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_MINUS,
                "category.craft_assistant"));
        quickCraftBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.craft_assistant.quick_craft", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_N,
                "category.craft_assistant"));

        logsBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Craft Assistant: диагностика", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8,"category.craft_assistant"));
        storageBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding("Storage Assistant",InputUtil.Type.KEYSYM,GLFW.GLFW_KEY_F7,"category.craft_assistant"));
        farmBinding=KeyBindingHelper.registerKeyBinding(new KeyBinding("Farm Assistant",InputUtil.Type.KEYSYM,GLFW.GLFW_KEY_F6,"category.craft_assistant"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean down=client.player!=null && InputUtil.isKeyPressed(client.getWindow().getHandle(),GLFW.GLFW_KEY_KP_1);
            boolean edge=down&&!keypadHeld;
            keypadHeld=down;
            if (stopRequested || stopBinding.wasPressed() || (edge && busy())) {
                stopRequested = false;
                while (stopBinding.wasPressed()) { }
                drainStartKeys();
                stopAll(client);
                return;
            }
            if (BrewRun.active()) { drainStartKeys(); BrewRun.tick(client); return; }
            if (CraftChestPicker.active()) {
                CraftChestPicker.tick(client);
                drainStartKeys();
                return;
            }
            com.example.craftassistant.ui.BuildingScreen.editTick(client);
            while(farmBinding.wasPressed())if(client.player!=null&&client.player.currentScreenHandler==client.player.playerScreenHandler){com.example.craftassistant.farm.FarmEdit.suspend();com.example.craftassistant.storage.StorageEdit.stop();client.setScreen(new com.example.craftassistant.ui.FarmScreen());}
            if(client.world==null)com.example.craftassistant.farm.FarmEdit.stop();
            while(storageBinding.wasPressed()) if(client.player!=null) {com.example.craftassistant.farm.FarmEdit.stop();com.example.craftassistant.storage.StorageEdit.endResize();client.setScreen(new com.example.craftassistant.ui.StorageScreen());}
            if(client.world==null)com.example.craftassistant.storage.StorageEdit.stop();
            while(logsBinding.wasPressed()) openDiagnostics(client);

            // Explicit CI-only opt-in: prove the mod initialized and the title screen ticks.
            if (Boolean.getBoolean("craftassistant.ciSmoke") && client.currentScreen instanceof TitleScreen) {
                if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("inventoryprofilesnext")) throw new IllegalStateException("IPN absent");
                System.out.println("CRAFT_ASSISTANT_CLIENT_SMOKE_OK");
                client.scheduleStop();
                return;
            }
            while (openBinding.wasPressed()) {
                if (client.player != null) { com.example.craftassistant.farm.FarmEdit.stop();com.example.craftassistant.storage.StorageEdit.stop(); client.setScreen(new CraftAssistantScreen()); }
            }
            while (quickCraftBinding.wasPressed()) {
                if (client.player == null || com.example.craftassistant.storage.StorageEdit.active()) continue;
                if (client.currentScreen != null && !(client.currentScreen instanceof CraftingScreen)) {
                    continue;
                }
                if (AUTOMATION.isActive() || SORTER.hasJob() || FARM.hasJob() || com.example.craftassistant.farm.FarmEdit.active()) {
                    client.player.sendMessage(Text.literal(
                            "[Craft Assistant] Сначала останови основной автокрафт. Быстрый крафт работает отдельно."), false);
                    continue;
                }
                if (QUICK_AUTOMATION.isActive()) {
                    client.player.sendMessage(Text.literal(
                            "[Craft Assistant] Быстрый крафт уже выполняется. NumPad 1 — остановить."), false);
                    continue;
                }
                RecipeDefinition quickRecipe = STORE.getQuickRecipe();
                if (quickRecipe == null) {
                    client.player.sendMessage(Text.literal(
                            "[Craft Assistant] Не назначен быстрый рецепт. Открой G → Быстрый крафт → Назначить на N."), false);
                } else {
                    QUICK_AUTOMATION.armQuickCraft(client, quickRecipe);
                }
            }
            com.example.craftassistant.automation.RefillGate.MANUAL.tick(client);
            com.example.craftassistant.farm.FarmEdit.tick(client);
            com.example.craftassistant.storage.StorageEdit.tick(client);
            if(FARM.hasJob()) FARM.tick(client);
            else { SORTER.tick(client);
            if (!SORTER.active()) { AUTOMATION.tick(client); QUICK_AUTOMATION.tick(client); } }
        });

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            overlayButtons.clear();
            ScreenKeyboardEvents.beforeKeyPress(screen).register((currentScreen, key, scancode, modifiers) -> {
                if (key == GLFW.GLFW_KEY_F6 && client.player!=null && client.player.currentScreenHandler==client.player.playerScreenHandler) {com.example.craftassistant.farm.FarmEdit.suspend();com.example.craftassistant.storage.StorageEdit.stop();client.setScreen(new com.example.craftassistant.ui.FarmScreen());}
                else if (key == GLFW.GLFW_KEY_F7 && !(currentScreen instanceof com.example.craftassistant.ui.StorageScreen) && client.player!=null && client.player.currentScreenHandler==client.player.playerScreenHandler) { client.setScreen(new com.example.craftassistant.ui.StorageScreen()); }
                else if (key == GLFW.GLFW_KEY_F8) { openDiagnostics(client); }
                else if (key == GLFW.GLFW_KEY_H) {
                    stopRequested = true;
                } else if (key == GLFW.GLFW_KEY_R && currentScreen instanceof CraftingScreen
                        && !(currentScreen instanceof com.example.craftassistant.ui.LocalRecipeBookPanel panel && panel.isSearching())) {
                    recordCurrentRecipe(client);
                }
            });

            // Explicitly learn the server's real storage once. No assumptions
            // about a plugin's arbitrary menu names or upgrade buttons.
            if (screen instanceof GenericContainerScreen container
                    && client.player != null && client.player.getMainHandStack().getItem() instanceof PickaxeItem
                    && STORE.getResourceSource().usesPickaxe()
                    && (!AUTOMATION.isActive() || AUTOMATION.isWaitingForResources())
                    && (!QUICK_AUTOMATION.isActive() || QUICK_AUTOMATION.isWaitingForResources())) {
                addOverlayButton(screen, ButtonWidget.builder(
                        Text.literal("Запомнить хранилище кирки"), button -> {
                            if (client.currentScreen != container || client.player == null
                                    || !(client.player.getMainHandStack().getItem() instanceof PickaxeItem)
                                    || (AUTOMATION.isActive() && !AUTOMATION.isWaitingForResources())
                                    || (QUICK_AUTOMATION.isActive() && !QUICK_AUTOMATION.isWaitingForResources())) return;
                            STORE.learnPickaxeStorage(container.getTitle().getString(),
                                    container.getScreenHandler().getRows());
                            button.setMessage(Text.literal("Хранилище запомнено"));
                            client.player.sendMessage(Text.literal("[Craft Assistant] Запомнено меню кирки: "
                                    + container.getTitle().getString()), false);
                        }).dimensions(Math.max(4, scaledWidth - 176), 4, 172, 20).build());
            }

            if (!(screen instanceof CraftingScreen)) return;

            int buttonX = Math.max(4, scaledWidth - 142);
            addOverlayButton(screen, ButtonWidget.builder(
                    Text.literal("Записать рецепт [R]"), button -> recordCurrentRecipe(client))
                    .dimensions(buttonX, 8, 138, 20).build());
            addOverlayButton(screen, ButtonWidget.builder(
                    Text.literal("Craft Assistant [G]"), button -> client.setScreen(new CraftAssistantScreen()))
                    .dimensions(buttonX, 32, 138, 20).build());

            addOverlayButton(screen, ButtonWidget.builder(
                    Text.literal("Книга CA"), button -> com.example.craftassistant.ui.LocalRecipeBookPanel.toggle(client,(CraftingScreen)screen))
                    .dimensions(buttonX, 56, 138, 20).build());
        });
    }

    public static boolean handleGlobalKey(long window, int key, int scan, int action) {
        if (action == GLFW.GLFW_RELEASE || stopBinding == null || visibilityBinding == null) return false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getWindow().getHandle() != window) return false;
        var screen = client.currentScreen;
        boolean inGame = screen == null || screen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>
                || screen instanceof com.example.craftassistant.ui.LocalRecipeBookScreen;
        if (CraftChestPicker.active() && key==GLFW.GLFW_KEY_ESCAPE) {
            if(action==GLFW.GLFW_PRESS)CraftChestPicker.back(client);
            return true;
        }
        boolean keypad=key==GLFW.GLFW_KEY_KP_1
                || (key==GLFW.GLFW_KEY_END && scan>0 && scan==GLFW.glfwGetKeyScancode(GLFW.GLFW_KEY_KP_1));
        if (!keypad && com.example.craftassistant.ui.BuildingScreen.worldKey(client,key,action)) return true;
        boolean running=busy();
        // Keep the normal number row available when typing or choosing a hotbar
        // slot outside a task. The emergency keypad works in every screen.
        boolean numberRow=key==GLFW.GLFW_KEY_1 && running && inGame
                && !(screen instanceof com.example.craftassistant.ui.LocalRecipeBookPanel panel && panel.isSearching());
        if (numberRow || ((keypad || stopBinding.matchesKey(key,scan)) && (inGame || running))) {
            if (action==GLFW.GLFW_PRESS) {
                stopRequested=true;
                stopAll(client);
            }
            return true;
        }
        if (inGame && visibilityBinding.matchesKey(key, scan)) {
            if (action == GLFW.GLFW_PRESS) toggleInterface(client);
            return true;
        }
        return false;
    }

    private static void stopAll(MinecraftClient client) {
        com.example.craftassistant.automation.RefillGate.MANUAL.cancel();
        BrewRun.stop(client);
        CraftChestPicker.cancel();
        AUTOMATION.stop(client);
        QUICK_AUTOMATION.stop(client);
        SORTER.stop(client);
        FARM.stop(client);
        com.example.craftassistant.farm.FarmEdit.stopForHotkey();
        com.example.craftassistant.storage.StorageEdit.stop();
        com.example.craftassistant.ui.BuildingScreen.stopEditing();
    }

    private static void addOverlayButton(net.minecraft.client.gui.screen.Screen screen, ButtonWidget button) {
        overlayButtons.add(button);
        button.visible = !STORE.isInterfaceHidden();
        Screens.getButtons(screen).add(button);
    }

    public static void toggleInterface(MinecraftClient client) {
        boolean hide = !STORE.isInterfaceHidden();
        STORE.setInterfaceHidden(hide);
        for (ButtonWidget button : overlayButtons) button.visible = !hide;
        if (hide && client.currentScreen instanceof com.example.craftassistant.ui.LocalRecipeBookPanel panel)
            com.example.craftassistant.ui.LocalRecipeBookPanel.toggle(client, panel);
        else if (hide && client.currentScreen instanceof com.example.craftassistant.ui.LocalRecipeBookScreen book)
            book.close();
    }

    public static void openDiagnostics(MinecraftClient client) {
        var dir=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toAbsolutePath();
        try {
            java.nio.file.Files.createDirectories(dir);
            if(client.player!=null) client.player.sendMessage(Text.literal("[Craft Assistant] Диагностика: "
                    +dir.resolve("craft-assistant-diagnostics.log")+" • craft-assistant-ipn.log"),false);
            net.minecraft.util.Util.getOperatingSystem().open(dir.toFile());
        } catch(Exception error) {
            if(client.player!=null) client.player.sendMessage(Text.literal("Папка диагностики: "+dir),false);
        }
    }

    public static void recordCurrentRecipe(MinecraftClient client) {
        if (client.player == null
                || !(client.currentScreen instanceof CraftingScreen)
                || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
            if (client.player != null) {
                client.player.sendMessage(Text.literal(
                        "[Craft Assistant] Открой обычный верстак 3×3, разложи ингредиенты и дождись результата."), false);
            }
            return;
        }

        if (handler.getCraftingWidth() != 3 || handler.getCraftingHeight() != 3) {
            client.player.sendMessage(Text.literal("[Craft Assistant] Нужен обычный верстак 3×3."), false);
            return;
        }

        int resultSlot = handler.getCraftingResultSlotIndex();
        ItemStack output = handler.getSlot(resultSlot).getStack();
        if (output.isEmpty()) {
            client.player.sendMessage(Text.literal(
                    "[Craft Assistant] Выходной слот пуст. Дождись, пока сервер покажет готовый результат."), false);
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
            client.player.sendMessage(Text.literal("[Craft Assistant] Сетка верстака пуста."), false);
            return;
        }

        String label = output.getName().getString();
        String recipeId = RecipeBookBridge.findRecipeId(client, handler, output);
        // A verified standard recipe consumes one item per occupied input.
        // Unknown/custom server recipes retain the recorded explicit quantities.
        if (!recipeId.isBlank()) {
            ingredients = ingredients.stream().map(ingredient -> {
                ItemStack single = ingredient.stack().copy();
                single.setCount(1);
                return new RecipeDefinition.Ingredient(ingredient.gridPosition(), single);
            }).toList();
        }
        STORE.add(new RecipeDefinition(label, "default", 0, output.copy(), ingredients, recipeId));
        client.player.sendMessage(Text.literal(
                "[Craft Assistant] Серверный рецепт сохранён в локальную книгу: " + label
                        + ". Записана схема 3×3; ID ванильной книги "
                        + (recipeId.isBlank() ? "не требуется." : "найден: " + recipeId + ".")
                        + " Мод сможет сверять сетку и ждать подтверждение сервера. "
                        + "В библиотеке: " + STORE.size()), false);
    }
}
