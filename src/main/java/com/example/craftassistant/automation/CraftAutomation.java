package com.example.craftassistant.automation;

import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CraftAutomation {
    private enum Stage {
        IDLE, SCAN_CHESTS, WAIT_CHEST_OPEN, LOOT_CHEST, WAIT_CHEST_TRANSFER,
        CLOSE_CHEST, WAIT_CHEST_CLOSE, WAITING_FOR_TABLE,
        PLACE_INPUTS, WAIT_RESULT, WAIT_BATCH_DONE, CLEANUP
    }

    private static final int MAX_ACTIONS_PER_TICK = 8;

    private final RecipeStore store;
    private final Deque<ClickAction> actions = new ArrayDeque<>();
    private final Map<String, MissingRequirement> missing = new LinkedHashMap<>();
    private final List<BlockPos> chestCandidates = new ArrayList<>();

    private List<CraftPlanner.PlanStep> plan = List.of();
    private int stepIndex;
    private long remainingInStep;
    private long currentBatchCrafts;
    private long completedBatchCrafts;
    private long inventoryCountBefore;
    private int currentResultSlot;
    private int currentGridStart;
    private int currentGridSize;
    private int lastSourceSlot = -1;
    private int timeout;
    private int settleTicks;
    private int chestIndex;
    private int chestSlot;
    private BlockPos currentChest;
    private ItemStack pendingChestStack = ItemStack.EMPTY;
    private long chestCountBefore;
    private Stage stage = Stage.IDLE;
    private String status = "Ожидание";
    private String lastError = "";
    private ItemStack targetOutput = ItemStack.EMPTY;
    private int targetAmount;
    private boolean active;
    private boolean cleanupQueued;

    public CraftAutomation(RecipeStore store) { this.store = store; }

    public boolean isActive() { return active; }
    public String status() { return status; }
    public String lastError() { return lastError; }

    public void arm(MinecraftClient client, RecipeDefinition targetRecipe, int amount) {
        if (client.player == null || targetRecipe == null) return;
        stopInternal("Остановлено", true);
        targetOutput = targetRecipe.output();
        targetAmount = amount;
        lastError = "";

        try {
            CraftPlanner.Plan created = buildPlan(client);
            if (created.steps().isEmpty() && created.missingResources().isEmpty()) {
                status = "Целевое количество уже есть в инвентаре";
                notify(client.player, "Нужное количество уже есть в инвентаре. Создавать ничего не нужно.");
                return;
            }

            if (!created.missingResources().isEmpty()) {
                missing.clear();
                for (CraftPlanner.MissingResource resource : created.missingResources()) {
                    missing.put(RecipeStore.fingerprint(resource.stack()),
                            new MissingRequirement(resource.stack(), resource.count()));
                }

                chestCandidates.clear();
                chestCandidates.addAll(findNearbyContainers(client, store.getChestSearchRadius()));
                if (chestCandidates.isEmpty()) {
                    failBeforeStart(client, "Не хватает базовых ресурсов: " + describeMissing()
                            + ". В радиусе " + store.getChestSearchRadius()
                            + " блоков не найдено доступных сундуков, бочек или шалкеров.");
                    return;
                }

                active = true;
                chestIndex = 0;
                stage = Stage.SCAN_CHESTS;
                status = "Ищу ресурсы в " + chestCandidates.size() + " контейнерах";
                notify(client.player, "Не хватает: " + describeMissing()
                        + ". Проверяю контейнеры в радиусе " + store.getChestSearchRadius()
                        + " блоков. Оставайся рядом с ними.");
                client.setScreen(null);
                return;
            }

            installPlan(created, client);
        } catch (CraftPlanner.PlanningException exception) {
            failBeforeStart(client, exception.getMessage());
        }
    }

    private CraftPlanner.Plan buildPlan(MinecraftClient client) throws CraftPlanner.PlanningException {
        return CraftPlanner.create(store.all(), inventoryCounts(client.player), targetOutput, targetAmount);
    }

    private void installPlan(CraftPlanner.Plan created, MinecraftClient client) {
        if (!created.missingResources().isEmpty()) {
            failBeforeStart(client, "Недостающие ресурсы не были найдены: " + describeMissing());
            return;
        }

        missing.clear();
        plan = created.steps();
        stepIndex = 0;
        remainingInStep = plan.isEmpty() ? 0 : plan.get(0).crafts();
        currentBatchCrafts = 0;
        completedBatchCrafts = 0;
        actions.clear();

        if (plan.isEmpty()) {
            stopInternal("Готово", false);
            notify(client.player, "Все нужные предметы уже находятся в инвентаре или контейнерах.");
            return;
        }

        active = true;
        stage = Stage.WAITING_FOR_TABLE;
        status = "План готов: " + created.scheduledCrafts() + " крафтов в пакетном режиме";
        notify(client.player, "Ресурсов хватает. План: " + created.scheduledCrafts()
                + " крафтов. Открой обычный верстак 3×3 с пустой сеткой.");
        client.setScreen(null);
    }

    public void stop(MinecraftClient client) {
        if (!active) return;
        boolean cursorNeedsManualPlacement = false;

        if (client.player != null && client.player.currentScreenHandler instanceof CraftingScreenHandler handler
                && !handler.getCursorStack().isEmpty()) {
            if (lastSourceSlot >= 0 && lastSourceSlot < handler.slots.size()) {
                Slot source = handler.getSlot(lastSourceSlot);
                ItemStack cursor = handler.getCursorStack();
                ItemStack inSource = source.getStack();
                boolean canSafelyReturn = inSource.isEmpty()
                        || (ItemStack.canCombine(inSource, cursor)
                        && source.getMaxItemCount(cursor) - inSource.getCount() >= cursor.getCount());
                if (canSafelyReturn) click(client, handler, lastSourceSlot, 0, SlotActionType.PICKUP);
                else cursorNeedsManualPlacement = true;
            } else {
                cursorNeedsManualPlacement = true;
            }
        }

        if (client.player != null && client.currentScreen instanceof GenericContainerScreen) {
            client.player.closeHandledScreen();
        }
        stopInternal("Остановлено пользователем", true);
        if (client.player != null) {
            notify(client.player, cursorNeedsManualPlacement
                    ? "Остановлено. Предмет остался на курсоре — перемести его в инвентарь вручную."
                    : "Автоматизация остановлена.");
        }
    }

    public void tick(MinecraftClient client) {
        if (!active) return;
        if (client.player == null || client.world == null || client.interactionManager == null) {
            stopInternal("Нет подключения к миру", true);
            return;
        }

        if (isChestStage()) {
            tickChestSearch(client);
            return;
        }

        if (stage == Stage.WAITING_FOR_TABLE) {
            if (!(client.currentScreen instanceof CraftingScreen)
                    || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
                status = "Ожидаю обычный верстак 3×3";
                return;
            }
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
                fail(client, "Освободи все 9 слотов верстака перед запуском.");
                return;
            }
            stage = Stage.PLACE_INPUTS;
            status = "Готовлю первую партию";
        }

        if (!(client.currentScreen instanceof CraftingScreen)
                || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
            if (stage != Stage.WAITING_FOR_TABLE) {
                stopInternal("Верстак закрыт — выполнение остановлено", true);
                notify(client.player, "Верстак закрыт. Автоматизация остановлена.");
            }
            return;
        }

        int processed = 0;
        while (!actions.isEmpty() && processed < MAX_ACTIONS_PER_TICK) {
            ClickAction action = actions.removeFirst();
            if (action.sourceSlot()) lastSourceSlot = action.slot();
            click(client, handler, action.slot(), action.button(), action.type());
            processed++;
        }
        if (!actions.isEmpty()) return;

        switch (stage) {
            case PLACE_INPUTS -> prepareBatch(client, handler);
            case WAIT_RESULT -> waitForRecipeResult(client, handler);
            case WAIT_BATCH_DONE -> waitForBatchDone(client, handler);
            case CLEANUP -> finishBatchCleanup(client, handler);
            default -> { }
        }
    }

    private boolean isChestStage() {
        return stage == Stage.SCAN_CHESTS || stage == Stage.WAIT_CHEST_OPEN
                || stage == Stage.LOOT_CHEST || stage == Stage.WAIT_CHEST_TRANSFER
                || stage == Stage.CLOSE_CHEST || stage == Stage.WAIT_CHEST_CLOSE;
    }

    private void tickChestSearch(MinecraftClient client) {
        switch (stage) {
            case SCAN_CHESTS -> openNextChest(client);
            case WAIT_CHEST_OPEN -> {
                if (client.currentScreen instanceof GenericContainerScreen
                        && client.player.currentScreenHandler instanceof GenericContainerScreenHandler handler) {
                    if (!handler.getCursorStack().isEmpty()) {
                        fail(client, "Курсор занят предметом. Убери его перед поиском ресурсов.");
                        return;
                    }
                    chestSlot = 0;
                    stage = Stage.LOOT_CHEST;
                    status = "Проверяю контейнер " + (chestIndex + 1) + "/" + chestCandidates.size();
                } else if (--timeout <= 0) {
                    chestIndex++;
                    stage = Stage.SCAN_CHESTS;
                }
            }
            case LOOT_CHEST -> lootCurrentChest(client);
            case WAIT_CHEST_TRANSFER -> waitForChestTransfer(client);
            case CLOSE_CHEST -> closeCurrentChest(client);
            case WAIT_CHEST_CLOSE -> {
                if (!(client.currentScreen instanceof GenericContainerScreen)) {
                    chestIndex++;
                    stage = Stage.SCAN_CHESTS;
                } else if (--timeout <= 0) {
                    client.player.closeHandledScreen();
                    chestIndex++;
                    stage = Stage.SCAN_CHESTS;
                }
            }
            default -> { }
        }
    }

    private void openNextChest(MinecraftClient client) {
        if (allResourcesFound()) {
            finishChestSearch(client);
            return;
        }

        while (chestIndex < chestCandidates.size()) {
            BlockPos pos = chestCandidates.get(chestIndex);
            BlockEntity blockEntity = client.world.getBlockEntity(pos);
            if (!(blockEntity instanceof Inventory)
                    || client.player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 25.0) {
                chestIndex++;
                continue;
            }

            BlockHitResult hit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false);
            client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
            currentChest = pos;
            timeout = 30;
            stage = Stage.WAIT_CHEST_OPEN;
            status = "Открываю контейнер " + (chestIndex + 1) + "/" + chestCandidates.size();
            return;
        }

        finishChestSearch(client);
    }

    private void lootCurrentChest(MinecraftClient client) {
        if (!(client.currentScreen instanceof GenericContainerScreen)
                || !(client.player.currentScreenHandler instanceof GenericContainerScreenHandler handler)) {
            chestIndex++;
            stage = Stage.SCAN_CHESTS;
            return;
        }
        if (allResourcesFound()) {
            stage = Stage.CLOSE_CHEST;
            return;
        }

        int containerSlots = handler.getRows() * 9;
        while (chestSlot < containerSlots) {
            Slot slot = handler.getSlot(chestSlot);
            ItemStack stack = slot.getStack();
            if (!stack.isEmpty() && slot.inventory != client.player.getInventory()) {
                String key = RecipeStore.fingerprint(stack);
                MissingRequirement requirement = missing.get(key);
                if (requirement != null && requirement.remaining > 0) {
                    pendingChestStack = stack.copy();
                    chestCountBefore = countInPlayerInventory(handler, pendingChestStack, client.player);
                    click(client, handler, chestSlot, 0, SlotActionType.QUICK_MOVE);
                    timeout = 12;
                    stage = Stage.WAIT_CHEST_TRANSFER;
                    status = "Забираю " + stack.getName().getString() + " из контейнера";
                    return;
                }
            }
            chestSlot++;
        }
        stage = Stage.CLOSE_CHEST;
    }

    private void waitForChestTransfer(MinecraftClient client) {
        if (!(client.player.currentScreenHandler instanceof GenericContainerScreenHandler handler)) {
            chestIndex++;
            stage = Stage.SCAN_CHESTS;
            return;
        }

        long current = countInPlayerInventory(handler, pendingChestStack, client.player);
        long moved = current - chestCountBefore;
        if (moved > 0) {
            MissingRequirement requirement = missing.get(RecipeStore.fingerprint(pendingChestStack));
            if (requirement != null) requirement.remaining = Math.max(0, requirement.remaining - moved);
            chestSlot++;
            stage = allResourcesFound() ? Stage.CLOSE_CHEST : Stage.LOOT_CHEST;
            return;
        }
        if (--timeout <= 0) {
            chestSlot++;
            stage = Stage.LOOT_CHEST;
        }
    }

    private void closeCurrentChest(MinecraftClient client) {
        if (client.player.currentScreenHandler instanceof GenericContainerScreenHandler) {
            client.player.closeHandledScreen();
        }
        timeout = 20;
        stage = Stage.WAIT_CHEST_CLOSE;
    }

    private void finishChestSearch(MinecraftClient client) {
        if (client.player == null) return;
        try {
            CraftPlanner.Plan refreshed = buildPlan(client);
            if (!refreshed.missingResources().isEmpty()) {
                String missingText = refreshed.missingResources().stream()
                        .map(item -> item.stack().getName().getString() + " ×" + item.count())
                        .reduce((a, b) -> a + ", " + b).orElse("неизвестные ресурсы");
                fail(client, "После проверки контейнеров не хватает: " + missingText
                        + ". Контейнеры должны быть рядом, доступны для открытия и содержать такие же предметы.");
                return;
            }
            installPlan(refreshed, client);
        } catch (CraftPlanner.PlanningException exception) {
            fail(client, exception.getMessage());
        }
    }

    private List<BlockPos> findNearbyContainers(MinecraftClient client, int radius) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos center = client.player.getBlockPos();
        int r = Math.max(1, Math.min(6, radius));
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    BlockPos pos = center.add(dx, dy, dz);
                    if (client.player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 25.0) continue;
                    var block = client.world.getBlockState(pos).getBlock();
                    if (!(block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock)) {
                        continue;
                    }
                    if (client.world.getBlockEntity(pos) instanceof Inventory) found.add(pos.toImmutable());
                }
            }
        }
        found.sort(Comparator.comparingDouble(pos -> client.player.squaredDistanceTo(Vec3d.ofCenter(pos))));
        return found;
    }

    private boolean allResourcesFound() {
        for (MissingRequirement requirement : missing.values()) {
            if (requirement.remaining > 0) return false;
        }
        return true;
    }

    private String describeMissing() {
        return missing.values().stream().filter(item -> item.remaining > 0)
                .map(item -> item.stack.getName().getString() + " ×" + item.remaining)
                .reduce((a, b) -> a + ", " + b).orElse("ничего");
    }

    private void prepareBatch(MinecraftClient client, CraftingScreenHandler handler) {
        if (stepIndex >= plan.size()) {
            stopInternal("Готово", false);
            notify(client.player, "Готово! Вся цепочка крафтов завершена.");
            return;
        }
        if (!gridIsEmpty(handler) || !handler.getCursorStack().isEmpty()) {
            fail(client, "Сетка верстака или курсор не пусты. Остановка для сохранности предметов.");
            return;
        }

        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long batch = Math.min(remainingInStep, 64L);
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            Slot target = handler.getSlot(currentGridStart + ingredient.gridPosition());
            int perCraft = Math.max(1, ingredient.stack().getCount());
            batch = Math.min(batch, target.getMaxItemCount(ingredient.stack()) / perCraft);
        }
        if (batch < 1) {
            fail(client, "Для рецепта невозможно собрать даже одну партию ингредиентов в сетке 3×3.");
            return;
        }
        currentBatchCrafts = batch;
        completedBatchCrafts = 0;

        Map<Integer, Integer> simulatedCounts = new LinkedHashMap<>();
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot source = handler.getSlot(slotId);
            if (source.inventory == client.player.getInventory()
                    && source.getIndex() >= 0 && source.getIndex() < 36) {
                simulatedCounts.put(slotId, source.getStack().getCount());
            }
        }

        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            int targetSlot = currentGridStart + ingredient.gridPosition();
            long needed = (long) ingredient.stack().getCount() * batch;
            for (int sourceSlot = 10; sourceSlot <= 45 && needed > 0; sourceSlot++) {
                Slot source = handler.getSlot(sourceSlot);
                if (source.inventory != client.player.getInventory()) continue;
                ItemStack sourceStack = source.getStack();
                int simulated = simulatedCounts.getOrDefault(sourceSlot, 0);
                if (simulated <= 0 || sourceStack.isEmpty()
                        || !ItemStack.canCombine(sourceStack, ingredient.stack())) continue;

                int take = (int) Math.min(simulated, needed);
                actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));
                if (take == simulated) {
                    actions.addLast(new ClickAction(targetSlot, 0, SlotActionType.PICKUP, false));
                } else {
                    for (int i = 0; i < take; i++) {
                        actions.addLast(new ClickAction(targetSlot, 1, SlotActionType.PICKUP, false));
                    }
                    actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));
                }

                simulatedCounts.put(sourceSlot, simulated - take);
                needed -= take;
            }

            if (needed > 0) {
                actions.clear();
                fail(client, "После поиска ресурсов не хватает «" + ingredient.stack().getName().getString()
                        + "» ×" + needed + ". Проверь инвентарь и доступные контейнеры.");
                return;
            }
        }

        if (actions.isEmpty()) {
            fail(client, "Не удалось подготовить ингредиенты для крафта.");
            return;
        }

        stage = Stage.WAIT_RESULT;
        timeout = 100;
        status = "Партия " + batch + " крафтов: раскладываю стаки";
    }

    private void waitForRecipeResult(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack result = handler.getSlot(currentResultSlot).getStack();
        if (!result.isEmpty() && ItemStack.canCombine(result, recipe.output())) {
            inventoryCountBefore = countInPlayerInventory(handler, recipe.output(), client.player);
            click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
            timeout = 80;
            settleTicks = 0;
            stage = Stage.WAIT_BATCH_DONE;
            status = "Крафчу партию " + currentBatchCrafts + " через Shift+ЛКМ";
            return;
        }
        if (--timeout <= 0) {
            fail(client, "Сервер не показал ожидаемый результат. Проверь сохранённый рецепт.");
        }
    }

    private void waitForBatchDone(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output(), client.player);
        long producedItems = now - inventoryCountBefore;
        long outputPerCraft = Math.max(1, recipe.output().getCount());

        if (producedItems > 0) {
            if (producedItems % outputPerCraft != 0) {
                fail(client, "Количество полученного результата не совпало с записанным рецептом. Проверь инвентарь.");
                return;
            }
            long crafted = producedItems / outputPerCraft;
            if (crafted > currentBatchCrafts) {
                fail(client, "Сервер выдал больше предметов, чем было запланировано. Остановка для безопасности.");
                return;
            }

            ItemStack result = handler.getSlot(currentResultSlot).getStack();
            if (result.isEmpty() || ++settleTicks >= 8) {
                completedBatchCrafts = crafted;
                queueGridCleanup(handler);
                timeout = 60;
                stage = Stage.CLEANUP;
                status = "Получено " + producedItems + " предметов. Возвращаю остатки ингредиентов.";
                return;
            }
        }

        if (--timeout <= 0) {
            fail(client, "Shift+ЛКМ не перенёс результат. Проверь свободное место в инвентаре и ограничения сервера.");
        }
    }

    private void queueGridCleanup(CraftingScreenHandler handler) {
        for (int i = 0; i < currentGridSize; i++) {
            int slotId = currentGridStart + i;
            if (!handler.getSlot(slotId).getStack().isEmpty()) {
                actions.addLast(new ClickAction(slotId, 0, SlotActionType.QUICK_MOVE, false));
            }
        }
        cleanupQueued = true;
    }

    private void finishBatchCleanup(MinecraftClient client, CraftingScreenHandler handler) {
        if (!actions.isEmpty()) return;
        if (!handler.getCursorStack().isEmpty()) {
            fail(client, "Предмет остался на курсоре. Остановил автоматизацию для безопасности.");
            return;
        }
        if (!gridIsEmpty(handler)) {
            if (!cleanupQueued) {
                queueGridCleanup(handler);
                return;
            }
            if (--timeout <= 0) {
                fail(client, "Не удалось вернуть остатки ингредиентов в инвентарь. Проверь свободные слоты.");
            }
            return;
        }

        cleanupQueued = false;
        if (completedBatchCrafts <= 0) {
            fail(client, "Партия не создала ни одного предмета. Проверь рецепт и инвентарь.");
            return;
        }

        remainingInStep -= completedBatchCrafts;
        if (remainingInStep <= 0) {
            stepIndex++;
            if (stepIndex >= plan.size()) {
                stopInternal("Готово", false);
                notify(client.player, "Готово! Цепочка крафтов завершена.");
                return;
            }
            remainingInStep = plan.get(stepIndex).crafts();
        }

        status = completedBatchCrafts < currentBatchCrafts
                ? "Сервер выполнил " + completedBatchCrafts + "/" + currentBatchCrafts + " крафтов партии. Продолжаю."
                : "Шаг " + (stepIndex + 1) + "/" + plan.size() + " готов. Продолжаю.";
        stage = Stage.PLACE_INPUTS;
    }

    private boolean gridIsEmpty(CraftingScreenHandler handler) {
        for (int i = 0; i < currentGridSize; i++) {
            if (!handler.getSlot(currentGridStart + i).getStack().isEmpty()) return false;
        }
        return true;
    }

    private static Map<String, Long> inventoryCounts(PlayerEntity player) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (!stack.isEmpty()) {
                counts.merge(RecipeStore.fingerprint(stack), (long) stack.getCount(), Long::sum);
            }
        }
        return counts;
    }

    private static long countInPlayerInventory(ScreenHandler handler, ItemStack template, PlayerEntity player) {
        long count = 0;
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.getSlot(i);
            if (slot.inventory != player.getInventory()) continue;
            ItemStack stack = slot.getStack();
            if (!stack.isEmpty() && ItemStack.canCombine(stack, template)) count += stack.getCount();
        }
        return count;
    }

    private static void click(MinecraftClient client, ScreenHandler handler, int slot,
                              int button, SlotActionType type) {
        client.interactionManager.clickSlot(handler.syncId, slot, button, type, client.player);
    }

    private void failBeforeStart(MinecraftClient client, String message) {
        lastError = message;
        stopInternal("Не удалось подготовить крафт", true);
        if (client.player != null) notify(client.player, "Craft Assistant: " + message);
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
        timeout = 0;
        settleTicks = 0;
        lastSourceSlot = -1;
        cleanupQueued = false;
        chestCandidates.clear();
        missing.clear();
        status = newStatus;
        if (clearPlan) {
            plan = List.of();
            targetOutput = ItemStack.EMPTY;
            targetAmount = 0;
        }
    }

    private static void notify(PlayerEntity player, String message) {
        player.sendMessage(Text.literal("[Craft Assistant] " + message), false);
    }

    private record ClickAction(int slot, int button, SlotActionType type, boolean sourceSlot) { }

    private static final class MissingRequirement {
        private final ItemStack stack;
        private long remaining;
        private MissingRequirement(ItemStack stack, long remaining) {
            this.stack = stack.copy();
            this.remaining = remaining;
        }
    }
}
