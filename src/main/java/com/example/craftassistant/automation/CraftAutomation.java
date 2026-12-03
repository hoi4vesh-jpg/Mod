package com.example.craftassistant.automation;

import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Performs recorded recipes through the normal client slot-click path.
 * It never changes server recipes or sends custom packets.
 */
public final class CraftAutomation {
    private enum Stage { IDLE, WAITING_FOR_TABLE, PLACE_INPUTS, WAIT_RESULT, WAIT_OUTPUT, WAIT_STORED_OUTPUT, CLEANUP }

    private final RecipeStore store;
    private final Deque<ClickAction> actions = new ArrayDeque<>();
    private List<CraftPlanner.PlanStep> plan = List.of();
    private int stepIndex;
    private long remainingInStep;
    private long completedInStep;
    private long tickDelay;
    private int timeout;
    private long inventoryCountBefore;
    private Stage stage = Stage.IDLE;
    private String status = "Ожидание";
    private String lastError = "";
    private int currentResultSlot;
    private int currentGridStart;
    private int currentGridSize;
    private int lastSourceSlot = -1;
    private boolean active;

    public CraftAutomation(RecipeStore store) { this.store = store; }

    public boolean isActive() { return active; }
    public String status() { return status; }
    public String lastError() { return lastError; }

    public void arm(MinecraftClient client, RecipeDefinition targetRecipe, int amount) {
        if (client.player == null || targetRecipe == null) return;
        stopInternal("Остановлено", false);
        try {
            Map<String, Long> inventory = inventoryCounts(client.player);
            CraftPlanner.Plan created = CraftPlanner.create(store.all(), inventory, targetRecipe.output(), amount);
            if (created.steps().isEmpty()) {
                notify(client.player, "У тебя уже есть нужное количество предметов. Крафт не требуется.");
                status = "Цель уже есть в инвентаре";
                return;
            }
            plan = created.steps();
            stepIndex = 0;
            remainingInStep = plan.get(0).crafts();
            completedInStep = 0;
            active = true;
            stage = Stage.WAITING_FOR_TABLE;
            status = "План готов: " + created.scheduledCrafts() + " крафтов";
            lastError = "";
            notify(client.player, "План готов: " + created.scheduledCrafts()
                    + " крафтов. Открой обычный верстак 3×3. Ничего не клади в сетку.");
            client.setScreen(null);
        } catch (CraftPlanner.PlanningException exception) {
            status = "Не удалось построить план";
            lastError = exception.getMessage();
            notify(client.player, "Craft Assistant: " + exception.getMessage());
        }
    }

    public void stop(MinecraftClient client) {
        if (!active) return;
        boolean cursorNeedsManualPlacement = false;
        if (client.player != null && client.player.currentScreenHandler instanceof CraftingScreenHandler handler
                && !handler.getCursorStack().isEmpty()) {
            if (lastSourceSlot >= 0) {
                Slot source = handler.getSlot(lastSourceSlot);
                ItemStack cursor = handler.getCursorStack();
                ItemStack inSource = source.getStack();
                boolean canSafelyReturn = inSource.isEmpty()
                        || (ItemStack.canCombine(inSource, cursor)
                        && source.getMaxItemCount(cursor) - inSource.getCount() >= cursor.getCount());
                if (canSafelyReturn) {
                    click(client, handler, lastSourceSlot, 0, SlotActionType.PICKUP);
                } else {
                    cursorNeedsManualPlacement = true;
                }
            } else {
                cursorNeedsManualPlacement = true;
            }
        }
        stopInternal("Остановлено пользователем", true);
        if (client.player != null) {
            notify(client.player, cursorNeedsManualPlacement
                    ? "Автоматизация остановлена. Предмет остался на курсоре — перемести его в инвентарь вручную."
                    : "Автоматический крафт остановлен.");
        }
    }

    public void tick(MinecraftClient client) {
        if (!active) return;
        if (client.player == null || client.world == null || client.interactionManager == null) {
            stopInternal("Нет подключения к миру", true);
            return;
        }
        if (!(client.currentScreen instanceof CraftingScreen)
                || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
            if (stage == Stage.WAITING_FOR_TABLE) {
                status = "Ожидаю открытый верстак 3×3";
            } else {
                stopInternal("Верстак закрыт — выполнение остановлено", true);
                notify(client.player, "Верстак закрыт. Автоматизация остановлена; открой меню G и запусти задачу заново.");
            }
            return;
        }

        if (stage == Stage.WAITING_FOR_TABLE) {
            if (!handler.getCursorStack().isEmpty()) {
                fail(client, "Убери предмет с курсора мыши перед запуском.");
                return;
            }
            currentResultSlot = handler.getCraftingResultSlotIndex();
            currentGridSize = handler.getCraftingWidth() * handler.getCraftingHeight();
            currentGridStart = currentResultSlot + 1;
            if (currentGridSize != 9) {
                fail(client, "Нужен обычный верстак с сеткой 3×3.");
                return;
            }
            if (!gridIsEmpty(handler)) {
                fail(client, "Сначала освободи все 9 слотов верстака и забери результат.");
                return;
            }
            stage = Stage.PLACE_INPUTS;
            status = "Готовлю ингредиенты";
        }

        if (tickDelay > 0) {
            tickDelay--;
            return;
        }

        if (!actions.isEmpty()) {
            ClickAction action = actions.removeFirst();
            if (action.sourceSlot()) lastSourceSlot = action.slot();
            click(client, handler, action.slot(), action.button(), action.type());
            tickDelay = 1;
            return;
        }

        switch (stage) {
            case PLACE_INPUTS -> prepareCurrentCraft(client, handler);
            case WAIT_RESULT -> waitForRecipeResult(client, handler);
            case WAIT_OUTPUT -> waitForCraftedOutput(client, handler);
            case WAIT_STORED_OUTPUT -> waitForStoredOutput(client, handler);
            case CLEANUP -> finishCleanup(client, handler);
            default -> { }
        }
    }

    private void prepareCurrentCraft(MinecraftClient client, CraftingScreenHandler handler) {
        if (stepIndex >= plan.size()) {
            stopInternal("Готово", false);
            notify(client.player, "Готово! Все запланированные крафты выполнены.");
            return;
        }
        if (!gridIsEmpty(handler) || !handler.getCursorStack().isEmpty()) {
            fail(client, "Сетка верстака или курсор не пусты. Автоматизация остановлена, чтобы не потерять предметы.");
            return;
        }

        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        Map<Integer, Integer> simulatedCounts = new HashMap<>();
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot slot = handler.getSlot(slotId);
            if (slot.inventory == client.player.getInventory() && slot.getIndex() >= 0 && slot.getIndex() < 36) {
                simulatedCounts.put(slotId, slot.getStack().getCount());
            }
        }

        // Group all portions taken from the same inventory stack. This lets us pick up
        // that stack once, distribute single items across several recipe slots, and put
        // the remainder back once instead of performing three clicks per ingredient.
        Map<Integer, List<Portion>> groupedTransfers = new LinkedHashMap<>();
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            int remaining = ingredient.stack().getCount();
            int targetSlot = currentGridStart + ingredient.gridPosition();
            for (int sourceSlot = 10; sourceSlot <= 45 && remaining > 0; sourceSlot++) {
                Slot source = handler.getSlot(sourceSlot);
                if (source.inventory != client.player.getInventory()) continue;
                ItemStack sourceStack = source.getStack();
                int simulated = simulatedCounts.getOrDefault(sourceSlot, 0);
                if (simulated <= 0 || sourceStack.isEmpty() || !ItemStack.canCombine(sourceStack, ingredient.stack())) continue;
                int take = Math.min(simulated, remaining);
                groupedTransfers.computeIfAbsent(sourceSlot, ignored -> new ArrayList<>())
                        .add(new Portion(targetSlot, take));
                simulatedCounts.put(sourceSlot, simulated - take);
                remaining -= take;
            }
            if (remaining > 0) {
                fail(client, "Не хватает ингредиента «" + ingredient.stack().getName().getString()
                        + "» для следующего крафта. Проверь инвентарь.");
                return;
            }
        }

        for (Map.Entry<Integer, List<Portion>> transfer : groupedTransfers.entrySet()) {
            int sourceSlot = transfer.getKey();
            actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));
            for (Portion portion : transfer.getValue()) {
                for (int i = 0; i < portion.count(); i++) {
                    actions.addLast(new ClickAction(portion.targetSlot(), 1, SlotActionType.PICKUP, false));
                }
            }
            actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));
        }
        if (actions.isEmpty()) {
            fail(client, "У рецепта нет ингредиентов.");
            return;
        }
        stage = Stage.WAIT_RESULT;
        timeout = 80;
        status = "Раскладываю ингредиенты: рецепт " + (stepIndex + 1) + "/" + plan.size();
    }

    private void waitForRecipeResult(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack result = handler.getSlot(currentResultSlot).getStack();
        if (!result.isEmpty() && ItemStack.canCombine(result, recipe.output())) {
            inventoryCountBefore = countInPlayerInventory(handler, recipe.output());
            // PICKUP takes exactly one result stack. QUICK_MOVE may repeatedly craft
            // as long as ingredients remain, which would overshoot the planner's count.
            click(client, handler, currentResultSlot, 0, SlotActionType.PICKUP);
            lastSourceSlot = -1; // the cursor now holds the output, not an input stack
            tickDelay = 3;
            timeout = 80;
            stage = Stage.WAIT_OUTPUT;
            status = "Забираю результат: " + recipe.output().getName().getString();
            return;
        }
        if (--timeout <= 0) {
            fail(client, "Сервер не показал ожидаемый результат крафта. Проверь записанный рецепт.");
        }
    }

    private void waitForCraftedOutput(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack cursor = handler.getCursorStack();
        if (!cursor.isEmpty() && ItemStack.canCombine(cursor, recipe.output())
                && cursor.getCount() >= recipe.output().getCount()) {
            int destination = findOutputInventorySlot(handler, cursor, client);
            if (destination < 0) {
                fail(client, "Результат уже на курсоре, но в инвентаре нет свободного места для всего стака. "
                        + "Освободи слот и перемести предмет с курсора вручную.");
                return;
            }
            click(client, handler, destination, 0, SlotActionType.PICKUP);
            tickDelay = 3;
            timeout = 80;
            stage = Stage.WAIT_STORED_OUTPUT;
            status = "Перемещаю результат в инвентарь";
            return;
        }
        if (--timeout <= 0) {
            fail(client, "Результат не оказался на курсоре. Проверь, что сервер разрешил крафт.");
        }
    }

    private void waitForStoredOutput(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output());
        if (handler.getCursorStack().isEmpty()
                && now >= inventoryCountBefore + recipe.output().getCount()) {
            for (int i = 0; i < currentGridSize; i++) {
                int slotId = currentGridStart + i;
                if (!handler.getSlot(slotId).getStack().isEmpty()) {
                    actions.addLast(new ClickAction(slotId, 0, SlotActionType.QUICK_MOVE, false));
                }
            }
            stage = Stage.CLEANUP;
            timeout = 60;
            status = "Крафт подтверждён: " + recipe.output().getName().getString();
            return;
        }
        if (--timeout <= 0) {
            fail(client, "Не удалось подтвердить перемещение результата в инвентарь. "
                    + "Проверь инвентарь и сервер.");
        }
    }

    private int findOutputInventorySlot(CraftingScreenHandler handler, ItemStack output,
                                        MinecraftClient client) {
        // Prefer an existing matching stack when the entire output fits; otherwise
        // use an empty player slot. Never swap with an unrelated stack.
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot slot = handler.getSlot(slotId);
            if (slot.inventory != client.player.getInventory() || !slot.canInsert(output)) continue;
            ItemStack existing = slot.getStack();
            if (!existing.isEmpty() && ItemStack.canCombine(existing, output)
                    && slot.getMaxItemCount(output) - existing.getCount() >= output.getCount()) {
                return slotId;
            }
        }
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot slot = handler.getSlot(slotId);
            if (slot.inventory == client.player.getInventory() && slot.canInsert(output)
                    && slot.getStack().isEmpty() && slot.getMaxItemCount(output) >= output.getCount()) {
                return slotId;
            }
        }
        return -1;
    }

    private void finishCleanup(MinecraftClient client, CraftingScreenHandler handler) {
        if (!actions.isEmpty()) return;
        if (!handler.getCursorStack().isEmpty()) {
            fail(client, "На курсоре остался предмет. Автоматизация остановлена для безопасности.");
            return;
        }
        if (!gridIsEmpty(handler)) {
            if (--timeout <= 0) fail(client, "Не удалось освободить сетку верстака.");
            return;
        }

        completedInStep++;
        remainingInStep--;
        if (remainingInStep <= 0) {
            stepIndex++;
            if (stepIndex >= plan.size()) {
                stopInternal("Готово", false);
                notify(client.player, "Готово! Цепочка крафтов завершена.");
                return;
            }
            remainingInStep = plan.get(stepIndex).crafts();
            completedInStep = 0;
        }
        stage = Stage.PLACE_INPUTS;
        status = "Шаг " + (stepIndex + 1) + "/" + plan.size() + ", осталось " + remainingInStep;
        tickDelay = 1;
    }

    private boolean gridIsEmpty(CraftingScreenHandler handler) {
        for (int i = 0; i < currentGridSize; i++) {
            if (!handler.getSlot(currentGridStart + i).getStack().isEmpty()) return false;
        }
        return true;
    }

    private static Map<String, Long> inventoryCounts(PlayerEntity player) {
        Map<String, Long> counts = new HashMap<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (!stack.isEmpty()) counts.merge(RecipeStore.fingerprint(stack), (long) stack.getCount(), Long::sum);
        }
        return counts;
    }

    private static long countInPlayerInventory(ScreenHandler handler, ItemStack template) {
        long count = 0;
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot slot = handler.getSlot(slotId);
            ItemStack stack = slot.getStack();
            if (!stack.isEmpty() && ItemStack.canCombine(stack, template)) count += stack.getCount();
        }
        return count;
    }

    private static void click(MinecraftClient client, ScreenHandler handler, int slot, int button, SlotActionType type) {
        client.interactionManager.clickSlot(handler.syncId, slot, button, type, client.player);
    }

    private void fail(MinecraftClient client, String message) {
        lastError = message;
        stopInternal("Ошибка: " + message, false);
        if (client.player != null) notify(client.player, "Craft Assistant: " + message);
    }

    private void stopInternal(String newStatus, boolean clearPlan) {
        active = false;
        stage = Stage.IDLE;
        actions.clear();
        tickDelay = 0;
        timeout = 0;
        lastSourceSlot = -1;
        status = newStatus;
        if (clearPlan) plan = List.of();
    }

    private static void notify(PlayerEntity player, String message) {
        player.sendMessage(Text.literal("[Craft Assistant] " + message), false);
    }

    private record ClickAction(int slot, int button, SlotActionType type, boolean sourceSlot) { }
    private record Portion(int targetSlot, int count) { }
}
