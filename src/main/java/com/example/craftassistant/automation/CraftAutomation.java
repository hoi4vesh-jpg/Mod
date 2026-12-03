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

/**
 * Client-side automation through ordinary inventory clicks. The plan survives
 * missing materials and pauses until inventory or nearby containers are replenished.
 */
public final class CraftAutomation {
    private enum Stage {
        IDLE, WAITING_FOR_TABLE, PLACE_INPUTS, WAIT_RESULT, WAIT_BATCH_DONE,
        WAIT_FALLBACK_OUTPUT, WAIT_FALLBACK_STORE, CLEANUP,
        SCAN_CHESTS, WAIT_CHEST_OPEN, LOOT_CHEST, WAIT_CHEST_TRANSFER,
        CLOSE_CHEST, WAIT_CHEST_CLOSE, WAITING_FOR_RESOURCES, WAITING_FOR_OUTPUT_SPACE
    }

    private static final int ACTIONS_PER_TICK = 32;
    private static final int MAX_BATCH_CRAFTS = 64;

    private final RecipeStore store;
    private final Deque<ClickAction> actions = new ArrayDeque<>();
    private final Map<String, MissingRequirement> missing = new LinkedHashMap<>();
    private final List<BlockPos> chestCandidates = new ArrayList<>();

    private List<CraftPlanner.PlanStep> plan = List.of();
    private int stepIndex;
    private int requestedAmount = 1;
    private long remainingInStep;
    private long currentBatchCrafts;
    private long completedBatchCrafts;
    private long inventoryCountBefore;
    private long lastObservedOutputCount;
    private int currentResultSlot;
    private int currentGridStart;
    private int currentGridSize;
    private int lastSourceSlot = -1;
    private int timeout;
    private int stableTicks;
    private int resourceWaitTicks;
    private int chestIndex;
    private int chestSlot;
    private ItemStack pendingChestStack = ItemStack.EMPTY;

    private Stage stage = Stage.IDLE;
    private String status = "Ожидание";
    private String lastError = "";
    private ItemStack targetOutput = ItemStack.EMPTY;
    private boolean active;
    private boolean cleanupQueued;

    public CraftAutomation(RecipeStore store) { this.store = store; }

    public boolean isActive() { return active; }
    public String status() { return status; }
    public String lastError() { return lastError; }

    public void arm(MinecraftClient client, RecipeDefinition targetRecipe, int amount) {
        if (client.player == null || targetRecipe == null) return;
        stopInternal("Остановлено", true);

        requestedAmount = Math.max(1, Math.min(1_000_000, amount));
        targetOutput = targetRecipe.output();
        lastError = "";

        try {
            CraftPlanner.Plan created = buildPlan(client);
            if (created.steps().isEmpty() && created.missingResources().isEmpty()) {
                status = "Целевое количество уже есть в инвентаре";
                notify(client.player, "Нужное количество уже есть в инвентаре. Создавать ничего не нужно.");
                return;
            }
            if (created.steps().isEmpty()) {
                failBeforeStart(client, "Для целевого предмета не найден записанный рецепт.");
                return;
            }

            plan = created.steps();
            stepIndex = 0;
            remainingInStep = plan.get(0).crafts();
            active = true;
            status = "План готов: " + created.scheduledCrafts() + " крафтов";

            if (!created.missingResources().isEmpty()) {
                setMissing(created.missingResources());
                beginChestSearch(client);
            } else {
                stage = Stage.WAITING_FOR_TABLE;
                notify(client.player, "План готов: " + created.scheduledCrafts()
                        + " крафтов. Открой обычный верстак 3×3 с пустой сеткой.");
                client.setScreen(null);
            }
        } catch (CraftPlanner.PlanningException exception) {
            failBeforeStart(client, exception.getMessage());
        }
    }

    private CraftPlanner.Plan buildPlan(MinecraftClient client) throws CraftPlanner.PlanningException {
        return CraftPlanner.create(store.all(), inventoryCounts(client.player), targetOutput, requestedAmount);
    }

    private static Map<String, Long> inventoryCounts(PlayerEntity player) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (!stack.isEmpty()) counts.merge(RecipeStore.matchKey(stack), (long) stack.getCount(), Long::sum);
        }
        return counts;
    }

    private void setMissing(List<CraftPlanner.MissingResource> resources) {
        missing.clear();
        for (CraftPlanner.MissingResource resource : resources) {
            missing.put(RecipeStore.matchKey(resource.stack()),
                    new MissingRequirement(resource.stack(), resource.count()));
        }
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
                        || (RecipeStore.matches(inSource, cursor)
                        && source.getMaxItemCount(cursor) - inSource.getCount() >= cursor.getCount());
                if (canSafelyReturn) click(client, handler, lastSourceSlot, 0, SlotActionType.PICKUP);
                else cursorNeedsManualPlacement = true;
            } else {
                cursorNeedsManualPlacement = true;
            }
        }

        if (client.player != null && client.player.currentScreenHandler instanceof GenericContainerScreenHandler) {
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

        if (stage == Stage.WAITING_FOR_RESOURCES) {
            tickWaitingForResources(client);
            return;
        }

        if (stage == Stage.WAITING_FOR_TABLE) {
            if (!(client.currentScreen instanceof CraftingScreen)
                    || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
                status = "Ожидаю обычный верстак 3×3";
                return;
            }
            if (!initialiseCraftingTable(client, handler)) return;
            stage = Stage.PLACE_INPUTS;
        }

        if (!(client.currentScreen instanceof CraftingScreen)
                || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
            if (stage != Stage.WAITING_FOR_TABLE) {
                stage = Stage.WAITING_FOR_TABLE;
                status = "Верстак закрыт. Открой его снова — план сохранён.";
                actions.clear();
                notify(client.player, status);
            }
            return;
        }

        if (stage == Stage.WAITING_FOR_OUTPUT_SPACE) {
            tickWaitingForOutputSpace(client, handler);
            return;
        }

        int processed = 0;
        while (!actions.isEmpty() && processed < ACTIONS_PER_TICK) {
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
            case WAIT_FALLBACK_OUTPUT -> waitForFallbackOutput(client, handler);
            case WAIT_FALLBACK_STORE -> waitForFallbackStore(client, handler);
            case CLEANUP -> finishBatchCleanup(client, handler);
            default -> { }
        }
    }

    private boolean initialiseCraftingTable(MinecraftClient client, CraftingScreenHandler handler) {
        if (!handler.getCursorStack().isEmpty()) {
            fail(client, "Убери предмет с курсора мыши перед запуском.");
            return false;
        }
        currentResultSlot = handler.getCraftingResultSlotIndex();
        currentGridSize = handler.getCraftingWidth() * handler.getCraftingHeight();
        currentGridStart = currentResultSlot + 1;
        if (currentGridSize != 9) {
            fail(client, "Нужен обычный верстак с сеткой 3×3.");
            return false;
        }
        if (!gridIsEmpty(handler)) {
            fail(client, "Освободи все 9 слотов верстака перед запуском.");
            return false;
        }
        return true;
    }

    private void tickWaitingForResources(MinecraftClient client) {
        if (canCraftOneCurrentStep(client.player)) {
            resourceWaitTicks = 0;
            stage = Stage.WAITING_FOR_TABLE;
            status = "Ресурсы появились. Открой верстак — продолжаю автоматически.";
            notify(client.player, status);
            return;
        }

        if (++resourceWaitTicks >= 100) {
            resourceWaitTicks = 0;
            setMissing(missingForCurrentStep(client.player));
            beginChestSearch(client);
        }
    }

    private void tickWaitingForOutputSpace(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack cursor = handler.getCursorStack();

        if (!cursor.isEmpty() && RecipeStore.matches(cursor, recipe.output())) {
            int destination = findOutputInventorySlot(handler, cursor, client);
            if (destination >= 0) {
                click(client, handler, destination, 0, SlotActionType.PICKUP);
                timeout = 80;
                stage = Stage.WAIT_FALLBACK_STORE;
                status = "Перемещаю результат в освободившийся слот.";
            } else {
                status = "Инвентарь заполнен — освободи слот для результата.";
            }
            return;
        }

        ItemStack output = handler.getSlot(currentResultSlot).getStack();
        if (output.isEmpty()) {
            fail(client, "Слот результата пуст. Проверь инвентарь и сервер.");
            return;
        }

        if (hasInventorySpace(client.player, output)) {
            lastObservedOutputCount = countInPlayerInventory(handler, output, client.player);
            stableTicks = 0;
            timeout = 100;
            click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
            stage = Stage.WAIT_BATCH_DONE;
            status = "Свободное место появилось. Продолжаю забирать результат Shift+ЛКМ.";
        } else {
            status = "Инвентарь заполнен — освободи место для результата.";
        }
    }

    private boolean isChestStage() {
        return stage == Stage.SCAN_CHESTS || stage == Stage.WAIT_CHEST_OPEN
                || stage == Stage.LOOT_CHEST || stage == Stage.WAIT_CHEST_TRANSFER
                || stage == Stage.CLOSE_CHEST || stage == Stage.WAIT_CHEST_CLOSE;
    }

    private void beginChestSearch(MinecraftClient client) {
        if (client.player == null || client.world == null) return;

        if (client.player.currentScreenHandler instanceof CraftingScreenHandler
                || client.player.currentScreenHandler instanceof GenericContainerScreenHandler) {
            client.player.closeHandledScreen();
        }
        client.setScreen(null);

        chestCandidates.clear();
        chestCandidates.addAll(findNearbyContainers(client, store.getChestSearchRadius()));
        chestIndex = 0;
        chestSlot = 0;
        resourceWaitTicks = 0;

        if (chestCandidates.isEmpty()) {
            stage = Stage.WAITING_FOR_RESOURCES;
            status = "Не хватает " + describeMissing() + ". Жду пополнения инвентаря или контейнеров.";
            notify(client.player, status);
            return;
        }

        stage = Stage.SCAN_CHESTS;
        status = "Ищу " + describeMissing() + " в " + chestCandidates.size() + " контейнерах";
        notify(client.player, status);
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

            BlockHitResult hit = new BlockHitResult(
                    new Vec3d(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5),
                    Direction.UP, pos, false);
            client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
            timeout = 30;
            stage = Stage.WAIT_CHEST_OPEN;
            status = "Открываю контейнер " + (chestIndex + 1) + "/" + chestCandidates.size();
            return;
        }
        finishChestSearch(client);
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
                MissingRequirement requirement = findMissing(stack);
                if (requirement != null && requirement.remaining > 0) {
                    pendingChestStack = stack.copy();
                    inventoryCountBefore = countInPlayerInventory(handler, pendingChestStack, client.player);
                    click(client, handler, chestSlot, 0, SlotActionType.QUICK_MOVE);
                    timeout = 15;
                    stage = Stage.WAIT_CHEST_TRANSFER;
                    status = "Забираю " + stack.getName().getString();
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

        long now = countInPlayerInventory(handler, pendingChestStack, client.player);
        long moved = now - inventoryCountBefore;
        if (moved > 0) {
            MissingRequirement requirement = findMissing(pendingChestStack);
            if (requirement != null) requirement.remaining = Math.max(0, requirement.remaining - moved);
            ItemStack left = handler.getSlot(chestSlot).getStack();
            if (requirement != null && requirement.remaining > 0
                    && RecipeStore.matches(left, pendingChestStack)) {
                stage = Stage.LOOT_CHEST;
            } else {
                chestSlot++;
                stage = Stage.LOOT_CHEST;
            }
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
        if (canCraftOneCurrentStep(client.player)) {
            missing.clear();
            stage = Stage.WAITING_FOR_TABLE;
            status = "Ресурсы найдены. Открой верстак — продолжаю.";
            notify(client.player, status);
        } else {
            setMissing(missingForCurrentStep(client.player));
            stage = Stage.WAITING_FOR_RESOURCES;
            resourceWaitTicks = 0;
            status = "Пауза: не хватает " + describeMissing() + ". Задача сохранена.";
            notify(client.player, status + " Автопоиск контейнеров повторится.");
        }
    }

    private List<BlockPos> findNearbyContainers(MinecraftClient client, int radius) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos center = client.player.getBlockPos();
        int r = Math.max(1, Math.min(5, radius));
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

    private void prepareBatch(MinecraftClient client, CraftingScreenHandler handler) {
        if (stepIndex >= plan.size()) {
            complete(client);
            return;
        }
        if (!gridIsEmpty(handler) || !handler.getCursorStack().isEmpty()) {
            fail(client, "Сетка верстака или курсор не пусты. Остановка для сохранности предметов.");
            return;
        }

        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        Map<String, Long> perCraft = requirementsPerCraft(recipe);
        long batch = Math.min(remainingInStep, MAX_BATCH_CRAFTS);

        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            Slot target = handler.getSlot(currentGridStart + ingredient.gridPosition());
            int perSlot = Math.max(1, ingredient.stack().getCount());
            batch = Math.min(batch, target.getMaxItemCount(ingredient.stack()) / perSlot);
        }

        for (Map.Entry<String, Long> requirement : perCraft.entrySet()) {
            long available = countInPlayerInventory(client.player,
                    stackForRequirement(recipe, requirement.getKey()));
            batch = Math.min(batch, available / requirement.getValue());
        }

        if (batch < 1) {
            setMissing(missingForCurrentStep(client.player));
            beginChestSearch(client);
            return;
        }

        currentBatchCrafts = batch;
        completedBatchCrafts = 0;
        cleanupQueued = false;

        Map<Integer, Integer> simulatedCounts = new LinkedHashMap<>();
        Map<Integer, List<Portion>> transfers = new LinkedHashMap<>();
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot source = handler.getSlot(slotId);
            if (source.inventory == client.player.getInventory()
                    && source.getIndex() >= 0 && source.getIndex() < 36) {
                simulatedCounts.put(slotId, source.getStack().getCount());
            }
        }

        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            long needed = (long) ingredient.stack().getCount() * batch;
            int targetSlot = currentGridStart + ingredient.gridPosition();

            for (int sourceSlot = 10; sourceSlot <= 45 && needed > 0; sourceSlot++) {
                Slot source = handler.getSlot(sourceSlot);
                if (source.inventory != client.player.getInventory()) continue;
                ItemStack stack = source.getStack();
                int simulated = simulatedCounts.getOrDefault(sourceSlot, 0);
                if (simulated <= 0 || stack.isEmpty() || !RecipeStore.matches(stack, ingredient.stack())) continue;

                int take = (int) Math.min(simulated, needed);
                transfers.computeIfAbsent(sourceSlot, ignored -> new ArrayList<>())
                        .add(new Portion(targetSlot, take));
                simulatedCounts.put(sourceSlot, simulated - take);
                needed -= take;
            }

            if (needed > 0) {
                actions.clear();
                setMissing(missingForCurrentStep(client.player));
                beginChestSearch(client);
                return;
            }
        }

        for (Map.Entry<Integer, List<Portion>> transfer : transfers.entrySet()) {
            int sourceSlot = transfer.getKey();
            int cursorCount = handler.getSlot(sourceSlot).getStack().getCount();
            actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));

            for (Portion portion : transfer.getValue()) {
                if (portion.count() == cursorCount) {
                    actions.addLast(new ClickAction(portion.targetSlot(), 0, SlotActionType.PICKUP, false));
                    cursorCount = 0;
                } else {
                    for (int i = 0; i < portion.count(); i++) {
                        actions.addLast(new ClickAction(portion.targetSlot(), 1, SlotActionType.PICKUP, false));
                    }
                    cursorCount -= portion.count();
                }
            }

            if (cursorCount > 0) {
                actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));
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
        if (!result.isEmpty() && RecipeStore.matches(result, recipe.output())) {
            inventoryCountBefore = countInPlayerInventory(handler, recipe.output(), client.player);
            lastObservedOutputCount = inventoryCountBefore;
            stableTicks = 0;
            timeout = 100;
            click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
            stage = Stage.WAIT_BATCH_DONE;
            status = "Крафчу партию " + currentBatchCrafts + " через Shift+ЛКМ";
            return;
        }
        if (--timeout <= 0) fail(client, "Сервер не показал ожидаемый результат. Проверь сохранённый рецепт.");
    }

    private void waitForBatchDone(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output(), client.player);
        ItemStack remainingOutput = handler.getSlot(currentResultSlot).getStack();

        if (now > inventoryCountBefore) {
            if (now == lastObservedOutputCount) stableTicks++;
            else stableTicks = 0;
            lastObservedOutputCount = now;

            if (remainingOutput.isEmpty()) {
                finishProducedBatch(client, handler, now - inventoryCountBefore, recipe);
                return;
            }

            if (stableTicks >= 4) {
                if (hasInventorySpace(client.player, remainingOutput)) {
                    click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
                    stableTicks = 0;
                    lastObservedOutputCount = now;
                    timeout = 100;
                    status = "Забираю следующую партию результата.";
                } else {
                    stage = Stage.WAITING_FOR_OUTPUT_SPACE;
                    status = "Инвентарь заполнен — освободи место, результат ждёт в верстаке.";
                }
                return;
            }
        }

        if (--timeout <= 0) {
            if (remainingOutput.isEmpty() || !RecipeStore.matches(remainingOutput, recipe.output())) {
                fail(client, "Сервер закрыл слот результата, но предмет не появился в инвентаре. Проверь сервер.");
                return;
            }

            // Fallback for servers which don't implement quick-move on crafting output.
            inventoryCountBefore = countInPlayerInventory(handler, recipe.output(), client.player);
            click(client, handler, currentResultSlot, 0, SlotActionType.PICKUP);
            timeout = 60;
            stage = Stage.WAIT_FALLBACK_OUTPUT;
            status = "Shift+ЛКМ не сработал — забираю результат обычным кликом.";
        }
    }

    private void waitForFallbackOutput(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack cursor = handler.getCursorStack();
        if (!cursor.isEmpty() && RecipeStore.matches(cursor, recipe.output())) {
            int destination = findOutputInventorySlot(handler, cursor, client);
            if (destination >= 0) {
                click(client, handler, destination, 0, SlotActionType.PICKUP);
                timeout = 80;
                stage = Stage.WAIT_FALLBACK_STORE;
            } else {
                stage = Stage.WAITING_FOR_OUTPUT_SPACE;
            }
            return;
        }
        if (--timeout <= 0) fail(client, "Не удалось забрать предмет из выходного слота.");
    }

    private void waitForFallbackStore(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output(), client.player);
        if (handler.getCursorStack().isEmpty() && now > inventoryCountBefore) {
            finishProducedBatch(client, handler, now - inventoryCountBefore, recipe);
            return;
        }
        if (--timeout <= 0) {
            stage = Stage.WAITING_FOR_OUTPUT_SPACE;
            status = "Освободи место в инвентаре — результат ждёт перемещения.";
        }
    }

    private void finishProducedBatch(MinecraftClient client, CraftingScreenHandler handler,
                                     long producedItems, RecipeDefinition recipe) {
        long outputPerCraft = Math.max(1, recipe.output().getCount());
        if (producedItems <= 0 || producedItems % outputPerCraft != 0) {
            fail(client, "Количество результата не совпало с записанным рецептом. Проверь предметы.");
            return;
        }

        completedBatchCrafts = producedItems / outputPerCraft;
        if (completedBatchCrafts > currentBatchCrafts) {
            fail(client, "Сервер выдал больше предметов, чем было запланировано. Остановка для безопасности.");
            return;
        }

        queueGridCleanup(handler);
        timeout = 100;
        stage = Stage.CLEANUP;
        status = "Получено " + producedItems + " предметов. Возвращаю остатки ингредиентов.";
    }

    private void tickWaitingForOutputSpace(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack cursor = handler.getCursorStack();

        if (!cursor.isEmpty() && RecipeStore.matches(cursor, recipe.output())) {
            int destination = findOutputInventorySlot(handler, cursor, client);
            if (destination >= 0) {
                click(client, handler, destination, 0, SlotActionType.PICKUP);
                timeout = 80;
                stage = Stage.WAIT_FALLBACK_STORE;
                status = "Перемещаю результат в освободившийся слот.";
            } else {
                status = "Инвентарь заполнен — освободи слот для результата.";
            }
            return;
        }

        ItemStack output = handler.getSlot(currentResultSlot).getStack();
        if (output.isEmpty()) {
            fail(client, "Слот результата пуст. Проверь инвентарь и сервер.");
            return;
        }

        if (hasInventorySpace(client.player, output)) {
            lastObservedOutputCount = countInPlayerInventory(handler, output, client.player);
            stableTicks = 0;
            timeout = 100;
            click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
            stage = Stage.WAIT_BATCH_DONE;
            status = "Свободное место появилось. Продолжаю забирать результат.";
        } else {
            status = "Инвентарь заполнен — освободи место для результата.";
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
            fail(client, "На курсоре остался предмет. Остановил автоматизацию для безопасности.");
            return;
        }

        if (!gridIsEmpty(handler)) {
            if (!cleanupQueued) {
                queueGridCleanup(handler);
                timeout = 100;
                return;
            }
            if (--timeout <= 0) {
                cleanupQueued = false;
                timeout = 100;
                status = "Не хватает места для возврата ингредиентов. Освободи инвентарь.";
            }
            return;
        }

        cleanupQueued = false;
        if (completedBatchCrafts <= 0) {
            fail(client, "Партия не создала предметов. Проверь рецепт и ограничения сервера.");
            return;
        }

        remainingInStep -= completedBatchCrafts;
        if (remainingInStep <= 0) {
            stepIndex++;
            if (stepIndex >= plan.size()) {
                complete(client);
                return;
            }
            remainingInStep = plan.get(stepIndex).crafts();
        }

        status = "Партия завершена. Осталось крафтов на шаге: " + remainingInStep;
        stage = Stage.PLACE_INPUTS;
    }

    private void tickWaitingForResources(MinecraftClient client) {
        if (canCraftOneCurrentStep(client.player)) {
            resourceWaitTicks = 0;
            stage = Stage.WAITING_FOR_TABLE;
            status = "Ресурсы появились. Открой верстак — продолжаю автоматически.";
            notify(client.player, status);
            return;
        }

        if (++resourceWaitTicks >= 100) {
            resourceWaitTicks = 0;
            setMissing(missingForCurrentStep(client.player));
            beginChestSearch(client);
        }
    }

    private void finishChestSearch(MinecraftClient client) {
        if (client.player == null) return;
        if (canCraftOneCurrentStep(client.player)) {
            missing.clear();
            stage = Stage.WAITING_FOR_TABLE;
            status = "Ресурсы найдены. Открой верстак — продолжаю.";
            notify(client.player, status);
        } else {
            setMissing(missingForCurrentStep(client.player));
            stage = Stage.WAITING_FOR_RESOURCES;
            resourceWaitTicks = 0;
            status = "Пауза: не хватает " + describeMissing() + ". Задача сохранена.";
            notify(client.player, status + " Автопоиск контейнеров повторится.");
        }
    }

    private List<BlockPos> findNearbyContainers(MinecraftClient client, int radius) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos center = client.player.getBlockPos();
        int r = Math.max(1, Math.min(5, radius));
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    BlockPos pos = center.add(dx, dy, dz);
                    if (client.player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 25.0) continue;
                    var block = client.world.getBlockState(pos).getBlock();
                    if (!(block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock)) continue;
                    if (client.world.getBlockEntity(pos) instanceof Inventory) found.add(pos.toImmutable());
                }
            }
        }
        found.sort(Comparator.comparingDouble(pos -> client.player.squaredDistanceTo(Vec3d.ofCenter(pos))));
        return found;
    }

    private void prepareBatch(MinecraftClient client, CraftingScreenHandler handler) {
        if (stepIndex >= plan.size()) {
            complete(client);
            return;
        }
        if (!gridIsEmpty(handler) || !handler.getCursorStack().isEmpty()) {
            fail(client, "Сетка верстака или курсор не пусты. Остановка для сохранности предметов.");
            return;
        }

        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        Map<String, Long> perCraft = requirementsPerCraft(recipe);
        long batch = Math.min(remainingInStep, MAX_BATCH_CRAFTS);

        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            Slot target = handler.getSlot(currentGridStart + ingredient.gridPosition());
            int perSlot = Math.max(1, ingredient.stack().getCount());
            batch = Math.min(batch, target.getMaxItemCount(ingredient.stack()) / perSlot);
        }

        for (Map.Entry<String, Long> requirement : perCraft.entrySet()) {
            long available = countInPlayerInventory(client.player,
                    stackForRequirement(recipe, requirement.getKey()));
            batch = Math.min(batch, available / requirement.getValue());
        }

        if (batch < 1) {
            setMissing(missingForCurrentStep(client.player));
            beginChestSearch(client);
            return;
        }

        currentBatchCrafts = batch;
        completedBatchCrafts = 0;
        cleanupQueued = false;

        Map<Integer, Integer> simulatedCounts = new LinkedHashMap<>();
        Map<Integer, List<Portion>> transfers = new LinkedHashMap<>();
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot source = handler.getSlot(slotId);
            if (source.inventory == client.player.getInventory()
                    && source.getIndex() >= 0 && source.getIndex() < 36) {
                simulatedCounts.put(slotId, source.getStack().getCount());
            }
        }

        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            long needed = (long) ingredient.stack().getCount() * batch;
            int targetSlot = currentGridStart + ingredient.gridPosition();

            for (int sourceSlot = 10; sourceSlot <= 45 && needed > 0; sourceSlot++) {
                Slot source = handler.getSlot(sourceSlot);
                if (source.inventory != client.player.getInventory()) continue;
                ItemStack stack = source.getStack();
                int simulated = simulatedCounts.getOrDefault(sourceSlot, 0);
                if (simulated <= 0 || stack.isEmpty() || !RecipeStore.matches(stack, ingredient.stack())) continue;

                int take = (int) Math.min(simulated, needed);
                transfers.computeIfAbsent(sourceSlot, ignored -> new ArrayList<>())
                        .add(new Portion(targetSlot, take));
                simulatedCounts.put(sourceSlot, simulated - take);
                needed -= take;
            }

            if (needed > 0) {
                actions.clear();
                setMissing(missingForCurrentStep(client.player));
                beginChestSearch(client);
                return;
            }
        }

        for (Map.Entry<Integer, List<Portion>> transfer : transfers.entrySet()) {
            int sourceSlot = transfer.getKey();
            int cursorCount = handler.getSlot(sourceSlot).getStack().getCount();
            actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));

            for (Portion portion : transfer.getValue()) {
                if (portion.count() == cursorCount) {
                    actions.addLast(new ClickAction(portion.targetSlot(), 0, SlotActionType.PICKUP, false));
                    cursorCount = 0;
                } else {
                    for (int i = 0; i < portion.count(); i++) {
                        actions.addLast(new ClickAction(portion.targetSlot(), 1, SlotActionType.PICKUP, false));
                    }
                    cursorCount -= portion.count();
                }
            }

            if (cursorCount > 0) {
                actions.addLast(new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true));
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
        if (!result.isEmpty() && RecipeStore.matches(result, recipe.output())) {
            inventoryCountBefore = countInPlayerInventory(handler, recipe.output(), client.player);
            lastObservedOutputCount = inventoryCountBefore;
            stableTicks = 0;
            timeout = 100;
            click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
            stage = Stage.WAIT_BATCH_DONE;
            status = "Крафчу партию " + currentBatchCrafts + " через Shift+ЛКМ";
            return;
        }
        if (--timeout <= 0) fail(client, "Сервер не показал ожидаемый результат. Проверь сохранённый рецепт.");
    }

    private void waitForBatchDone(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output(), client.player);
        ItemStack remainingOutput = handler.getSlot(currentResultSlot).getStack();

        if (now > inventoryCountBefore) {
            if (now == lastObservedOutputCount) stableTicks++;
            else stableTicks = 0;
            lastObservedOutputCount = now;

            if (remainingOutput.isEmpty()) {
                finishProducedBatch(client, handler, now - inventoryCountBefore, recipe);
                return;
            }

            if (stableTicks >= 4) {
                if (hasInventorySpace(client.player, remainingOutput)) {
                    click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
                    stableTicks = 0;
                    lastObservedOutputCount = now;
                    timeout = 100;
                    status = "Забираю следующую часть результата.";
                } else {
                    stage = Stage.WAITING_FOR_OUTPUT_SPACE;
                    status = "Инвентарь заполнен — освободи место, результат ждёт в верстаке.";
                }
                return;
            }
        }

        if (--timeout <= 0) {
            if (remainingOutput.isEmpty() || !RecipeStore.matches(remainingOutput, recipe.output())) {
                fail(client, "Результат не появился в инвентаре после крафта. Проверь сервер.");
                return;
            }
            inventoryCountBefore = countInPlayerInventory(handler, recipe.output(), client.player);
            click(client, handler, currentResultSlot, 0, SlotActionType.PICKUP);
            timeout = 60;
            stage = Stage.WAIT_FALLBACK_OUTPUT;
            status = "Shift+ЛКМ не сработал — забираю результат обычным кликом.";
        }
    }

    private void waitForFallbackOutput(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack cursor = handler.getCursorStack();
        if (!cursor.isEmpty() && RecipeStore.matches(cursor, recipe.output())) {
            int destination = findOutputInventorySlot(handler, cursor, client);
            if (destination >= 0) {
                click(client, handler, destination, 0, SlotActionType.PICKUP);
                timeout = 80;
                stage = Stage.WAIT_FALLBACK_STORE;
            } else {
                stage = Stage.WAITING_FOR_OUTPUT_SPACE;
            }
            return;
        }
        if (--timeout <= 0) fail(client, "Не удалось забрать предмет из выходного слота.");
    }

    private void waitForFallbackStore(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output(), client.player);
        if (handler.getCursorStack().isEmpty() && now > inventoryCountBefore) {
            finishProducedBatch(client, handler, now - inventoryCountBefore, recipe);
            return;
        }
        if (--timeout <= 0) {
            stage = Stage.WAITING_FOR_OUTPUT_SPACE;
            status = "Освободи место в инвентаре — результат ждёт перемещения.";
        }
    }

    private void finishProducedBatch(MinecraftClient client, CraftingScreenHandler handler,
                                     long producedItems, RecipeDefinition recipe) {
        long outputPerCraft = Math.max(1, recipe.output().getCount());
        if (producedItems <= 0 || producedItems % outputPerCraft != 0) {
            fail(client, "Количество результата не совпало с записанным рецептом. Проверь предметы.");
            return;
        }

        completedBatchCrafts = producedItems / outputPerCraft;
        if (completedBatchCrafts > currentBatchCrafts) {
            fail(client, "Сервер выдал больше предметов, чем было запланировано. Остановка для безопасности.");
            return;
        }
        queueGridCleanup(handler);
        timeout = 100;
        stage = Stage.CLEANUP;
        status = "Получено " + producedItems + " предметов. Возвращаю остатки ингредиентов.";
    }

    private void tickWaitingForOutputSpace(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack cursor = handler.getCursorStack();

        if (!cursor.isEmpty() && RecipeStore.matches(cursor, recipe.output())) {
            int destination = findOutputInventorySlot(handler, cursor, client);
            if (destination >= 0) {
                click(client, handler, destination, 0, SlotActionType.PICKUP);
                timeout = 80;
                stage = Stage.WAIT_FALLBACK_STORE;
                status = "Перемещаю результат в освободившийся слот.";
            } else {
                status = "Инвентарь заполнен — освободи слот для результата.";
            }
            return;
        }

        ItemStack output = handler.getSlot(currentResultSlot).getStack();
        if (output.isEmpty()) {
            fail(client, "Слот результата пуст. Проверь инвентарь и сервер.");
            return;
        }
        if (hasInventorySpace(client.player, output)) {
            lastObservedOutputCount = countInPlayerInventory(handler, output, client.player);
            stableTicks = 0;
            timeout = 100;
            click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
            stage = Stage.WAIT_BATCH_DONE;
            status = "Свободное место появилось. Продолжаю забирать результат.";
        } else {
            status = "Инвентарь заполнен — освободи место для результата.";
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
            fail(client, "На курсоре остался предмет. Остановил автоматизацию для безопасности.");
            return;
        }

        if (!gridIsEmpty(handler)) {
            if (!cleanupQueued) {
                queueGridCleanup(handler);
                timeout = 100;
                return;
            }
            if (--timeout <= 0) {
                cleanupQueued = false;
                timeout = 100;
                status = "Не хватает места для возврата ингредиентов. Освободи инвентарь.";
            }
            return;
        }

        cleanupQueued = false;
        if (completedBatchCrafts <= 0) {
            fail(client, "Партия не создала предметов. Проверь рецепт и ограничения сервера.");
            return;
        }

        remainingInStep -= completedBatchCrafts;
        if (remainingInStep <= 0) {
            stepIndex++;
            if (stepIndex >= plan.size()) {
                complete(client);
                return;
            }
            remainingInStep = plan.get(stepIndex).crafts();
        }

        status = "Партия завершена. Осталось крафтов на шаге: " + remainingInStep;
        stage = Stage.PLACE_INPUTS;
    }

    private void tickWaitingForResources(MinecraftClient client) {
        if (canCraftOneCurrentStep(client.player)) {
            resourceWaitTicks = 0;
            stage = Stage.WAITING_FOR_TABLE;
            status = "Ресурсы появились. Открой верстак — продолжаю автоматически.";
            notify(client.player, status);
            return;
        }

        if (++resourceWaitTicks >= 100) {
            resourceWaitTicks = 0;
            setMissing(missingForCurrentStep(client.player));
            beginChestSearch(client);
        }
    }

    private void finishChestSearch(MinecraftClient client) {
        if (client.player == null) return;
        if (canCraftOneCurrentStep(client.player)) {
            missing.clear();
            stage = Stage.WAITING_FOR_TABLE;
            status = "Ресурсы найдены. Открой верстак — продолжаю.";
            notify(client.player, status);
        } else {
            setMissing(missingForCurrentStep(client.player));
            stage = Stage.WAITING_FOR_RESOURCES;
            resourceWaitTicks = 0;
            status = "Пауза: не хватает " + describeMissing() + ". Задача сохранена.";
            notify(client.player, status + " Автопоиск контейнеров повторится.");
        }
    }

    private List<BlockPos> findNearbyContainers(MinecraftClient client, int radius) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos center = client.player.getBlockPos();
        int r = Math.max(1, Math.min(5, radius));
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    BlockPos pos = center.add(dx, dy, dz);
                    if (client.player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 25.0) continue;
                    var block = client.world.getBlockState(pos).getBlock();
                    if (!(block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock)) continue;
                    if (client.world.getBlockEntity(pos) instanceof Inventory) found.add(pos.toImmutable());
                }
            }
        }
        found.sort(Comparator.comparingDouble(pos -> client.player.squaredDistanceTo(Vec3d.ofCenter(pos))));
        return found;
    }

    private boolean canCraftOneCurrentStep(PlayerEntity player) {
        if (stepIndex >= plan.size()) return true;
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        for (Map.Entry<String, Long> entry : requirementsPerCraft(recipe).entrySet()) {
            if (countInPlayerInventory(player, stackForRequirement(recipe, entry.getKey())) < entry.getValue()) {
                return false;
            }
        }
        return true;
    }

    private List<CraftPlanner.MissingResource> missingForCurrentStep(PlayerEntity player) {
        List<CraftPlanner.MissingResource> result = new ArrayList<>();
        if (stepIndex >= plan.size()) return result;
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        for (Map.Entry<String, Long> entry : requirementsPerCraft(recipe).entrySet()) {
            ItemStack template = stackForRequirement(recipe, entry.getKey());
            long available = countInPlayerInventory(player, template);
            if (available < entry.getValue()) {
                result.add(new CraftPlanner.MissingResource(template, entry.getValue() - available));
            }
        }
        return result;
    }

    private static Map<String, Long> requirementsPerCraft(RecipeDefinition recipe) {
        Map<String, Long> required = new LinkedHashMap<>();
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            required.merge(RecipeStore.matchKey(ingredient.stack()), (long) ingredient.stack().getCount(), Long::sum);
        }
        return required;
    }

    private static ItemStack stackForRequirement(RecipeDefinition recipe, String key) {
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            if (RecipeStore.matchKey(ingredient.stack()).equals(key)) return ingredient.stack();
        }
        return ItemStack.EMPTY;
    }

    private long countInPlayerInventory(PlayerEntity player, ItemStack template) {
        long count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getStack(i);
            if (RecipeStore.matches(stack, template)) count += stack.getCount();
        }
        return count;
    }

    private long countInPlayerInventory(ScreenHandler handler, ItemStack template, PlayerEntity player) {
        long count = 0;
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.getSlot(i);
            if (slot.inventory != player.getInventory()) continue;
            ItemStack stack = slot.getStack();
            if (RecipeStore.matches(stack, template)) count += stack.getCount();
        }
        return count;
    }

    private boolean hasInventorySpace(PlayerEntity player, ItemStack stack) {
        for (int i = 0; i < 36; i++) {
            ItemStack existing = player.getInventory().getStack(i);
            if (existing.isEmpty()) return true;
            if (RecipeStore.matches(existing, stack) && existing.getCount() < existing.getMaxCount()) return true;
        }
        return false;
    }

    private int findOutputInventorySlot(CraftingScreenHandler handler, ItemStack output, MinecraftClient client) {
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot slot = handler.getSlot(slotId);
            if (slot.inventory != client.player.getInventory() || !slot.canInsert(output)) continue;
            ItemStack existing = slot.getStack();
            if (!existing.isEmpty() && RecipeStore.matches(existing, output)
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

    private MissingRequirement findMissing(ItemStack stack) {
        return missing.get(RecipeStore.matchKey(stack));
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
                .reduce((a, b) -> a + ", " + b).orElse("неизвестные ресурсы");
    }

    private boolean gridIsEmpty(CraftingScreenHandler handler) {
        for (int i = 0; i < currentGridSize; i++) {
            if (!handler.getSlot(currentGridStart + i).getStack().isEmpty()) return false;
        }
        return true;
    }

    private void complete(MinecraftClient client) {
        stopInternal("Готово", false);
        if (client.player != null) notify(client.player, "Готово! Цепочка крафтов полностью завершена.");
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
        stableTicks = 0;
        resourceWaitTicks = 0;
        lastSourceSlot = -1;
        cleanupQueued = false;
        chestCandidates.clear();
        missing.clear();
        status = newStatus;
        if (clearPlan) {
            plan = List.of();
            targetOutput = ItemStack.EMPTY;
            stepIndex = 0;
            remainingInStep = 0;
        }
    }

    private static void notify(PlayerEntity player, String message) {
        player.sendMessage(Text.literal("[Craft Assistant] " + message), false);
    }

    private record ClickAction(int slot, int button, SlotActionType type, boolean sourceSlot) { }
    private record Portion(int targetSlot, int count) { }

    private static final class MissingRequirement {
        private final ItemStack stack;
        private long remaining;
        private MissingRequirement(ItemStack stack, long remaining) {
            this.stack = stack.copy();
            this.remaining = remaining;
        }
    }
}
