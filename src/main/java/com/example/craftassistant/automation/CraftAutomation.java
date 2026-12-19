package com.example.craftassistant.automation;

import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.storage.StorageConfig;
import com.example.craftassistant.storage.WarehouseWalk;
import com.example.craftassistant.storage.InventorySync;
import com.example.craftassistant.storage.StorageAssistant;
import com.example.craftassistant.data.RecipeStore;
import com.example.craftassistant.data.ResourceSource;
import com.example.craftassistant.data.RecipeBookBridge;
import com.example.craftassistant.data.SavedRecipeGrid;
import com.example.craftassistant.diagnostics.DiagnosticTrace;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CraftingTableBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.BlockEntity;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PickaxeItem;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.recipe.Recipe;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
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
import java.util.Optional;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * Client-side automation through ordinary inventory clicks. The plan survives
 * missing materials and pauses until inventory or nearby containers are replenished.
 */
public final class CraftAutomation {
    private enum Stage {
        IDLE, WAITING_FOR_TABLE, PLACE_INPUTS, WAIT_RECIPE_BOOK_FILL, WAIT_RECIPE_BOOK_CLEAR, WAIT_GRID_CONFIRM, WAIT_RESULT, WAIT_BATCH_DONE,
        WAIT_FALLBACK_OUTPUT, WAIT_FALLBACK_STORE, CLEANUP, RECOVER_MANUAL_GRID,
        SCAN_CHESTS, WAIT_CHEST_OPEN, LOOT_CHEST, WAIT_CHEST_TRANSFER, PICKAXE_RETRY,
        CLOSE_CHEST, WAIT_CHEST_CLOSE, WAITING_FOR_RESOURCES, WAITING_FOR_RESCAN, WAITING_FOR_OUTPUT_SPACE, WAITING_FOR_INVENTORY_SPACE
    }

    private static final int MAX_BATCH_CRAFTS = 64;
    private static final int SERVER_RESPONSE_TIMEOUT_TICKS = 50;
    private static final int RECIPE_BOOK_FILL_TIMEOUT_TICKS = 35;
    private static final int RECIPE_BOOK_RESULT_TIMEOUT_TICKS = 50;
    private static final int SAVED_GRID_CONFIRM_TIMEOUT_TICKS = 40;
    private static final int CONTAINER_RESPONSE_TIMEOUT_TICKS = 200;
    private static final int MAX_RESULT_WAIT_RETRIES = 8;
    private static final int POST_CRAFT_RESCAN_DELAY_TICKS = 8;
    private static final double RESOURCE_PRELOAD_RATIO = 1.0;

    private final RecipeStore store;
    private final DiagnosticTrace diagnosticTrace = new DiagnosticTrace(64);
    private final Deque<ClickAction> actions = new ArrayDeque<>();
    private final Map<Integer, ItemStack> expectedManualSlots = new LinkedHashMap<>();
    private ItemStack expectedManualCursor = ItemStack.EMPTY;
    private ScreenHandler manualHandler;
    private int gridStableTicks;
    private int manualMismatchTicks;
    private int manualRecoveryAttempts;
    private int replayCount, pacingTicks;
    private final ResultWindow receipts = new ResultWindow();
    private RecipeDefinition previousGrid;
    private CraftingScreenHandler previousTable;
    private int lateReturns;
    private boolean recountAfterClear;
    private ScreenHandler repairTable;
    private Map<Integer,ItemStack> beforeClick = Map.of();
    private ItemStack beforeCursor = ItemStack.EMPTY;
    private int clearStableTicks;
    private CraftingScreenHandler clearedTable;
    private static final int MANUAL_SETTLE_TICKS = 5;
    private static final int MAX_MANUAL_RECOVERIES = 8;
    private final Map<String, MissingRequirement> missing = new LinkedHashMap<>();
    private final List<BlockPos> chestCandidates = new ArrayList<>();

    private List<CraftPlanner.PlanStep> plan = List.of();
    private RecipeDefinition selectedTargetRecipe;
    private boolean collectingIntermediateOutputs;
    private java.util.Set<String> currentInputs=java.util.Set.of();
    private final java.util.Set<String> pickaxeReceived=new java.util.HashSet<>();
    private int stepIndex;
    private int requestedAmount = 1;
    private CraftOrder order;
    private final GridRetries gridRetries=new GridRetries();
    private boolean checkAfterChest;
    private BlockPos productiveChest;
    private final SupplyHistory<BlockPos> supplyHistory=new SupplyHistory<>();
    private long beforeChestSync;
    private int chestSyncWait;
    private final SupplyPoll supplyPoll = new SupplyPoll();
    private int waitCheckTicks;
    private boolean selectingPickaxe;
    private BlockPos lastTableAttempt;
    private Stage lastObservedStage;
    private int lastQueueSize, lastChestSlot, lastChestIndex, idleTicks, taskTicks;
    private final Map<String,Integer> dragFallbackBatches = new LinkedHashMap<>();
    private final java.util.Set<String> dragProbed = new java.util.HashSet<>();
    private ChestPortion chestPortion;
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
    private int resultWaitRetries;
    private int resultWaitTicks;
    private int actionCooldownTicks;
    private int autoEffectiveBurstSize = 2;
    private int autoEffectiveDelayTicks;
    private int recipeBookWaitTicks;
    private boolean recipeBookDisabledForStep;
    private boolean currentBatchUsesRecipeBook;
    private Recipe<?> pendingRecipeBookRecipe;
    private int chestIndex;
    private int chestSlot;
    private int chestSweepsWithoutProgress;
    private long chestSweepMovedTotal;
    private long lastObservedResourceInventoryCount;
    private int tableOpenCooldown;
    private int emptyTableRetries;
    private boolean reopenAfterClear;
    private BlockPos lastChestSearchCenter;
    private ItemStack pendingChestStack = ItemStack.EMPTY;
    private ResourceSource activeResourceSource = ResourceSource.CONTAINERS;
    private ScreenHandler verifiedPickaxeHandler;
    private int pickaxeTransferSettleTicks;
    private int pickaxeFailures;
    private int pickaxeSlotRetries;
    private boolean pickaxeRetryPending;
    private int pickaxeMenuSettleTicks;
    private long nativePossibleBatch;
    private final java.util.Set<String> limitedNativeRecipes = new java.util.HashSet<>();
    private static final int PICKAXE_MAX_RETRIES = 6;
    private static final int PICKAXE_RETRY_COOLDOWN = 8;
    private static final int PICKAXE_TRANSFER_TIMEOUT = 20;

    private Stage stage = Stage.IDLE;
    private String status = "Ожидание";
    private String lastError = "";
    private ItemStack targetOutput = ItemStack.EMPTY;
    private boolean active;
    private boolean cleanupQueued;
    private boolean placeOnly;
    private boolean quickInventoryOnly;
    private RecipeDefinition drainingIntermediate;
    private boolean refillingIntermediate;
    private final java.util.Set<String> dragDisabledRecipes = new java.util.HashSet<>();
    private ClickAction lastManualAction;
    private int recoveryBatchLimit = MAX_BATCH_CRAFTS;
    private final java.util.Set<String> exhaustedRefills = new java.util.HashSet<>();
    private int clearAttempts;
    private int clearSlot = -1;
    private int clearWait;
    private ItemStack clearPrevious = ItemStack.EMPTY;
    private long lastCollectionAttemptCount;
    private final InventoryResumeGate inventoryResumeGate = new InventoryResumeGate(40);
    private final InventoryResumeGate outputResumeGate = new InventoryResumeGate(40);
    private boolean outputPauseInitialized;
    private long outputPauseProduced;
    private int pendingChestCapacity;
    private int resourceOpenDelay;
    private static final int PICKAXE_AFTER_CLOSE_TICKS = 4;
    private boolean fastLocalGridFillActions;
    private boolean hasCompletedBatchInTask;
    private boolean containerPassInProgress;
    private boolean containerPassCompleted;
    private boolean containerPassReachedTarget;
    private int containerPassContainersVisited;

    public CraftAutomation(RecipeStore store) { this.store = store; }

    public boolean isActive() { return active; }
    public boolean isWaitingForResources() {
        return active && (stage == Stage.WAITING_FOR_RESOURCES || stage == Stage.WAITING_FOR_RESCAN || stage == Stage.WAITING_FOR_INVENTORY_SPACE);
    }

    public void resourceSourceChanged(MinecraftClient client) {
        if (!active) return;
        if (!isWaitingForResources()) { stop(client); return; }
        if (stage == Stage.WAITING_FOR_INVENTORY_SPACE) return;
        supplyPoll.reset();
        supplyHistory.clear();
        pickaxeFailures = 0;
        chestSweepsWithoutProgress = 0;
        containerPassInProgress = false;
        stage = Stage.WAITING_FOR_RESCAN;
        timeout = POST_CRAFT_RESCAN_DELAY_TICKS;
        status = "Источник ресурсов изменён. Продолжаю сохранённую задачу.";
        if (client.player != null) notify(client.player, status);
    }
    public String status() { return status; }
    public boolean waitingForSpace(){return stage==Stage.WAITING_FOR_OUTPUT_SPACE||stage==Stage.WAITING_FOR_INVENTORY_SPACE;}
    public String lastError() { return lastError; }

    public void arm(MinecraftClient client, RecipeDefinition targetRecipe, int amount) {
        if(com.example.craftassistant.CraftAssistantClient.FARM.hasJob())return;
        if (client.player == null || targetRecipe == null) return;
        stopInternal("Остановлено", true);

        requestedAmount = Math.max(1, Math.min(1_000_000, amount));
        selectedTargetRecipe = targetRecipe;
        targetOutput = targetRecipe.output();
        order=new CraftOrder(requestedAmount,countInPlayerInventory(client.player,targetOutput));
        lastError = "";
        autoEffectiveBurstSize = Math.min(2, store.getClickBurstSize());
        autoEffectiveDelayTicks = 0;
        resultWaitTicks = 0;
        actionCooldownTicks = 0;
        chestSweepsWithoutProgress = 0;
        chestSweepMovedTotal = 0;
        hasCompletedBatchInTask = false;
        containerPassInProgress = false;
        containerPassCompleted = false;
        containerPassReachedTarget = false;
        containerPassContainersVisited = 0;
        lastObservedResourceInventoryCount = 0;

        try {
            CraftPlanner.Plan created = buildPlan(client, targetRecipe);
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
            loadLog("CRAFT_START recipe="+targetRecipe.label()+" target="+requestedAmount+" steps="+plan.size()
                    +" crafts="+created.scheduledCrafts()+" source="+store.getResourceSource()+" chests="+boundChests(client));
            status = "План готов: " + created.scheduledCrafts() + " крафтов";

            // Spend the player's existing inventory first. Nearby containers
            // are searched only after no complete craft can be made from what
            // is already in the inventory.
            setMissing(missingForCurrentStep(client.player));
            if (canCraftOneCurrentStep(client.player)) {
                collectingIntermediateOutputs = false;
                stage = Stage.WAITING_FOR_TABLE;
                status = "Сначала использую ресурсы из инвентаря. Сундуки проверю, когда они закончатся.";
                notify(client.player, status);
                client.setScreen(null);
            } else {
                List<CraftPlanner.MissingResource> intermediates =
                        missingIntermediateOutputs(client.player);
                collectingIntermediateOutputs = !intermediates.isEmpty();
                if (collectingIntermediateOutputs) {
                    beginChestSearch(client);
                } else if (!allResourcesFound()) {
                    beginChestSearch(client);
                } else {
                    containerPassCompleted = true;
                    containerPassReachedTarget = true;
                    stage = Stage.WAITING_FOR_RESOURCES;
                    status = "100% потребности уже есть, но полного рецепта пока не хватает. Жду пополнения.";
                    notify(client.player, status);
                }
            }
        } catch (CraftPlanner.PlanningException exception) {
            failBeforeStart(client, exception.getMessage());
        }
    }

    /**
     * Independent saved-recipe grid placement. This intentionally skips the
     * multi-step planner: it places exactly the selected recipe from the
     * player's inventory/nearby containers and leaves the result in the output
     * slot for the player to take manually.
     */
    public void armPlacement(MinecraftClient client, RecipeDefinition recipe) {
        if(com.example.craftassistant.CraftAssistantClient.FARM.hasJob())return;
        if (client.player == null || recipe == null || recipe.output().isEmpty()) return;
        stopInternal("Подготовка сохранённого рецепта", true);

        // Match vanilla recipe-book behaviour: fill the maximum number of
        // repetitions that can fit in the 3x3 grid and current inventory.
        requestedAmount = MAX_BATCH_CRAFTS;
        selectedTargetRecipe = recipe;
        targetOutput = recipe.output();
        plan = List.of(new CraftPlanner.PlanStep(recipe, MAX_BATCH_CRAFTS));
        stepIndex = 0;
        remainingInStep = MAX_BATCH_CRAFTS;
        active = true;
        placeOnly = true;
        fastLocalGridFillActions = false;
        lastError = "";
        autoEffectiveBurstSize = Math.min(2, store.getClickBurstSize());
        autoEffectiveDelayTicks = 0;
        resultWaitTicks = 0;
        actionCooldownTicks = 0;
        chestSweepsWithoutProgress = 0;
        chestSweepMovedTotal = 0;
        lastObservedResourceInventoryCount = 0;

        setMissing(missingForCurrentStep(client.player));
        if (canCraftOneCurrentStep(client.player)) {
            stage = Stage.WAITING_FOR_TABLE;
            status = "Книга рецептов: заполняю 3×3 максимально возможным количеством из инвентаря.";
            notify(client.player, status);
            if (!(client.currentScreen instanceof CraftingScreen)) client.setScreen(null);
        } else {
            active = false;
            placeOnly = false;
            stage = Stage.IDLE;
            status = "Недостаточно ингредиентов в инвентаре даже для одного экземпляра рецепта.";
            notify(client.player, status);
        }
    }

    public void armQuickCraft(MinecraftClient client, RecipeDefinition recipe) {armQuickCraft(client,recipe,Long.MAX_VALUE);}
    public void armQuickCraft(MinecraftClient client, RecipeDefinition recipe,long maximumCrafts) {
        if(com.example.craftassistant.CraftAssistantClient.FARM.hasJob())return;
        if (client.player == null || recipe == null || recipe.output().isEmpty()) return;
        stopInternal("Подготовка быстрого крафта", true);
        long crafts = Math.min(maximumCrafts,CraftPlanner.directCrafts(recipe, inventoryCounts(client.player)));
        if (crafts < 1) {
            notify(client.player, "Быстрый крафт N: недостаточно ингредиентов в инвентаре.");
            return;
        }
        quickInventoryOnly = true;
        selectedTargetRecipe = recipe;
        targetOutput = recipe.output();
        plan = List.of(new CraftPlanner.PlanStep(recipe, crafts));
        stepIndex = 0;
        remainingInStep = crafts;
        active = true;
        lastError = "";
        stage = Stage.WAITING_FOR_TABLE;
        status = "Быстрый крафт N: до " + crafts + " крафтов из инвентаря.";
        notify(client.player, status);
        if (!(client.currentScreen instanceof CraftingScreen)) client.setScreen(null);
    }

    private CraftPlanner.Plan buildPlan(MinecraftClient client, RecipeDefinition selectedRecipe)
            throws CraftPlanner.PlanningException {
        return CraftPlanner.createInventoryFirst(store.all(), inventoryCounts(client.player), selectedRecipe, requestedAmount);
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
        actions.clear();
        chestPortion=null;
        var player=client.player;
        if(player==null){stopInternal("Нет подключения к миру",true);return;}
        var handler=player.currentScreenHandler;
        boolean owned=handler instanceof CraftingScreenHandler
                || (isChestStage() && client.world!=null && isVerifiedResourceHandler(client));
        boolean cursorReturned = true;
        if (handler!=null && !handler.getCursorStack().isEmpty()) {
            cursorReturned = owned && client.interactionManager!=null &&
                    tryReturnCursorToInventory(client, handler, lastSourceSlot);
            if (!cursorReturned) {
                writeDiagnostic(client, "CA-CURSOR-STOP",
                        "Остановка запрошена, но в инвентаре не найдено свободного места для предмета на курсоре.");
            }
        }

        if (owned && handler!=null && isContainerHandler(handler)
                && handler.getCursorStack().isEmpty())player.closeHandledScreen();
        stopInternal("Остановлено пользователем", true);
        if (client.player != null) {
            notify(client.player, cursorReturned
                    ? "Автоматизация остановлена. Предметы с курсора возвращены в инвентарь."
                    : "Автоматизация остановлена. На курсоре остался предмет, убери его в инвентарь.");
        }
    }

    private void observeProgress(MinecraftClient client) {
        if(client.player==null || client.player.currentScreenHandler==null)return;
        taskTicks++;
        if (stage!=lastObservedStage || lastQueueSize!=actions.size()
                || lastChestSlot!=chestSlot || lastChestIndex!=chestIndex) {
            lastObservedStage=stage;
            lastQueueSize=actions.size();
            lastChestSlot=chestSlot;
            lastChestIndex=chestIndex;
            idleTicks=0;
        }
        if (++idleTicks==100 || idleTicks%600==0) {
            loadLog("CRAFT_WAIT stage="+stage+" idleTicks="+idleTicks+" taskTicks="+taskTicks
                    +" recipe="+(stepIndex<plan.size()?plan.get(stepIndex).recipe().label():"-")
                    +" free="+(36-occupiedInventorySlots(client.player))+" source="+activeResourceSource
                    +" chests="+boundChests(client)+" pos="+client.player.getBlockPos()+" queued="+actions.size()
                    +" menu="+client.player.currentScreenHandler.getClass().getSimpleName()
                    +" cursor="+client.player.currentScreenHandler.getCursorStack()+" need="+describeMissing()
                    +" status="+status);
            if(idleTicks==100 && (stage==Stage.WAITING_FOR_TABLE || stage==Stage.WAITING_FOR_INVENTORY_SPACE))
                notify(client.player,status);
        }
    }

    public void tick(MinecraftClient client) {
        if (!active) return;
        diagnosticTrace.record(stage + ":" + stepIndex + ":" + chestIndex,
                "stage=" + stage + " step=" + (stepIndex + 1) + " container=" + chestIndex
                        + " remaining=" + remainingInStep + " batch=" + currentBatchCrafts
                        + " queued=" + actions.size() + " timeout=" + timeout);
        if (client.player == null || client.world == null || client.interactionManager == null) {
            stopInternal("Нет подключения к миру", true);
            return;
        }

        observeProgress(client);

        // The multiplayer pause screen does not stop world ticks. Dismiss
        // only that screen, not chat, settings, or unfamiliar server menus.
        if (client.currentScreen instanceof net.minecraft.client.gui.screen.GameMenuScreen
                && !client.isInSingleplayer()) client.setScreen(null);

        if(walkingTo!=null){advanceWalk(client);return;}
        if(chestPortion!=null){
            if(!isVerifiedResourceHandler(client)||!chestPortion.valid(client.player.currentScreenHandler)){
                chestPortion=null;
                loadLog("LOAD_CORRECTION slot="+chestSlot);
                // The normal cursor guard runs before the live transfer is recounted.
                timeout=5;
                return;
            }
            if(chestPortion.tick(client,currentActionDelayTicks(),store.getClickBurstSize())){
                chestPortion=null;
                pickaxeTransferSettleTicks=3;
            }
            return;
        }

        if (manualHandler != null && !verifyManualClickState(client.player.currentScreenHandler)) {
            if (acceptDragRemainder(client)) return;
            // A delayed server correction can arrive several ticks after our click.
            // Never send another queued click until the observed state agrees.
            if (++manualMismatchTicks >= MANUAL_SETTLE_TICKS) {
                if (retryRejectedClick(client)) return;
                recoverManualGrid(client, "CA-GRID-DESYNC: " + describeManualMismatch(client.player.currentScreenHandler));
            }
            return;
        }
        manualMismatchTicks = 0;
        if (stage == Stage.RECOVER_MANUAL_GRID) {
            tickManualRecovery(client);
            return;
        }

        // The player may close the crafting GUI to unload into a chest.
        // Keep the pause and do not touch the user's unloading menu or cursor.
        if (stage == Stage.WAITING_FOR_OUTPUT_SPACE
                && !(client.currentScreen instanceof CraftingScreen
                    && client.player.currentScreenHandler instanceof CraftingScreenHandler)) {
            outputPauseInitialized = false;
            stage = Stage.WAITING_FOR_INVENTORY_SPACE;
            status = "Разгрузи инвентарь. После закрытия меню подожду 2 секунды.";
        }
        if (stage == Stage.WAITING_FOR_INVENTORY_SPACE) {
            tickInventorySpace(client);
            return;
        }

        // Do not reclaim the cursor while a planned click sequence still has
        // pending destinations. The cursor is temporarily used to move stacks.
        if (actions.isEmpty() && client.player.currentScreenHandler != null
                && !client.player.currentScreenHandler.getCursorStack().isEmpty()
                && (client.player.currentScreenHandler instanceof CraftingScreenHandler
                    || (isChestStage() && isVerifiedResourceHandler(client))
                    || (client.currentScreen==null && client.player.currentScreenHandler==client.player.playerScreenHandler))
                && stage != Stage.WAIT_FALLBACK_OUTPUT
                && stage != Stage.WAIT_FALLBACK_STORE
                && stage != Stage.WAITING_FOR_OUTPUT_SPACE) {
            if (tryReturnCursorToInventory(client, client.player.currentScreenHandler, lastSourceSlot)) {
                status = "Автоматически возвращаю предмет с курсора в инвентарь.";
            } else {
                status = "Пауза: нет места для предмета с курсора. Освободи слот инвентаря.";
            }
            return;
        }

        // Manual mode uses the configured interval/burst. Auto mode begins
        // conservatively and increases the burst only after confirmed results.
        if (actionCooldownTicks > 0) {
            actionCooldownTicks--;
            if (actionCooldownTicks > 0) return;
        }
        if (!actions.isEmpty()) {
            if (!(client.currentScreen instanceof CraftingScreen)
                    || !(client.player.currentScreenHandler instanceof CraftingScreenHandler)) {
                actions.clear();
                fastLocalGridFillActions = false;
                if (client.player.currentScreenHandler != null
                        && !client.player.currentScreenHandler.getCursorStack().isEmpty()) {
                    tryReturnCursorToInventory(client, client.player.currentScreenHandler, lastSourceSlot);
                }
                stage = Stage.WAITING_FOR_TABLE;
                status = "Верстак был закрыт во время раскладки. Сохранил задачу и жду повторного открытия.";
                notify(client.player, status);
                return;
            }

            int burst = fastLocalGridFillActions
                    ? (manualRecoveryAttempts < 2 ? Math.min(2, store.getClickBurstSize()) : 1)
                    : store.isAutoSpeedEnabled()
                        ? Math.min(autoEffectiveBurstSize, store.getClickBurstSize())
                        : store.getClickBurstSize();
            if (manualHandler != null && pacingTicks > 0) burst = 1;
            int processed = 0;
            while (!actions.isEmpty() && processed < Math.max(1, burst)) {
                ClickAction action = actions.removeFirst();
                if (action.sourceSlot()) lastSourceSlot = action.slot();
                if (manualHandler != null) {
                    // Prediction replaces stacks instead of mutating the old values.
                    beforeClick = new LinkedHashMap<>(expectedManualSlots);
                    beforeCursor = expectedManualCursor;
                    lastManualAction = null;
                }
                if (manualHandler != null && !predictManualClick(action)) {
                    recoverManualGrid(client, "CA-GRID-CLICK: небезопасная операция раскладки.");
                    return;
                }
                if (manualHandler != null) lastManualAction=action;
                if (action.type() == SlotActionType.QUICK_CRAFT) {
                    ScreenHandler live = client.player.currentScreenHandler;
                    click(client,live,-999,ScreenHandler.packQuickCraftData(0,action.button()),SlotActionType.QUICK_CRAFT);
                    for (int slot : action.dragSlots())
                        click(client,live,slot,ScreenHandler.packQuickCraftData(1,action.button()),SlotActionType.QUICK_CRAFT);
                    click(client,live,-999,ScreenHandler.packQuickCraftData(2,action.button()),SlotActionType.QUICK_CRAFT);
                } else click(client, client.player.currentScreenHandler, action.slot(), action.button(), action.type());
                if (manualHandler != null && !verifyManualClickState(client.player.currentScreenHandler)) {
                    // Allow an asynchronous correction to settle before deciding whether to recover.
                    manualMismatchTicks = 1;
                    return;
                }
                processed++;
                if (manualHandler != null && expectedManualCursor.isEmpty() && !actions.isEmpty()) {
                    // Don't pick up a second stack while the previous deposit is syncing.
                    actionCooldownTicks = Math.max(Math.max(1,pacingTicks), currentActionDelayTicks());
                    return;
                }
                if (manualHandler!=null && !actions.isEmpty() && actions.peekFirst().type()==SlotActionType.QUICK_CRAFT) {
                    actionCooldownTicks=BatchPolicy.dragDelay(currentActionDelayTicks(),pacingTicks,
                            action.type()==SlotActionType.QUICK_CRAFT);
                    return;
                }
                if (action.type() == SlotActionType.QUICK_CRAFT) {
                    actionCooldownTicks=BatchPolicy.dragDelay(currentActionDelayTicks(),pacingTicks,true);
                    if(actions.isEmpty())fastLocalGridFillActions=false;
                    return;
                }
            }
            if (fastLocalGridFillActions) {
                actionCooldownTicks = Math.max(manualRecoveryAttempts < 2 ? 1 : 2, currentActionDelayTicks());
                actionCooldownTicks = Math.max(actionCooldownTicks, pacingTicks);
                if (actions.isEmpty()) fastLocalGridFillActions = false;
            } else {
                actionCooldownTicks = currentActionDelayTicks();
            }
            return;
        }

        if (stage == Stage.WAITING_FOR_RESCAN) {
            // Do not close the settings UI while the player is changing source.
            if (client.currentScreen instanceof com.example.craftassistant.ui.CraftAssistantScreen) return;
            if (client.currentScreen!=null && !(client.currentScreen instanceof CraftingScreen)) return;
            if (--timeout <= 0) {
                if (!refillingIntermediate && !rebuildPlanFromInventory(client)) return;
                if (!refillingIntermediate && canCraftOneCurrentStep(client.player)) {
                    stage = Stage.WAITING_FOR_TABLE;
                    status = "Ресурсы уже есть в инвентаре. Продолжаю крафт.";
                } else beginChestSearch(client);
            }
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
                if(client.currentScreen!=null || client.player.currentScreenHandler!=client.player.playerScreenHandler){
                    status="Закрой открытое меню, чтобы продолжить крафт.";
                    return;
                }
                if (tableOpenCooldown <= 0) {
                    if (!tryOpenNearbyCraftingTable(client)) {
                        status = "Ищу доступный верстак • радиус 16, высота ±8";
                    }
                    tableOpenCooldown = 12;
                } else {
                    tableOpenCooldown--;
                }
                return;
            }
            lastTableAttempt=null;
            if (!initialiseCraftingTable(client, handler)) return;
            reopenAfterClear=false;
            if(emptyTableRetries>0){
                loadLog("CRAFT_TABLE_OPEN sync="+handler.syncId+" attempt="+emptyTableRetries);
                if(!placeOnly && !quickInventoryOnly && !rebuildPlanFromInventory(client))return;
            }
            stage = Stage.PLACE_INPUTS;
        }

        if (!(client.currentScreen instanceof CraftingScreen)
                || !(client.player.currentScreenHandler instanceof CraftingScreenHandler handler)) {
            if (stage != Stage.WAITING_FOR_TABLE) {
                stage = Stage.WAITING_FOR_TABLE;
                status = "Верстак закрыт. План сохранён; ищу его снова.";
                notify(client.player, status);
            }
            return;
        }

        if (stage == Stage.WAITING_FOR_OUTPUT_SPACE) {
            tickWaitingForOutputSpace(client, handler);
            return;
        }

        switch (stage) {
            case PLACE_INPUTS -> prepareBatch(client, handler);
            case WAIT_RECIPE_BOOK_FILL -> waitForRecipeBookFill(client, handler);
            case WAIT_RECIPE_BOOK_CLEAR -> waitForRecipeBookClear(client, handler);
            case WAIT_GRID_CONFIRM -> waitForSavedGridConfirmation(client, handler);
            case WAIT_RESULT -> waitForRecipeResult(client, handler);
            case WAIT_BATCH_DONE -> waitForBatchDone(client, handler);
            case WAIT_FALLBACK_OUTPUT -> waitForFallbackOutput(client, handler);
            case WAIT_FALLBACK_STORE -> waitForFallbackStore(client, handler);
            case CLEANUP -> finishBatchCleanup(client, handler);
            default -> { }
        }
    }

    private int currentActionDelayTicks() {
        return store.isAutoSpeedEnabled() ? autoEffectiveDelayTicks : store.getActionDelayTicks();
    }

    private void calibrateAutoSpeed(int responseTicks) {
        if (!store.isAutoSpeedEnabled()) return;
        int maximum = store.getClickBurstSize();
        if (responseTicks <= 20) {
            autoEffectiveBurstSize = Math.min(maximum, autoEffectiveBurstSize + 1);
            autoEffectiveDelayTicks = Math.max(0, autoEffectiveDelayTicks - 1);
        } else if (responseTicks >= 80) {
            autoEffectiveBurstSize = Math.max(1, autoEffectiveBurstSize - 1);
            autoEffectiveDelayTicks = Math.min(10, autoEffectiveDelayTicks + 1);
        }
        status = "Автоскорость: " + autoEffectiveBurstSize + " кликов/тик, интервал "
                + autoEffectiveDelayTicks + " тиков. Отклик сервера: " + responseTicks + " тиков.";
    }

    private void slowAutoSpeedAfterTimeout() {
        if (!store.isAutoSpeedEnabled()) return;
        autoEffectiveBurstSize = Math.max(1, autoEffectiveBurstSize / 2);
        autoEffectiveDelayTicks = Math.min(10, autoEffectiveDelayTicks + 1);
        status = "Сервер отвечает медленно. Снижаю темп до " + autoEffectiveBurstSize
                + " кликов/тик и " + autoEffectiveDelayTicks + " тиков интервала.";
    }

    private boolean initialiseCraftingTable(MinecraftClient client, CraftingScreenHandler handler) {
        if (!handler.getCursorStack().isEmpty()) {
            if (tryReturnCursorToInventory(client, handler, lastSourceSlot)) {
                status = "Автоматически возвращаю предмет с курсора в инвентарь.";
            } else {
                status = "Пауза: нет места для предмета на курсоре. Освободи слот инвентаря.";
            }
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
            // Request one observed transfer at a time, with a bounded retry
            // and cursor fallback when the server rejects a shift-click.
            retryGridClear(client,handler);
            return false;
        }
        resetGridClearRetry();
        return true;
    }

    private void tickWaitingForResources(MinecraftClient client) {
        if (client.currentScreen instanceof com.example.craftassistant.ui.CraftAssistantScreen) return;
        // A newly reached area or newly collected item starts another full
        // preload pass first. Do not jump straight to the crafting table just
        // because the current inventory happens to contain one recipe.
        if (containerPassInProgress && client.currentScreen==null
                && client.player.currentScreenHandler==client.player.playerScreenHandler) {
            // Recover an interrupted pass from its saved index, never skip an
            // unfinished source and never interact while a user menu is open.
            stage=Stage.SCAN_CHESTS;
            status="Возобновляю прерванный поиск ресурсов.";
        }
        if (containerPassInProgress) return;

        if (store.getResourceSource() == ResourceSource.PICKAXE && client.currentScreen instanceof GenericContainerScreen screen
                && client.player.currentScreenHandler instanceof GenericContainerScreenHandler generic
                && store.matchesPickaxeStorage(screen.getTitle().getString(), generic.getRows())) {
            // Manual reopening is an explicit resume after exhausted retries.
            setMissing(missingForCurrentStep(client.player));
            activeResourceSource = ResourceSource.PICKAXE;
            verifiedPickaxeHandler = generic;
            pickaxeFailures = 0;
            pickaxeSlotRetries = 0;
            chestSlot = 0;
            chestIndex = 0;
            chestSweepMovedTotal = 0;
            containerPassInProgress = true;
            containerPassCompleted = false;
            stage = Stage.LOOT_CHEST;
            return;
        }
        // Never start a poll inside the player's own menu. Check all stock
        // again on a timer even if a chest changed while the player stood still.
        if (client.currentScreen!=null || client.player.currentScreenHandler!=client.player.playerScreenHandler) return;
        boolean poll=supplyPoll.due();
        if (!poll && --waitCheckTicks>0) return;
        waitCheckTicks=5;
        long currentResourceCount = countCurrentStepResourcesInInventory(client.player);
        boolean inventoryChanged = currentResourceCount != lastObservedResourceInventoryCount;
        boolean movedToAnotherArea = store.getResourceSource().usesContainers() && hasMovedSinceChestSearch(client.player);
        if (inventoryChanged || movedToAnotherArea) {
            supplyPoll.reset();
            supplyHistory.clear();
            if (!rebuildPlanFromInventory(client)) return;
            if (canCraftOneCurrentStep(client.player)) {
                collectingIntermediateOutputs = false;
                stage = Stage.WAITING_FOR_TABLE;
                status = "В инвентаре появились ресурсы для крафта. Сундуки пока не открываю.";
                return;
            }
            chestSweepsWithoutProgress = 0;
            List<CraftPlanner.MissingResource> intermediates = missingIntermediateOutputs(client.player);
            collectingIntermediateOutputs = !intermediates.isEmpty();
            stage = Stage.WAITING_FOR_RESCAN;
            timeout = POST_CRAFT_RESCAN_DELAY_TICKS;
            containerPassCompleted = false;
            status = movedToAnotherArea
                    ? "Ищу материалы в ближайших сундуках до первой доступной партии."
                    : "Инвентарь изменился. Сначала повторно проверю контейнеры, затем продолжу крафт.";
            notify(client.player, status);
            return;
        }

        if (poll) {
            supplyHistory.clear();
            if (!rebuildPlanFromInventory(client)) return;
            if (canCraftOneCurrentStep(client.player)) {
                stage=Stage.WAITING_FOR_TABLE;
                status="Появились ингредиенты. Продолжаю крафт.";
            } else {
                collectingIntermediateOutputs=!missingIntermediateOutputs(client.player).isEmpty();
                loadLog("CRAFT_RESCAN source="+store.getResourceSource()+" need="+describeMissing());
                beginChestSearch(client);
            }
            return;
        }

        // This is a fallback for inventory changes that made a recipe craftable
        // after a completed pass; it can never run while a pass is in progress.
        if (containerPassCompleted && canCraftOneCurrentStep(client.player)) {
            if (isContainerHandler(client.player.currentScreenHandler)) {
                client.player.closeHandledScreen();
                client.setScreen(null);
            }
            stage = Stage.WAITING_FOR_TABLE;
            status = containerPassReachedTarget
                    ? "Цель 100% уже достигнута. Продолжаю крафт."
                    : "Полный обход завершён. Начинаю крафт из всех собранных ресурсов.";
            notify(client.player, status);
        }
    }

    private long countCurrentStepResourcesInInventory(PlayerEntity player) {
        if (stepIndex >= plan.size()) return 0;
        long total = 0;
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        for (String key : requirementsPerCraft(recipe).keySet()) {
            total += countInPlayerInventory(player, stackForRequirement(recipe, key));
        }
        return total;
    }

    private String inventorySnapshot(PlayerEntity player) {
        StringBuilder snapshot = new StringBuilder();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getStack(i);
            snapshot.append(RecipeStore.fingerprint(stack)).append(':').append(stack.getCount()).append(';');
        }
        return snapshot.toString();
    }

    private boolean canCollectAnyMissing(PlayerEntity player) {
        return missing.values().stream().anyMatch(req -> req.remaining > 0 && hasInventorySpace(player, req.stack));
    }

    /** Called only outside an in-flight transfer or result collection. */
    private boolean orderComplete(MinecraftClient client,Map<String,Long> stock) {
        if(order==null)return false;
        long held=stock.getOrDefault(RecipeStore.matchKey(targetOutput),0L);
        requestedAmount=order.inventoryGoal(held);
        if(held<requestedAmount)return false;
        complete(client);
        return true;
    }

    private boolean handleCapacityPressure(MinecraftClient client) {
        if (placeOnly || quickInventoryOnly || selectedTargetRecipe == null || client.player == null) return false;
        int occupied = occupiedInventorySlots(client.player);
        if (occupied < 35) return false;
        if (canCraftOneCurrentStep(client.player)) return false;
        // Do not jump downstream just because a productive raw-material load
        // temporarily occupies the inventory. Placing inputs frees that space.
        if (drainingIntermediate != null && CraftPlanner.directCrafts(drainingIntermediate,inventoryCounts(client.player)) > 0) return false;
        if (refillingIntermediate && canCraftOneCurrentStep(client.player)) return false;
        Map<String, Long> stock = inventoryCounts(client.player);
        if(orderComplete(client,stock))return true;
        try {
            CraftPlanner.Plan full = CraftPlanner.window(store.all(), stock, selectedTargetRecipe, requestedAmount);
            CraftPlanner.Plan ready = CraftPlanner.readyDownstream(full, stock);
            if (ready != null) {
                // A full inventory of intermediates is input for the next tier.
                // Do not repeatedly refill a producer whose downstream is ready.
                RecipeDefinition next = ready.steps().get(0).recipe();
                if (occupied >= 36 || drainingIntermediate == null
                        || !RecipeStore.signature(next).equals(RecipeStore.signature(drainingIntermediate))) {
                    drainingIntermediate = null;
                    refillingIntermediate = false;
                    plan = ready.steps();
                    stepIndex = 0;
                    remainingInStep = plan.get(0).crafts();
                    collectingIntermediateOutputs = false;
                    containerPassInProgress = false;
                    containerPassCompleted = true;
                    currentBatchUsesRecipeBook = false;
                    pendingRecipeBookRecipe = null;
                    recipeBookDisabledForStep = false;
                    if (isVerifiedResourceHandler(client) && client.player.currentScreenHandler.getCursorStack().isEmpty())
                        client.player.closeHandledScreen();
                    if (client.currentScreen instanceof com.example.craftassistant.ui.CraftAssistantScreen)
                        client.setScreen(null);
                    stage = Stage.WAITING_FOR_TABLE;
                    status = "Инвентарь занят: перехожу к доступному этапу «" + next.label() + "».";
                    notify(client.player, status);
                    return true;
                }
                return false;
            }
            // Refresh actual requirements before deciding if there is anywhere to put them.
            plan = full.steps();
            stepIndex = 0;
            if (!plan.isEmpty()) remainingInStep = plan.get(0).crafts();
            List<CraftPlanner.MissingResource> intermediates = missingIntermediateOutputs(client.player);
            collectingIntermediateOutputs = !intermediates.isEmpty();
            setMissing(collectingIntermediateOutputs
                    ? mergeMissingResources(intermediates, missingForCurrentStep(client.player))
                    : missingForCurrentStep(client.player));
            if (canCollectAnyMissing(client.player) && occupied < 36 && loadCrafts(client.player)>0) {
                refillingIntermediate = false;
                drainingIntermediate = null;
                return false;
            }
            drainingIntermediate = null;
            refillingIntermediate = false;
            containerPassInProgress = false;
            containerPassCompleted = true;
            if (isVerifiedResourceHandler(client) && client.player.currentScreenHandler.getCursorStack().isEmpty())
                client.player.closeHandledScreen();
            inventoryResumeGate.reset(inventorySnapshot(client.player));
            stage = Stage.WAITING_FOR_INVENTORY_SPACE;
            status = "Инвентарь заполнен. Задача сохранена; после разгрузки подожду 2 секунды.";
            notify(client.player, status);
            return true;
        } catch (CraftPlanner.PlanningException exception) {
            fail(client, "Не удалось пересчитать цепочку при заполнении инвентаря: " + exception.getMessage());
            return true;
        }
    }

    private void tickInventorySpace(MinecraftClient client) {
        boolean menuReady = (client.currentScreen == null || client.currentScreen instanceof CraftingScreen)
                && client.player.currentScreenHandler.getCursorStack().isEmpty();
        if (!inventoryResumeGate.ready(inventorySnapshot(client.player), menuReady)) return;
        if (handleCapacityPressure(client)) return;
        if (!rebuildPlanFromInventory(client)) return;
        if (canCraftOneCurrentStep(client.player)) {
            stage = Stage.WAITING_FOR_TABLE;
            status = "Разгрузка завершена. Продолжаю крафт.";
        } else {
            stage = Stage.WAITING_FOR_RESCAN;
            timeout = POST_CRAFT_RESCAN_DELAY_TICKS;
        }
    }

    private int occupiedInventorySlots(PlayerEntity player) {
        int occupied = 0;
        for (int i = 0; i < 36; i++) if (!player.getInventory().getStack(i).isEmpty()) occupied++;
        return occupied;
    }

    private int producerGridLimit(RecipeDefinition recipe) {
        int limit=MAX_BATCH_CRAFTS;
        for(var ingredient:recipe.ingredients())
            limit=Math.min(limit,ingredient.stack().getMaxCount()/Math.max(1,ingredient.stack().getCount()));
        return limit;
    }

    private long mergeSpace(PlayerEntity player,ItemStack template) {
        long merge=0;
        for(int i=0;i<36;i++){
            ItemStack held=player.getInventory().getStack(i);
            if(!held.isEmpty()&&ItemStack.canCombine(held,template))
                merge+=Math.max(0,held.getMaxCount()-held.getCount());
        }
        return merge;
    }

    private List<BatchPolicy.RefillInput> refillInputs(PlayerEntity player, RecipeDefinition recipe, Map<String,Long> stock) {
        var inputs=new ArrayList<BatchPolicy.RefillInput>();

        for(var entry:requirementsPerCraft(recipe).entrySet()){
            ItemStack template=stackForRequirement(recipe,entry.getKey());
            inputs.add(new BatchPolicy.RefillInput(stock.getOrDefault(entry.getKey(),0L),mergeSpace(player,template),
                entry.getValue(),template.getMaxCount()));
        }
        return inputs;
    }

    private long fullProducerRefillBudget(PlayerEntity player,RecipeDefinition recipe,Map<String,Long> stock) {
        var inputs=refillInputs(player,recipe,stock);
        int free=36-occupiedInventorySlots(player)-1;
        return BatchPolicy.fullRefillCrafts(inputs,free,producerGridLimit(recipe));
    }

    private long loadCrafts(PlayerEntity player) {
        if(stepIndex>=plan.size())return 0;
        var recipe=plan.get(stepIndex).recipe();
        long demand=(long)Math.ceil(remainingInStep * RESOURCE_PRELOAD_RATIO);
        ItemStack output=recipe.output();
        if(output.getCount()>1)
            return MaterialBudget.expansion(refillInputs(player,recipe,inventoryCounts(player)),
                    36-occupiedInventorySlots(player),demand,producerGridLimit(recipe),
                    output.getCount(),output.getMaxCount(),mergeSpace(player,output));
        return MaterialBudget.crafts(refillInputs(player,recipe,inventoryCounts(player)),
                36-occupiedInventorySlots(player),demand,producerGridLimit(recipe));
    }

    // A QUICK_MOVE can transfer the entire stack even if the quota needs only one.
    // Always check the live capacity before clicking, including optional intermediates.
    private boolean fitsLoad(PlayerEntity player,ItemStack incoming,int transferCount) {
        int others=0;
        String key=RecipeStore.matchKey(incoming);
        for(String kind:currentInputs){
            var req=missing.get(kind);
            if(req!=null && req.remaining>0 && !kind.equals(key))
                others+=BatchPolicy.slotsForFullBatch(mergeSpace(player,req.stack),req.remaining,req.stack.getMaxCount());
        }
        return MaterialBudget.canTake(36-occupiedInventorySlots(player),others,mergeSpace(player,incoming),transferCount);
    }

    private void loadLog(String detail){
        try{
            var log=FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-diagnostics.log");
            DiagnosticTrace.append(log,LocalDateTime.now()+" "+detail+"\n",2L*1024*1024);
        }catch(IOException|RuntimeException error){
            org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Load diagnostic write failed",error);
        }
    }

    private boolean scheduleIntermediateRefill(MinecraftClient client) {
        if (quickInventoryOnly || placeOnly || drainingIntermediate == null || selectedTargetRecipe == null) return false;
        // Expanding recipes must feed their consumers before more raw material is fetched.
        if(drainingIntermediate.output().getCount()>1){drainingIntermediate=null;return false;}
        // Don't request stacks of crafted II/III items from raw material storage.
        // Replan their producers from inventory instead.
        for(var ingredient:drainingIntermediate.ingredients()){
            if(store.findByOutput(ingredient.stack())!=null)return false;
        }
        if (RecipeStore.matches(drainingIntermediate.output(), selectedTargetRecipe.output())) return false;
        Map<String, Long> stock = inventoryCounts(client.player);
        if(orderComplete(client,stock))return true;
        long demand;
        try {
            demand=CraftPlanner.remainingDemand(store.all(),stock,selectedTargetRecipe,requestedAmount,drainingIntermediate);
        } catch (CraftPlanner.PlanningException error) {
            // Let the normal inventory-first planner report an invalid dependency.
            drainingIntermediate=null;
            return false;
        }
        if(demand==0){
            drainingIntermediate=null;
            return false;
        }
        long direct = CraftPlanner.directCrafts(drainingIntermediate, stock);
        int gridLimit=producerGridLimit(drainingIntermediate);
        if(direct>=gridLimit&&gridLimit>0)return false;
        boolean targetReached=stock.getOrDefault(RecipeStore.matchKey(selectedTargetRecipe.output()),0L)>=requestedAmount;
        if(targetReached||!store.getResourceSource().usesPickaxe()
                ||exhaustedRefills.contains(RecipeStore.signature(drainingIntermediate))){
            if(direct==0||targetReached)drainingIntermediate=null;
            return false;
        }
        long maximumRefill=fullProducerRefillBudget(client.player,drainingIntermediate,stock);
        maximumRefill=Math.min(maximumRefill,demand);
        // Look only at consumers on this order's dependency path.
        try {
            var input=RecipeStore.matchKey(drainingIntermediate.output());
            for(var step:CraftPlanner.window(store.all(),stock,selectedTargetRecipe,requestedAmount).steps()){
                var costs=requirementsPerCraft(step.recipe());
                if(costs.size()!=1 || costs.getOrDefault(input,0L)<2)continue;
                maximumRefill=TierBudget.refill(stock.getOrDefault(input,0L),maximumRefill,
                        costs.get(input).intValue(),producerGridLimit(step.recipe()));
                loadLog("TIER_REFILL producer="+drainingIntermediate.label()+" consumer="+step.recipe().label()
                        +" held="+stock.getOrDefault(input,0L)+" refill="+maximumRefill);
                break;
            }
        } catch(CraftPlanner.PlanningException error){return false;}
        if(maximumRefill<=direct||maximumRefill<gridLimit){
            if(direct==0)drainingIntermediate=null;
            return false;
        }
        plan=List.of(new CraftPlanner.PlanStep(drainingIntermediate,maximumRefill));
        stepIndex=0;
        remainingInStep=maximumRefill;
        refillingIntermediate=true;
        collectingIntermediateOutputs=false;
        setMissing(missingForCurrentStep(client.player));
        timeout=POST_CRAFT_RESCAN_DELAY_TICKS;
        stage=Stage.WAITING_FOR_RESCAN;
        containerPassCompleted=false;
        status="Пополняю сырьё для "+maximumRefill+" крафтов промежуточного предмета.";
        notify(client.player,status);
        return true;
    }

    private void scheduleResourceRescan(MinecraftClient client) {
        if (client.player == null) return;
        List<CraftPlanner.MissingResource> intermediates = missingIntermediateOutputs(client.player);
        collectingIntermediateOutputs = !intermediates.isEmpty();
        setMissing(collectingIntermediateOutputs
                ? mergeMissingResources(intermediates, missingForCurrentStep(client.player))
                : missingForCurrentStep(client.player));
        timeout = POST_CRAFT_RESCAN_DELAY_TICKS;
        stage = Stage.WAITING_FOR_RESCAN;
        containerPassCompleted = false;
        status = "Партия завершена. После короткой паузы проверю источник ресурсов.";
        notify(client.player, status);
    }

    private boolean hasMovedSinceChestSearch(PlayerEntity player) {
        if (lastChestSearchCenter == null) return true;
        BlockPos current = player.getBlockPos();
        long dx = (long) current.getX() - lastChestSearchCenter.getX();
        long dy = (long) current.getY() - lastChestSearchCenter.getY();
        long dz = (long) current.getZ() - lastChestSearchCenter.getZ();
        return dx * dx + dy * dy + dz * dz >= 4;
    }

    private void enterOutputPause(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long count = countInPlayerInventory(handler, recipe.output(), client.player);
        String snapshot = inventorySnapshot(client.player);
        outputPauseProduced = Math.max(0, count - inventoryCountBefore);
        outputPauseInitialized = true;
        outputResumeGate.reset(snapshot);
        inventoryResumeGate.reset(snapshot);
        stage = Stage.WAITING_FOR_OUTPUT_SPACE;
        status = "Инвентарь заполнен — жду место и 2 секунды без изменений.";
    }

    private void tickWaitingForOutputSpace(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        ItemStack cursor = handler.getCursorStack();
        ItemStack shown = handler.getSlot(currentResultSlot).getStack();
        ItemStack pending = cursor.isEmpty() ? shown : cursor;
        long currentCount = countInPlayerInventory(handler, recipe.output(), client.player);
        if (!outputPauseInitialized) {
            outputPauseInitialized = true;
            outputPauseProduced = Math.max(0, currentCount - inventoryCountBefore);
            outputResumeGate.reset(inventorySnapshot(client.player));
        }
        if (!outputResumeGate.ready(inventorySnapshot(client.player),
                !pending.isEmpty() && inventoryFreeFor(client.player, pending) >= pending.getCount())) {
            status = "Инвентарь заполнен: жду место и 2 секунды без изменений.";
            return;
        }
        // Unloading already-crafted output must not erase confirmed batch progress.
        inventoryCountBefore = currentCount - outputPauseProduced;
        outputPauseInitialized = false;

        if (!cursor.isEmpty() && RecipeStore.matches(cursor, recipe.output())) {
            int destination = findOutputInventorySlot(handler, cursor, client);
            if (destination >= 0) {
                click(client, handler, destination, 0, SlotActionType.PICKUP);
                timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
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

        if (!RecipeStore.matches(output, recipe.output()) || output.getCount() != recipe.output().getCount()) {
            fail(client, "Выходной предмет изменился во время ожидания места.");
            return;
        }
        if (inventoryFreeFor(client.player, output) >= output.getCount()) {
            lastObservedOutputCount = countInPlayerInventory(handler, output, client.player);
            lastCollectionAttemptCount = lastObservedOutputCount;
            stableTicks = 0;
            timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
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
                || stage == Stage.CLOSE_CHEST || stage == Stage.WAIT_CHEST_CLOSE || stage == Stage.PICKAXE_RETRY;
    }

    /**
     * Finds outputs that the remaining plan intends to craft in a current or future step
     * but consumes as ingredients in a later step. Such outputs may already be
     * stored in nearby containers (e.g. ordinary furnaces needed for Furnace II).
     * Search them first, then rebuild the plan from the real inventory.
     */
    private List<CraftPlanner.MissingResource> missingIntermediateOutputs(PlayerEntity player) {
        Map<String, Long> plannedOutputs = new LinkedHashMap<>();
        Map<String, ItemStack> templates = new LinkedHashMap<>();
        Map<String, Integer> firstProducerStep = new LinkedHashMap<>();

        // CraftPlanner may create several one-craft PlanSteps for the same
        // repeated ingredient (e.g. nine ordinary furnaces for Furnace II).
        // Aggregate those producer outputs by item key before deciding how many
        // ready-made items to search for in containers.
        for (int i = stepIndex; i < plan.size() - 1; i++) {
            CraftPlanner.PlanStep producer = plan.get(i);
            ItemStack produced = producer.recipe().output();
            boolean consumedLater = false;

            for (int later = i + 1; later < plan.size() && !consumedLater; later++) {
                for (RecipeDefinition.Ingredient ingredient : plan.get(later).recipe().ingredients()) {
                    if (RecipeStore.matches(ingredient.stack(), produced)) {
                        consumedLater = true;
                        break;
                    }
                }
            }
            if (!consumedLater) continue;

            String key = RecipeStore.matchKey(produced);
            long remainingProducerCrafts = i == stepIndex ? remainingInStep : producer.crafts();
            plannedOutputs.merge(key, remainingProducerCrafts * produced.getCount(), Long::sum);
            templates.putIfAbsent(key, produced.copy());
            firstProducerStep.merge(key, i, Math::min);
        }

        List<CraftPlanner.MissingResource> needed = new ArrayList<>();
        for (Map.Entry<String, Long> entry : plannedOutputs.entrySet()) {
            String key = entry.getKey();
            ItemStack template = templates.get(key);
            long usedByLaterSteps = 0;
            int first = firstProducerStep.getOrDefault(key, -1);

            // Calculate downstream demand once per output key, not once per
            // duplicate producer step. This avoids undercounting/overcounting
            // repeated 3x3 ingredients.
            for (int later = first + 1; later < plan.size(); later++) {
                CraftPlanner.PlanStep consumer = plan.get(later);
                for (RecipeDefinition.Ingredient ingredient : consumer.recipe().ingredients()) {
                    if (RecipeStore.matches(ingredient.stack(), template)) {
                        usedByLaterSteps += (long) ingredient.stack().getCount() * consumer.crafts();
                    }
                }
            }

            long wantedFromContainers = Math.min(entry.getValue(), usedByLaterSteps);
            if (wantedFromContainers > 0) {
                needed.add(new CraftPlanner.MissingResource(template, wantedFromContainers));
            }
        }
        return needed;
    }

    private boolean rebuildPlanFromInventory(MinecraftClient client) {
        if (client.player == null || selectedTargetRecipe == null) return false;
        try {
            Map<String, Long> stock = inventoryCounts(client.player);
            if(orderComplete(client,stock))return false;
            CraftPlanner.Plan updated;
            if (quickInventoryOnly) {
                long count = CraftPlanner.directCrafts(selectedTargetRecipe, stock);
                if (count < 1) { complete(client); return false; }
                updated = new CraftPlanner.Plan(List.of(new CraftPlanner.PlanStep(selectedTargetRecipe, count)), count, List.of());
            } else {
                if(drainingIntermediate!=null &&
                        CraftPlanner.remainingDemand(store.all(),stock,selectedTargetRecipe,requestedAmount,drainingIntermediate)==0)
                    drainingIntermediate=null;
                updated = CraftPlanner.continueIntermediate(drainingIntermediate, selectedTargetRecipe, stock, requestedAmount);
                if (updated == null) {
                    drainingIntermediate = null;
                    updated = CraftPlanner.createInventoryFirst(store.all(), stock, selectedTargetRecipe, requestedAmount);
                }
            }
            if (updated.steps().isEmpty()) {
                if (updated.missingResources().isEmpty()) {
                    complete(client);
                    return false;
                }
                fail(client, "После пересчёта плана не осталось доступных рецептов для цели.");
                return false;
            }
            plan = updated.steps();
            stepIndex = 0;
            remainingInStep = plan.get(0).crafts();
            recipeBookDisabledForStep = false;
            pendingRecipeBookRecipe = null;
            collectingIntermediateOutputs = false;
            return true;
        } catch (CraftPlanner.PlanningException exception) {
            fail(client, "Не удалось пересчитать цепочку по найденным предметам: " + exception.getMessage());
            return false;
        }
    }

    private List<CraftPlanner.MissingResource> mergeMissingResources(
            List<CraftPlanner.MissingResource> first,
            List<CraftPlanner.MissingResource> second) {
        Map<String, ItemStack> templates = new LinkedHashMap<>();
        Map<String, Long> amounts = new LinkedHashMap<>();
        for (List<CraftPlanner.MissingResource> group : List.of(first, second)) {
            for (CraftPlanner.MissingResource resource : group) {
                String key = RecipeStore.matchKey(resource.stack());
                templates.putIfAbsent(key, resource.stack());
                amounts.merge(key, resource.count(), Long::sum);
            }
        }
        List<CraftPlanner.MissingResource> merged = new ArrayList<>();
        for (Map.Entry<String, Long> entry : amounts.entrySet()) {
            merged.add(new CraftPlanner.MissingResource(templates.get(entry.getKey()), entry.getValue()));
        }
        return merged;
    }

    private void beginChestSearch(MinecraftClient client) {
        if (client.player == null || client.world == null) return;
        if (quickInventoryOnly) { complete(client); return; }
        if (handleCapacityPressure(client)) return;

        if (!canCraftOneCurrentStep(client.player) && loadCrafts(client.player)==0) {
            inventoryResumeGate.reset(inventorySnapshot(client.player));
            containerPassInProgress=false;
            stage=Stage.WAITING_FOR_INVENTORY_SPACE;
            status="Освободи место под ингредиенты и результат. Продолжу после разгрузки.";
            notify(client.player,status);
            return;
        }
        if (refillingIntermediate) collectingIntermediateOutputs = false;
        if (collectingIntermediateOutputs) {
            List<CraftPlanner.MissingResource> intermediate = missingIntermediateOutputs(client.player);
            if (intermediate.isEmpty()) collectingIntermediateOutputs = false;
            else setMissing(mergeMissingResources(intermediate, missingForCurrentStep(client.player)));
        }
        if (!collectingIntermediateOutputs) setMissing(missingForCurrentStep(client.player));
        if (allResourcesFound()) {
            containerPassInProgress = false;
            containerPassCompleted = true;
            containerPassReachedTarget = true;
            if (collectingIntermediateOutputs) {
                if (!rebuildPlanFromInventory(client)) return;
                collectingIntermediateOutputs = false;
                setMissing(missingForCurrentStep(client.player));
            }
            if (isContainerHandler(client.player.currentScreenHandler)) {
                client.player.closeHandledScreen();
                client.setScreen(null);
            }
            lastObservedResourceInventoryCount = countCurrentStepResourcesInInventory(client.player);
            stage = Stage.WAITING_FOR_TABLE;
            status = "Цель сбора достигнута. План пересчитан по найденным предметам; открываю верстак.";
            return;
        }

        boolean closedResourceScreen = client.player.currentScreenHandler instanceof CraftingScreenHandler
                || isContainerHandler(client.player.currentScreenHandler);
        if (closedResourceScreen) {
            client.player.closeHandledScreen();
        }
        client.setScreen(null);

        activeResourceSource = store.getResourceSource().firstSource();
        checkAfterChest=false;
        pickaxeReceived.clear();
        selectingPickaxe=false;
        loadLog("LOAD_PLAN recipe="+plan.get(stepIndex).recipe().label()+" remaining="+remainingInStep+
                " free="+(36-occupiedInventorySlots(client.player))+" crafts="+loadCrafts(client.player)+
                " need="+describeMissing()+" source="+store.getResourceSource()+" chests="+boundChests(client));
        resourceOpenDelay = activeResourceSource == ResourceSource.PICKAXE && closedResourceScreen ? PICKAXE_AFTER_CLOSE_TICKS : 0;
        pickaxeFailures = 0;
        pickaxeSlotRetries = 0;
        pickaxeRetryPending = false;
        verifiedPickaxeHandler = null;
        chestCandidates.clear();
        if (activeResourceSource == ResourceSource.CONTAINERS)
            chestCandidates.addAll(findNearbyContainers(client, store.getChestSearchRadius()));
        lastChestSearchCenter = client.player.getBlockPos().toImmutable();
        chestIndex = 0;
        chestSlot = 0;
        chestSweepMovedTotal = 0;
        containerPassInProgress = true;
        containerPassCompleted = false;
        containerPassReachedTarget = false;
        containerPassContainersVisited = 0;

        if (activeResourceSource == ResourceSource.PICKAXE) {
            stage = Stage.SCAN_CHESTS;
            status = "Открываю хранилище кирки для сбора ресурсов.";
            notify(client.player, status);
            return;
        }
        if (chestCandidates.isEmpty()) {
            finishChestSearch(client);
            return;
        }

        stage = Stage.SCAN_CHESTS;
        status = "Проверяю сундуки до первой доступной партии. Кандидатов "+chestCandidates.size()+".";
        notify(client.player, status);
    }

    private boolean startAvailableBatch(MinecraftClient client) {
        if(selectedTargetRecipe==null || quickInventoryOnly || placeOnly)return false;
        Map<String,Long> stock=inventoryCounts(client.player);
        if(orderComplete(client,stock))return true;
        try {
            var ready=CraftPlanner.createInventoryFirst(store.all(),stock,selectedTargetRecipe,requestedAmount);
            if(ready.steps().isEmpty() || CraftPlanner.directCrafts(ready.steps().get(0).recipe(),stock)<1)
                return false;
            var first=ready.steps().get(0).recipe();
            long available=CraftPlanner.directCrafts(first,stock);
            long outstanding=order==null?requestedAmount:order.outstanding();
            if(outstanding>2&&!RecipeStore.signature(first).equals(RecipeStore.signature(selectedTargetRecipe)))
                outstanding=Long.MAX_VALUE;
            if(boundChests(client).size()>1&&SupplyHistory.topUp(available,producerGridLimit(first),outstanding,
                    36-occupiedInventorySlots(client.player),chestCandidates.size()-chestIndex,allResourcesFound())){
                status="Дополняю партию • "+available+" • следующий сундук";
                loadLog("CRAFT_TOP_UP available="+available+" next="+chestIndex+" chest="+productiveChest);
                return false;
            }
            // Do not change the ongoing material pass unless the replacement
            // plan actually has a complete, physically available first recipe.
            plan=ready.steps();
            stepIndex=0;
            remainingInStep=plan.get(0).crafts();
            containerPassInProgress=false;
            containerPassCompleted=true;
            containerPassReachedTarget=allResourcesFound();
            collectingIntermediateOutputs=refillingIntermediate=false;
            drainingIntermediate=null;
            recipeBookDisabledForStep=false;
            pendingRecipeBookRecipe=null;
            chestSweepsWithoutProgress=0;
            supplyPoll.reset();
            setMissing(missingForCurrentStep(client.player));
            stage=Stage.WAITING_FOR_TABLE;
            status="Материалы найдены. Крафчу "+plan.get(0).recipe().label()+".";
            loadLog("CRAFT_READY chest="+productiveChest+" visited="+containerPassContainersVisited
                    +" candidates="+chestCandidates.size()+" recipe="+plan.get(0).recipe().label()
                    +" available="+CraftPlanner.directCrafts(plan.get(0).recipe(),stock));
            return true;
        } catch(CraftPlanner.PlanningException error){
            fail(client,error.getMessage());
            return true;
        }
    }

    private void openNextChest(MinecraftClient client) {
        if(client.player==null || client.world==null || client.interactionManager==null)return;
        // Finish useful transfers inside one chest. Replan from actual player
        // stock after closing it, before sending another interactBlock.
        if (checkAfterChest && activeResourceSource==ResourceSource.CONTAINERS) {
            if (client.currentScreen!=null || client.player.currentScreenHandler!=client.player.playerScreenHandler
                    || !client.player.currentScreenHandler.getCursorStack().isEmpty())return;
            checkAfterChest=false;
            if (startAvailableBatch(client))return;
        }
        if (allResourcesFound()) {
            containerPassReachedTarget = true;
            finishChestSearch(client);
            return;
        }
        if (activeResourceSource == ResourceSource.PICKAXE) {
            if (resourceOpenDelay > 0 && --resourceOpenDelay > 0) return;
            if (chestIndex > 0) finishChestSearch(client);
            else openPickaxeStorage(client);
            return;
        }
        while (chestIndex < chestCandidates.size()) {
            BlockPos pos = chestCandidates.get(chestIndex);
            BlockEntity blockEntity = client.world.getBlockEntity(pos);
            var bound=boundChests(client);
            boolean selected=bound.contains(pos);
            var visible=selected?WarehouseWalk.visible(client,client.player.getEyePos(),pos):null;
            if(selected&&knownSupply(client,pos,32)&&visible==null
                    &&client.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos))>20.25){
                if(retryPath.getOrDefault(pos,0)<=taskTicks){
                    approach(client,pos);
                    return;
                }
                chestIndex++;continue;
            }
            if (!(blockEntity instanceof Inventory) || !validSupply(client,pos) || (!bound.isEmpty()&&!bound.contains(pos))) {
                containerPassContainersVisited++;
                chestIndex++;
                continue;
            }

            containerPassContainersVisited++;
            if(!bound.isEmpty())supplyHistory.visited(pos,taskTicks);
            BlockHitResult hit = visible!=null?visible:new BlockHitResult(
                    new Vec3d(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5),
                    Direction.UP, pos, false);
            beforeChestSync=InventorySync.serial();
            chestSyncWait=0;
            client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
            timeout = CONTAINER_RESPONSE_TIMEOUT_TICKS;
            stage = Stage.WAIT_CHEST_OPEN;
            status = "Открываю контейнер " + (chestIndex + 1) + "/" + chestCandidates.size();
            return;
        }
        finishChestSearch(client);
    }

    private void openPickaxeStorage(MinecraftClient client) {
        if(client.player==null || client.interactionManager==null)return;
        if (!store.hasPickaxeStorage()) {
            pauseOrUseContainers(client, "CA-PICKAXE-LEARN: открой хранилище кирки вручную (Shift+ПКМ) и нажми «Запомнить хранилище кирки».");
            return;
        }
        if (!(client.player.getMainHandStack().getItem() instanceof PickaxeItem)
                && client.currentScreen==null && client.player.currentScreenHandler==client.player.playerScreenHandler) {
            var inv=client.player.getInventory();
            if(selectingPickaxe){
                pauseOrUseContainers(client,"CA-PICKAXE-HAND: сервер не подтвердил выбор кирки.");
                return;
            }
            for(int i=0;i<9;i++){
                if(inv.getStack(i).getItem() instanceof PickaxeItem){
                    selectingPickaxe=true;
                    inv.selectedSlot=i;
                    stage=Stage.PICKAXE_RETRY;
                    timeout=2;
                    status="Выбираю кирку в панели быстрого доступа.";
                    return;
                }
            }
            if(client.player.playerScreenHandler.getCursorStack().isEmpty()){
                for(int slot=9;slot<36;slot++){
                    if(!(inv.getStack(slot).getItem() instanceof PickaxeItem))continue;
                    // PlayerScreenHandler maps main-inventory slots 9..35 directly.
                    int hotbar=inv.selectedSlot;
                    for(int i=0;i<9;i++)if(inv.getStack(i).isEmpty()){hotbar=i;break;}
                    click(client,client.player.playerScreenHandler,slot,hotbar,SlotActionType.SWAP);
                    inv.selectedSlot=hotbar;
                    selectingPickaxe=true;
                    stage=Stage.PICKAXE_RETRY;
                    timeout=5;
                    status="Переношу кирку из инвентаря в панель быстрого доступа.";
                    return;
                }
            }
        }
        if (!(client.player.getMainHandStack().getItem() instanceof PickaxeItem)) {
            pauseOrUseContainers(client, "CA-PICKAXE-HAND: возьми кирку в основную руку.");
            return;
        }
        if (client.currentScreen != null || client.player.currentScreenHandler != client.player.playerScreenHandler) {
            stage = Stage.PICKAXE_RETRY;
            timeout = PICKAXE_RETRY_COOLDOWN;
            status = "Закрой открытое меню для продолжения сбора из кирки.";
            return;
        }
        selectingPickaxe=false;
        // Equivalent to sneak + use item in the main hand; no custom packets.
        boolean alreadySneaking = client.player.isSneaking();
        if (!alreadySneaking) {
            client.player.networkHandler.sendPacket(new ClientCommandC2SPacket(
                    client.player, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
        }
        try {
            client.interactionManager.interactItem(client.player, Hand.MAIN_HAND);
        } finally {
            if (!alreadySneaking) {
                client.player.networkHandler.sendPacket(new ClientCommandC2SPacket(
                        client.player, ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY));
            }
        }
        containerPassContainersVisited++;
        timeout = 60;
        pickaxeMenuSettleTicks = 2;
        stage = Stage.WAIT_CHEST_OPEN;
        status = "Ожидаю меню хранилища кирки.";
    }

    private boolean isVerifiedResourceHandler(MinecraftClient client) {
        if (client.player == null) return false;
        ScreenHandler live = client.player.currentScreenHandler;
        if (activeResourceSource == ResourceSource.CONTAINERS) {
            if(!isContainerHandler(live))return false;
            var pins=boundChests(client);
            if(pins.isEmpty())return true;
            if(chestIndex>=chestCandidates.size())return false;
            BlockPos pinned=chestCandidates.get(chestIndex);
            if(!pins.contains(pinned)||!validSupply(client,pinned))return false;
            var block=client.world.getBlockState(pinned).getBlock();
            if(block instanceof ShulkerBoxBlock)return live instanceof ShulkerBoxScreenHandler;
            return live instanceof GenericContainerScreenHandler generic &&
                    generic.getRows()==(StorageAssistant.otherChestHalf(client,pinned)==null?3:6);
        }
        return live == verifiedPickaxeHandler
                && live instanceof GenericContainerScreenHandler generic
                && client.currentScreen instanceof GenericContainerScreen screen
                && store.matchesPickaxeStorage(screen.getTitle().getString(), generic.getRows());
    }

    private void beginContainerPhase(MinecraftClient client) {
        if (handleCapacityPressure(client)) return;
        activeResourceSource = ResourceSource.CONTAINERS;
        checkAfterChest=false;
        verifiedPickaxeHandler = null;
        chestCandidates.clear();
        chestCandidates.addAll(findNearbyContainers(client, store.getChestSearchRadius()));
        lastChestSearchCenter = client.player.getBlockPos().toImmutable();
        chestIndex = 0;
        chestSlot = 0;
        stage = Stage.SCAN_CHESTS;
        status = "Кирка проверена. Ищу недостающие ресурсы в " + chestCandidates.size() + " контейнерах.";
        notify(client.player, status);
    }

    /** Replan with actual pickaxe loot before considering other sources. */
    private boolean craftAfterPickaxe(MinecraftClient client) {
        if (refillingIntermediate) {
            // A mixed refill can need both the pickaxe (stone) and a chest (rods).
            if(store.getResourceSource().followsPickaxeWithContainers() && !canCraftOneCurrentStep(client.player)
                    && chestSweepMovedTotal>0 && !allResourcesFound())return false;
            refillingIntermediate = false;
            if (canCraftOneCurrentStep(client.player)) {
                if(drainingIntermediate!=null &&
                    CraftPlanner.directCrafts(drainingIntermediate,inventoryCounts(client.player))<remainingInStep)
                    exhaustedRefills.add(RecipeStore.signature(drainingIntermediate));
                containerPassInProgress = false;
                containerPassCompleted = true;
                stage = Stage.WAITING_FOR_TABLE;
                status = "Продолжаю накапливать промежуточный предмет из кирки.";
                notify(client.player, status);
                return true;
            }
            // No useful refill: advance to the next tier using accumulated products.
            if (drainingIntermediate != null) exhaustedRefills.add(RecipeStore.signature(drainingIntermediate));
            drainingIntermediate = null;
        }
        if (!rebuildPlanFromInventory(client)) return true;
        if (!canCraftOneCurrentStep(client.player)) {
            List<CraftPlanner.MissingResource> intermediates = missingIntermediateOutputs(client.player);
            collectingIntermediateOutputs = !intermediates.isEmpty();
            setMissing(collectingIntermediateOutputs
                    ? mergeMissingResources(intermediates, missingForCurrentStep(client.player))
                    : missingForCurrentStep(client.player));
            return false;
        }
        containerPassInProgress = false;
        containerPassCompleted = true;
        collectingIntermediateOutputs = false;
        stage = Stage.WAITING_FOR_TABLE;
        status = "Из кирки получены ресурсы. Сначала крафчу, затем снова проверю кирку.";
        notify(client.player, status);
        return true;
    }

    private void pauseOrUseContainers(MinecraftClient client, String reason) {
        if(reason.startsWith("CA-PICKAXE-HAND")&&store.getResourceSource().followsPickaxeWithContainers())
            loadLog("CRAFT_SOURCE_SKIP "+reason);
        else writeDiagnostic(client, "CA-PICKAXE-PAUSE", reason);
        verifiedPickaxeHandler = null;
        if (client.currentScreen == null && craftAfterPickaxe(client)) return;
        if (store.getResourceSource().followsPickaxeWithContainers()
                && client.currentScreen == null && !allResourcesFound()) {
            beginContainerPhase(client);
            return;
        }
        containerPassInProgress = false;
        containerPassCompleted = true;
        if (client.currentScreen == null) {
            if (!rebuildPlanFromInventory(client)) return;
            if (canCraftOneCurrentStep(client.player)) {
                stage = Stage.WAITING_FOR_TABLE;
                status = "Хранилище недоступно, но ресурсов в инвентаре хватает. Продолжаю крафт.";
                notify(client.player, status);
                return;
            }
            setMissing(missingForCurrentStep(client.player));
        }
        lastObservedResourceInventoryCount = countCurrentStepResourcesInInventory(client.player);
        stage = Stage.WAITING_FOR_RESOURCES;
        status = reason + " Задача сохранена.";

        notify(client.player, status);
    }

    private void retryPickaxe(MinecraftClient client, String reason) {
        writeDiagnostic(client, "CA-PICKAXE-RETRY", reason);
        if (isVerifiedResourceHandler(client) && client.player.currentScreenHandler.getCursorStack().isEmpty())
            client.player.closeHandledScreen();
        verifiedPickaxeHandler = null;
        if (++pickaxeFailures > PICKAXE_MAX_RETRIES) {
            pauseOrUseContainers(client, reason + " Повторы исчерпаны.");
            return;
        }
        chestSlot = 0;
        chestIndex = 0;
        pickaxeSlotRetries = 0;
        pickaxeRetryPending = false;
        stage = Stage.PICKAXE_RETRY;
        timeout = PICKAXE_RETRY_COOLDOWN * pickaxeFailures;
        status = "Хранилище кирки: повтор " + pickaxeFailures + "/" + PICKAXE_MAX_RETRIES + " после паузы.";
        notify(client.player, status);
    }

    private void tickChestSearch(MinecraftClient client) {
        switch (stage) {
            case SCAN_CHESTS -> openNextChest(client);
            case PICKAXE_RETRY -> {
                if (--timeout > 0) return;
                if (client.currentScreen == null) {
                    openPickaxeStorage(client);
                } else if (client.currentScreen instanceof GenericContainerScreen screen
                        && client.player.currentScreenHandler instanceof GenericContainerScreenHandler generic
                        && store.matchesPickaxeStorage(screen.getTitle().getString(), generic.getRows())) {
                    // A delayed open response may arrive during the cooldown.
                    verifiedPickaxeHandler = generic;
                    pickaxeMenuSettleTicks = 2;
                    timeout = 60;
                    stage = Stage.WAIT_CHEST_OPEN;
                } else {
                    pauseOrUseContainers(client,"CA-PICKAXE-MENU: закрой неизвестное меню для продолжения.");
                }
            }
            case WAIT_CHEST_OPEN -> {
                if (activeResourceSource == ResourceSource.PICKAXE) {
                    if (client.player.currentScreenHandler instanceof GenericContainerScreenHandler generic
                            && client.currentScreen instanceof GenericContainerScreen screen) {
                        if (!store.matchesPickaxeStorage(screen.getTitle().getString(), generic.getRows())) {
                            pauseOrUseContainers(client, "CA-PICKAXE-MENU: открыто неизвестное меню «" + screen.getTitle().getString()
                                    + "» (" + generic.getRows() + " рядов). Ни одного клика не отправлено.");
                            return;
                        }
                        verifiedPickaxeHandler = generic;
                    } else if (client.currentScreen != null) {
                        pauseOrUseContainers(client, "CA-PICKAXE-MENU: открыто неподдерживаемое меню. Ни одного клика не отправлено.");
                        return;
                    }
                }
                if (isVerifiedResourceHandler(client)) {
                    ScreenHandler handler = client.player.currentScreenHandler;
                    if (!handler.getCursorStack().isEmpty()) {
                        if (tryReturnCursorToInventory(client, handler, lastSourceSlot)) {
                            status = "Возвращаю предмет с курсора перед поиском ресурсов.";
                        } else {
                            status = "Не хватает места в инвентаре, чтобы убрать предмет с курсора.";
                        }
                        return;
                    }
                    if (activeResourceSource == ResourceSource.PICKAXE && pickaxeMenuSettleTicks-- > 0) return;
                    if (activeResourceSource==ResourceSource.CONTAINERS
                            && !InventorySync.after(handler,beforeChestSync) && ++chestSyncWait<=12){
                        status="Жду содержимое сундука.";
                        return;
                    }
                    chestSlot = 0;
                    stage = Stage.LOOT_CHEST;
                    status = "Проверяю контейнер " + (chestIndex + 1) + "/" + chestCandidates.size();
                    if (activeResourceSource == ResourceSource.PICKAXE) lootCurrentChest(client);
                } else if (--timeout <= 0) {
                    if (activeResourceSource == ResourceSource.PICKAXE) {
                        retryPickaxe(client, "CA-PICKAXE-OPEN: сервер не открыл хранилище после Shift+ПКМ.");
                        return;
                    }
                    chestIndex++;
                    stage = Stage.SCAN_CHESTS;
                }
            }
            case LOOT_CHEST -> lootCurrentChest(client);
            case WAIT_CHEST_TRANSFER -> waitForChestTransfer(client);
            case CLOSE_CHEST -> closeCurrentChest(client);
            case WAIT_CHEST_CLOSE -> {
                if (!isContainerHandler(client.player.currentScreenHandler)) {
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
        if (!isVerifiedResourceHandler(client)) {
            if (activeResourceSource == ResourceSource.PICKAXE) {
                retryPickaxe(client, "CA-PICKAXE-MENU: хранилище изменилось или закрыто во время сбора.");
                return;
            }
            chestIndex++;
            stage = Stage.SCAN_CHESTS;
            return;
        }
        ScreenHandler handler = client.player.currentScreenHandler;
        if (allResourcesFound()) {
            containerPassReachedTarget = true;
            stage = Stage.CLOSE_CHEST;
            return;
        }

        int containerSlots = containerSlotCount(handler);
        while (chestSlot < containerSlots) {
            Slot slot = handler.getSlot(chestSlot);
            ItemStack stack = slot.getStack();
            if (!stack.isEmpty() && slot.inventory != client.player.getInventory()) {
                MissingRequirement requirement = findMissing(stack);
                if (requirement != null && requirement.remaining > 0) {
                    int take=activeResourceSource==ResourceSource.PICKAXE?stack.getCount():
                            (int)Math.min(stack.getCount(),requirement.remaining);
                    if (!hasInventorySpace(client.player, stack) || !fitsLoad(client.player,stack,take)) {
                        chestSlot++;
                        continue;
                    }
                    pendingChestStack = stack.copy();
                    inventoryCountBefore = countInPlayerInventory(client.player, pendingChestStack);
                    pendingChestCapacity = inventoryFreeFor(client.player, pendingChestStack);
                    if(take<stack.getCount()){
                        chestPortion=ChestPortion.create(client,chestSlot,containerSlots,take);
                        if(chestPortion==null){
                            // Multiple compatible partial stacks can collectively fit even if no single one can.
                            if(!fitsLoad(client.player,stack,stack.getCount())){chestSlot++;continue;}
                        }
                    }
                    if(chestPortion==null)click(client, handler, chestSlot, 0, SlotActionType.QUICK_MOVE);
                    timeout = activeResourceSource == ResourceSource.PICKAXE ? PICKAXE_TRANSFER_TIMEOUT : CONTAINER_RESPONSE_TIMEOUT_TICKS;
                    pickaxeTransferSettleTicks = activeResourceSource == ResourceSource.PICKAXE ? 1 : 0;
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
        if (!isVerifiedResourceHandler(client)) {
            if (activeResourceSource == ResourceSource.PICKAXE) {
                retryPickaxe(client, "CA-PICKAXE-MENU: хранилище изменилось при переносе.");
                return;
            }
            chestIndex++;
            stage = Stage.SCAN_CHESTS;
            return;
        }

        if (pickaxeTransferSettleTicks > 0 && --pickaxeTransferSettleTicks > 0) return;
        ScreenHandler handler = client.player.currentScreenHandler;
        long now = countInPlayerInventory(client.player, pendingChestStack);
        long moved = now - inventoryCountBefore;
        if (moved > 0) {
            pickaxeSlotRetries = 0;
            pickaxeRetryPending = false;
            chestSweepMovedTotal += moved;
            if(activeResourceSource==ResourceSource.PICKAXE)pickaxeReceived.add(RecipeStore.matchKey(pendingChestStack));
            else {
                checkAfterChest=true;
                if(chestIndex<chestCandidates.size())productiveChest=chestCandidates.get(chestIndex);
            }
            loadLog("LOAD_TAKE source="+activeResourceSource+" item="+pendingChestStack.getName().getString()+
                    " added="+moved+" held="+now+" free="+(36-occupiedInventorySlots(client.player)));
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
            if (activeResourceSource == ResourceSource.PICKAXE) lootCurrentChest(client);
            return;
        }

        if (--timeout <= 0) {
            if (activeResourceSource == ResourceSource.PICKAXE && RecipeStore.matches(handler.getSlot(chestSlot).getStack(), pendingChestStack)) {
                if (!pickaxeRetryPending) writeDiagnostic(client, "CA-PICKAXE-TRANSFER-WAIT",
                        "Предмет=" + pendingChestStack.getName().getString() + "; слот=" + chestSlot
                        + "; запрос=" + pendingChestStack.getCount() + "; вместимость=" + pendingChestCapacity
                        + "; прирост=" + moved + "; повтор=" + pickaxeSlotRetries);
                // Some virtual storage menus reject a shift transfer when the
                // entire displayed stack cannot fit. Try it once, not repeatedly.
                if (pendingChestCapacity < pendingChestStack.getCount()
                        || !hasInventorySpace(client.player, pendingChestStack)) {
                    pickaxeRetryPending = false;
                    pickaxeSlotRetries = 0;
                    chestSlot++;
                    stage = Stage.LOOT_CHEST;
                    lootCurrentChest(client);
                    return;
                }
                if (pickaxeRetryPending) {
                    pickaxeRetryPending = false;
                    stage = Stage.LOOT_CHEST;
                    return;
                }
                if (++pickaxeSlotRetries <= 2) {
                    pickaxeRetryPending = true;
                    timeout = PICKAXE_RETRY_COOLDOWN;
                    return;
                }
                retryPickaxe(client, "CA-PICKAXE-TRANSFER: сервер не подтвердил перенос после повторов.");
                return;
            }
            pickaxeSlotRetries = 0;
            chestSlot++;
            stage = Stage.LOOT_CHEST;
        }
    }

    private void closeCurrentChest(MinecraftClient client) {
        if (isVerifiedResourceHandler(client)) {
            // Snapshot only the server-synchronised container side, after
            // confirmed transfers. Never cache a pickaxe or override a pin.
            var live=client.player.currentScreenHandler;
            if(activeResourceSource==ResourceSource.CONTAINERS && boundChest(client)==null
                    && chestIndex<chestCandidates.size() && InventorySync.after(live,beforeChestSync)){
                var kinds=new java.util.HashSet<String>();
                int count=containerSlotCount(live);
                for(int id=0;id<count;id++){
                    ItemStack stack=live.getSlot(id).getStack();
                    if(!stack.isEmpty())kinds.add(RecipeStore.matchKey(stack));
                }
                supplyHistory.remember(chestCandidates.get(chestIndex),kinds,taskTicks);
            }
            client.player.closeHandledScreen();
        }
        timeout = 20;
        stage = Stage.WAIT_CHEST_CLOSE;
    }

    private boolean isContainerHandler(ScreenHandler handler) {
        // ShulkerBoxScreenHandler is a direct ScreenHandler subclass in 1.20,
        // not a GenericContainerScreenHandler. Screen-class checks therefore
        // skip its UI and leave the scanner waiting until timeout.
        return handler instanceof GenericContainerScreenHandler
                || handler instanceof ShulkerBoxScreenHandler;
    }

    private int containerSlotCount(ScreenHandler handler) {
        if (handler instanceof GenericContainerScreenHandler generic) {
            return generic.getRows() * 9;
        }
        if (handler instanceof ShulkerBoxScreenHandler) {
            // Shulker boxes have 27 storage slots followed by the player's 36.
            return Math.max(0, handler.slots.size() - 36);
        }
        return 0;
    }

    private void finishChestSearch(MinecraftClient client) {
        if (client.player == null) return;
        if (handleCapacityPressure(client)) return;
        if (activeResourceSource == ResourceSource.PICKAXE) {
            if (craftAfterPickaxe(client)) return;
            if (store.getResourceSource().followsPickaxeWithContainers() && chestSweepMovedTotal > 0
                    && pickaxeReceived.stream().anyMatch(k -> missing.containsKey(k) && missing.get(k).remaining>0)
                    && pickaxeFailures < PICKAXE_MAX_RETRIES) {
                // A productive but incomplete pass may have been a partial load.
                chestSweepMovedTotal = 0;
                pickaxeReceived.clear();
                retryPickaxe(client, "CA-PICKAXE-PARTIAL: повторяю проверку оставшихся ресурсов.");
                return;
            }
            if (store.getResourceSource().followsPickaxeWithContainers()) {
                beginContainerPhase(client);
                return;
            }
            if (chestSweepMovedTotal == 0 && pickaxeFailures < PICKAXE_MAX_RETRIES) {
                retryPickaxe(client, "CA-PICKAXE-EMPTY: не получено ресурсов за проход.");
                return;
            }
        }

        // This is the ONLY transition from an active container pass to
        // crafting/resource wait. It is called after 100% was reached or after
        // the complete candidate list was visited.
        containerPassReachedTarget = containerPassReachedTarget || allResourcesFound();
        containerPassInProgress = false;
        containerPassCompleted = true;
        if(refillingIntermediate && activeResourceSource==ResourceSource.CONTAINERS){
            refillingIntermediate=false;
            if(!canCraftOneCurrentStep(client.player)){
                if(drainingIntermediate!=null)exhaustedRefills.add(RecipeStore.signature(drainingIntermediate));
                drainingIntermediate=null;
                if(!rebuildPlanFromInventory(client))return;
                if(canCraftOneCurrentStep(client.player)){
                    stage=Stage.WAITING_FOR_TABLE;
                    status="Дополнить партию не удалось. Использую готовые материалы.";
                    return;
                }
                setMissing(missingForCurrentStep(client.player));
            }
        }
        long movedThisSweep = chestSweepMovedTotal;
        if(movedThisSweep>0)supplyPoll.reset();
        lastObservedResourceInventoryCount = countCurrentStepResourcesInInventory(client.player);

        if (collectingIntermediateOutputs) {
            // Search ready-made intermediate products only once per area/pass.
            // Repeating immediately after finding a partial amount made the task
            // wait for its 100% goal instead of crafting the available first step.
            if (movedThisSweep > 0) {
                chestSweepsWithoutProgress = 0;
                if (!rebuildPlanFromInventory(client)) return;
            }

            collectingIntermediateOutputs = false;
            chestSweepsWithoutProgress = 0;
            setMissing(missingForCurrentStep(client.player));
            lastObservedResourceInventoryCount = countCurrentStepResourcesInInventory(client.player);

            if (containerPassCompleted && canCraftOneCurrentStep(client.player)) {
                if (isContainerHandler(client.player.currentScreenHandler)) {
                    client.player.closeHandledScreen();
                    client.setScreen(null);
                }
                stage = Stage.WAITING_FOR_TABLE;
                status = containerPassReachedTarget
                        ? "Цель 100% достигнута. Начинаю этап из найденных промежуточных предметов."
                        : "Первый обход всех доступных сундуков завершён. Начинаю этап из собранного.";
                notify(client.player, status);
                return;
            }

            // Nothing is craftable yet. Back off before checking for new supplies.
            stage = Stage.WAITING_FOR_RESOURCES;
            status = boundChest(client)!=null&&activeResourceSource==ResourceSource.CONTAINERS ? boundMessage(client) :
                    "Первый обход завершён. Пока недостаточно ингредиентов. Повторю поиск. Нужно ещё "+describeMissing();
            notify(client.player, status);
            return;
        }

        if (movedThisSweep > 0) {
            chestSweepsWithoutProgress = 0;
        } else {
            chestSweepsWithoutProgress++;
        }
        setMissing(missingForCurrentStep(client.player));

        // Start a craft only AFTER this pass completed: either the 100% target
        // ended it early, or every candidate container has been visited.
        // Partial inventory is allowed here; 100% is a collection target, not
        // a hard requirement after a complete pass.
        if (containerPassCompleted && canCraftOneCurrentStep(client.player)) {
            if (isContainerHandler(client.player.currentScreenHandler)) {
                client.player.closeHandledScreen();
                client.setScreen(null);
            }
            stage = Stage.WAITING_FOR_TABLE;
            status = containerPassReachedTarget
                    ? "Цель 100% достигнута после проверки " + containerPassContainersVisited
                        + " контейнеров. Запускаю крафт из собранных ресурсов."
                    : "Первый полный обход завершён (" + containerPassContainersVisited + "/"
                        + chestCandidates.size() + " контейнеров). Запускаю крафт из всех найденных ресурсов.";
            notify(client.player, status);
            return;
        }

        // Before the first successful batch, stop after this one complete pass.
        // After a batch, the configurable retry count controls extra searches.
        if (activeResourceSource == ResourceSource.CONTAINERS && hasCompletedBatchInTask
                && chestSweepsWithoutProgress < store.getMaxContainerSweeps()) {
            stage = Stage.WAITING_FOR_RESCAN;
            timeout = POST_CRAFT_RESCAN_DELAY_TICKS;
            status = "После партии — дополнительный обход "
                    + (chestSweepsWithoutProgress + 1) + "/" + store.getMaxContainerSweeps()
                    + " после короткой паузы.";
            notify(client.player, status);
            return;
        }

        stage = Stage.WAITING_FOR_RESOURCES;
        status = boundChest(client)!=null&&activeResourceSource==ResourceSource.CONTAINERS ? boundMessage(client) : movedThisSweep > 0
                ? "Часть ресурсов собрана. Повторю поиск. Нужно ещё "+describeMissing()
                : "Повторю поиск автоматически. Не хватает "+describeMissing();
        if (activeResourceSource == ResourceSource.PICKAXE) {
            status = "В хранилище кирки недостаточно ресурсов или сервер не поддерживает перенос Shift+ЛКМ. Задача сохранена.";
            writeDiagnostic(client, "CA-PICKAXE-RESOURCES", status);
        }
        notify(client.player, status);
    }

    private String boundMessage(MinecraftClient client){
        var pins=boundChests(client);
        long reachable=pins.stream().filter(p->validSupply(client,p)).count();
        return "Доступно сундуков "+reachable+"/"+pins.size()+
                (reachable>0?" • нужно "+describeMissing():" • подойди ближе")+". Повторю проверку.";
    }

    private List<BlockPos> boundChests(MinecraftClient client){
        return store.craftChests(StorageConfig.scope(client),selectedTargetRecipe);
    }

    private BlockPos boundChest(MinecraftClient client){
        return store.craftChest(StorageConfig.scope(client),selectedTargetRecipe);
    }

    public static boolean validSupply(MinecraftClient client,BlockPos pos){
        return knownSupply(client,pos,5)||(knownSupply(client,pos,7)
                &&WarehouseWalk.visible(client,client.player.getEyePos(),pos)!=null);
    }
    private static boolean knownSupply(MinecraftClient client,BlockPos pos,int radius){
        if(client.player==null||client.world==null||!client.world.isChunkLoaded(pos)
                ||client.player.squaredDistanceTo(Vec3d.ofCenter(pos))>radius*radius
                ||!StorageAssistant.container(client,pos)||!(client.world.getBlockEntity(pos) instanceof Inventory))return false;
        String farmScope=StorageConfig.scope(client);
        var farmConfig=com.example.craftassistant.CraftAssistantClient.FARM.config();
        if(farmConfig.reserved(farmScope,pos))return false;
        var other=StorageAssistant.otherChestHalf(client,pos);
        return other==null||!farmConfig.reserved(farmScope,other);
    }

    private List<BlockPos> findNearbyContainers(MinecraftClient client,int radius){
        var bound=boundChests(client);
        if(!bound.isEmpty()){
            List<BlockPos> chosen=new ArrayList<>();
            for(var pos:bound)if(knownSupply(client,pos,32) && !chosen.contains(StorageAssistant.otherChestHalf(client,pos)))
                chosen.add(pos);
            return supplyHistory.pinned(chosen,taskTicks);
        }
        var choices=supplyChoices(client,radius);
        var wanted=new java.util.HashSet<String>();
        missing.forEach((key,req)->{if(req.remaining>0)wanted.add(key);});
        return supplyHistory.order(choices,wanted,taskTicks);
    }

    public static List<BlockPos> supplyChoices(MinecraftClient client,int radius){
        List<BlockPos> found=new ArrayList<>();
        if(client.player==null||client.world==null)return found;
        var center=client.player.getBlockPos();
        int r=Math.max(1,Math.min(5,radius));
        for(var cursor:BlockPos.iterate(center.add(-r,-r,-r),center.add(r,r,r))){
            if(cursor.getSquaredDistance(center)>r*r||!validSupply(client,cursor))continue;
            var other=StorageAssistant.otherChestHalf(client,cursor);
            if(other==null||!found.contains(other))found.add(cursor.toImmutable());
        }
        var looked=client.crosshairTarget instanceof BlockHitResult hit?hit.getBlockPos():null;
        found.sort(Comparator.comparingDouble(pos->pos.equals(looked)?-1:client.player.squaredDistanceTo(Vec3d.ofCenter(pos))));
        return found;
    }

    private void prepareBatch(MinecraftClient client, CraftingScreenHandler handler) {
        if (stepIndex >= plan.size()) {
            complete(client);
            return;
        }
        if (!gridIsEmpty(handler) || !handler.getCursorStack().isEmpty()) {
            if (handler == clearedTable && handler.getCursorStack().isEmpty()
                    && matchesPendingInputs(handler,plan.get(stepIndex).recipe())) {
                recoverManualGrid(client, "CA-GRID-LATE: сервер вернул ингредиент после очистки.");
                return;
            }
            if(recoverPreviousGrid(handler))return;
            fail(client, "Сетка верстака или курсор не пусты. Остановка для сохранности предметов.");
            return;
        }

        clearedTable = null;
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        if (!placeOnly && !quickInventoryOnly && selectedTargetRecipe != null
                && !RecipeStore.matches(recipe.output(), selectedTargetRecipe.output())) drainingIntermediate = recipe;
        Map<String, Long> perCraft = requirementsPerCraft(recipe);
        long availableCapacity = MAX_BATCH_CRAFTS;

        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            Slot target = handler.getSlot(currentGridStart + ingredient.gridPosition());
            int perSlot = Math.max(1, ingredient.stack().getCount());
            availableCapacity = Math.min(availableCapacity,
                    target.getMaxItemCount(ingredient.stack()) / perSlot);
        }

        for (Map.Entry<String, Long> requirement : perCraft.entrySet()) {
            long available = countInPlayerInventory(client.player,
                    stackForRequirement(recipe, requirement.getKey()));
            availableCapacity = Math.min(availableCapacity, available / requirement.getValue());
        }

        long unrestricted=availableCapacity;
        ItemStack output=recipe.output();
        if(!placeOnly && output.getCount()>1 && availableCapacity>0){
            int room=inventoryFreeFor(client.player,output);
            if(drainingIntermediate!=null && room>=2*output.getMaxCount())room-=output.getMaxCount();
            availableCapacity=Math.min(availableCapacity,room/output.getCount());
            if(availableCapacity==0){
                inventoryResumeGate.reset(inventorySnapshot(client.player));
                stage=Stage.WAITING_FOR_INVENTORY_SPACE;
                status="Освободи место для результата «"+recipe.label()+"».";
                notify(client.player,status);
                return;
            }
        }
        long batch = Math.min(availableCapacity, recoveryBatchLimit);
        nativePossibleBatch = availableCapacity;

        if (batch < 1) {
            if (quickInventoryOnly) { complete(client); return; }
            if (placeOnly) { fail(client, "Недостаточно ингредиентов для заполнения сетки из инвентаря."); return; }
            setMissing(missingForCurrentStep(client.player));
            beginChestSearch(client);
            return;
        }

        // Bulk crafting: the requested target is a minimum. A verified native
        // full grid is preferred even if its output exceeds the remainder.
        boolean customId = recipe.recipeId().contains(":") && !recipe.recipeId().startsWith("minecraft:");
        if (unrestricted==availableCapacity && !customId && !recipeBookDisabledForStep && !limitedNativeRecipes.contains(RecipeStore.signature(recipe))) {
            Optional<Recipe<?>> serverRecipe = RecipeBookBridge.resolve(
                    client, handler, recipe, store);
            if (recoveryBatchLimit == MAX_BATCH_CRAFTS && serverRecipe.isPresent() && RecipeBookBridge.canUseNativeBook(client, serverRecipe.get(), recipe)) {
                pendingRecipeBookRecipe = serverRecipe.get();
                currentBatchCrafts = batch;
                completedBatchCrafts = 0;
                cleanupQueued = false;
                currentBatchUsesRecipeBook = true;
                recipeBookWaitTicks = 0;
                timeout = RECIPE_BOOK_FILL_TIMEOUT_TICKS;
                boolean fillAll = true;
                client.interactionManager.clickRecipe(handler.syncId, pendingRecipeBookRecipe, fillAll);
                stage = Stage.WAIT_RECIPE_BOOK_FILL;
                status = "Запрашиваю максимальное заполнение через книгу рецептов: "
                        + pendingRecipeBookRecipe.getId() + ".";
                return;
            }
        }

        currentBatchCrafts = batch;
        completedBatchCrafts = 0;
        cleanupQueued = false;

        List<GridAllocation.Source> sources = new ArrayList<>();
        List<GridAllocation.Cell> cells = new ArrayList<>();
        for (int slotId = 10; slotId <= 45; slotId++) {
            Slot source = handler.getSlot(slotId);
            ItemStack stack = source.getStack();
            if (source.inventory == client.player.getInventory()
                    && source.getIndex() >= 0 && source.getIndex() < 36 && !stack.isEmpty()) {
                sources.add(new GridAllocation.Source(slotId, RecipeStore.matchKey(stack),
                        RecipeStore.fingerprint(stack), stack.getCount()));
            }
        }
        for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
            int targetSlot = currentGridStart + ingredient.gridPosition();
            ItemStack stack = ingredient.stack();
            cells.add(new GridAllocation.Cell(targetSlot, RecipeStore.matchKey(stack),
                    RecipeStore.fingerprint(stack), stack.getCount(),
                    handler.getSlot(targetSlot).getMaxItemCount(stack)));
        }
        GridAllocation.Plan allocation = GridAllocation.allocate(sources, cells, (int) batch,
                !dragDisabledRecipes.contains(RecipeStore.signature(recipe)));
        if (allocation.crafts() < 1) {
            fail(client, "CA-GRID-ALLOCATION: ингредиенты подходят по названию, но нельзя безопасно объединить их в ячейках.");
            return;
        }
        queueAllocation(client, handler, recipe, allocation);
    }

    private void queueAllocation(MinecraftClient client, CraftingScreenHandler handler,
                                 RecipeDefinition recipe, GridAllocation.Plan allocation) {
        gridRetries.newSequence();
        currentBatchCrafts = allocation.crafts();
        long batch = currentBatchCrafts;
        currentBatchUsesRecipeBook = false;
        pendingRecipeBookRecipe = null;
        Map<Integer, List<Portion>> transfers = new LinkedHashMap<>();
        for (GridAllocation.Move move : allocation.moves()) {
            transfers.computeIfAbsent(move.sourceSlot(), ignored -> new ArrayList<>())
                    .add(new Portion(move.targetSlot(), move.count()));
        }

        Map<Integer, Integer> plannedGridCounts = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Portion>> transfer : transfers.entrySet()) {
            int sourceSlot = transfer.getKey();
            ItemStack sourceStack = handler.getSlot(sourceSlot).getStack();
            int remainingInSource = sourceStack.getCount();
            List<Portion> portions = new ArrayList<>(transfer.getValue());
            long totalToMove = portions.stream().mapToLong(Portion::count).sum();
            if (totalToMove <= 0 || totalToMove > remainingInSource) {
                fail(client, "CA-GRID-ALLOCATION: неверное распределение количества.");
                return;
            }
            List<StackTransferPlan.Target> destinations = new ArrayList<>();
            for (Portion portion : portions) {
                int present = plannedGridCounts.getOrDefault(portion.targetSlot(), handler.getSlot(portion.targetSlot()).getStack().getCount());
                int limit = handler.getSlot(portion.targetSlot()).getMaxItemCount(sourceStack);
                destinations.add(new StackTransferPlan.Target(portion.targetSlot(), present, limit, portion.count()));
                plannedGridCounts.put(portion.targetSlot(), present + portion.count());
            }
            try {
                var transferPlan=MixedDragPlan.choose(remainingInSource,sourceStack.getMaxCount(),destinations,
                        !dragDisabledRecipes.contains(RecipeStore.signature(recipe)));
                if(transferPlan.mode()>=0){
                    actions.addLast(new ClickAction(sourceSlot,0,SlotActionType.PICKUP,true));
                    actions.addLast(new ClickAction(-999,transferPlan.mode(),SlotActionType.QUICK_CRAFT,false,transferPlan.slots()));
                    if(!transferPlan.extras().isEmpty())
                        actions.addLast(new ClickAction(-999,1,SlotActionType.QUICK_CRAFT,false,transferPlan.extras()));
                    if(transferPlan.returnCursor())actions.addLast(new ClickAction(sourceSlot,0,SlotActionType.PICKUP,true));
                }
                for(StackTransferPlan.Click operation:transferPlan.rest()){
                    actions.addLast(new ClickAction(operation.source()?sourceSlot:operation.slot(),
                        operation.button(),SlotActionType.PICKUP,operation.source()));
                }
            } catch (IllegalArgumentException | IllegalStateException exception) {
                fail(client, "CA-GRID-ALLOCATION: безопасная последовательность кликов не найдена.");
                return;
            }
        }

        if (actions.isEmpty() && !SavedRecipeGrid.exactBatch(handler, recipe, currentGridStart, batch)) {
            fail(client, "Не удалось подготовить ингредиенты для крафта.");
            return;
        }

        loadLog("CRAFT_GRID recipe="+recipe.label()+" batch="+batch+" actions="+actions.size()
                +" drags="+actions.stream().filter(a->a.type()==SlotActionType.QUICK_CRAFT).count()
                +" recovery="+manualRecoveryAttempts+" pacing="+pacingTicks);
        // This is a locally recorded server recipe, not necessarily registered
        // in Minecraft's vanilla recipe manager. Confirm our saved 3x3 pattern
        // against the live handler before waiting for the server output.
        fastLocalGridFillActions = !currentBatchUsesRecipeBook;
        if (fastLocalGridFillActions) {
            actionCooldownTicks = 0;
            manualHandler = handler;
            expectedManualSlots.clear();
            for (ClickAction action : actions) {
                if (action.slot() >= 0) expectedManualSlots.putIfAbsent(action.slot(), handler.getSlot(action.slot()).getStack().copy());
                for (int slot : action.dragSlots()) expectedManualSlots.putIfAbsent(slot,handler.getSlot(slot).getStack().copy());
            }
            for (int i = 0; i < 9; i++) expectedManualSlots.putIfAbsent(currentGridStart + i, handler.getSlot(currentGridStart + i).getStack().copy());
            expectedManualCursor = handler.getCursorStack().copy();
            gridStableTicks = 0;
        }
        stage = Stage.WAIT_GRID_CONFIRM;
        timeout = SAVED_GRID_CONFIRM_TIMEOUT_TICKS;
        resultWaitRetries = 0;
        resultWaitTicks = 0;
        status = "Локальная книга: автоматически заполняю сетку 3×3 для партии "
                + batch + " крафтов. Проверяю раскладку.";
    }

    /** Some server menus already placed the drag remainder into the first
     * cell (8,7,...,7). Consume exactly the planned next action only if its
     * predicted post-state matches every tracked slot and the cursor. */
    private boolean acceptDragRemainder(MinecraftClient client) {
        if(client.player==null || lastManualAction==null || lastManualAction.type()!=SlotActionType.QUICK_CRAFT
                || !(client.currentScreen instanceof CraftingScreen)
                || client.player.currentScreenHandler!=manualHandler || actions.isEmpty()
                || expectedManualCursor.isEmpty())return false;
        ClickAction next=actions.peekFirst();
        if(next.sourceSlot() || (next.type()!=SlotActionType.QUICK_CRAFT
                && (next.slot()<currentGridStart || next.slot()>=currentGridStart+currentGridSize)))return false;
        var saved=new LinkedHashMap<>(expectedManualSlots);
        var cursor=expectedManualCursor;
        if(predictManualClick(next) && ItemStack.areEqual(expectedManualCursor,manualHandler.getCursorStack())
                && expectedManualSlots.entrySet().stream().allMatch(entry->
                   ItemStack.areEqual(entry.getValue(),manualHandler.getSlot(entry.getKey()).getStack()))){
            actions.removeFirst();
            lastManualAction=null;
            manualMismatchTicks=gridStableTicks=0;
            actionCooldownTicks=Math.max(1,currentActionDelayTicks());
            if(actions.isEmpty())fastLocalGridFillActions=false;
            loadLog("CRAFT_GRID_SYNC alreadyApplied="+next+" queued="+actions.size());
            return true;
        }
        expectedManualSlots.clear();
        expectedManualSlots.putAll(saved);
        expectedManualCursor=cursor;
        return false;
    }

    /** Only replay if the entire observed transaction reverted to its pre-click state. */
    private boolean retryRejectedClick(MinecraftClient client) {
        if (lastManualAction == null || !(client.currentScreen instanceof CraftingScreen)
                || client.player.currentScreenHandler != manualHandler
                || !ItemStack.areEqual(beforeCursor, manualHandler.getCursorStack())) return false;
        for(var entry:beforeClick.entrySet())
            if(!ItemStack.areEqual(entry.getValue(),manualHandler.getSlot(entry.getKey()).getStack()))return false;
        if(!gridRetries.allow(actions.size()))return false;
        writeDiagnostic(client,"CA-GRID-REPLAY","Откат одного действия " + lastManualAction
                + " · повтор " + (++replayCount));
        actions.addFirst(lastManualAction);
        expectedManualSlots.clear();
        expectedManualSlots.putAll(beforeClick);
        expectedManualCursor = beforeCursor;
        lastManualAction = null;
        manualMismatchTicks = gridStableTicks = 0;
        pacingTicks = Math.min(4, pacingTicks + 2);
        actionCooldownTicks = pacingTicks;
        fastLocalGridFillActions = true;
        status = "Сервер откатил клик. Повторяю только его.";
        return true;
    }

    private boolean repairInPlace(MinecraftClient client,CraftingScreenHandler handler) {
        if (handler != repairTable || stepIndex >= plan.size()) return false;
        RecipeDefinition recipe=plan.get(stepIndex).recipe();
        if (!matchesPendingInputs(handler,recipe)) return false;
        var cells=new ArrayList<GridRepair.Cell>();
        var inventory=new LinkedHashMap<Integer,Integer>();
        for (var ingredient:recipe.ingredients()) {
            int id=currentGridStart+ingredient.gridPosition();
            Slot slot=handler.getSlot(id);
            cells.add(new GridRepair.Cell(id, ingredient.stack().getCount(),
                    slot.getMaxItemCount(ingredient.stack()),slot.getStack().getCount()));
        }
        for(int id=10;id<=45;id++){
            Slot slot=handler.getSlot(id);
            if(slot.inventory==client.player.getInventory() && slot.getIndex()>=0 && slot.getIndex()<36)
                inventory.put(id,slot.getStack().getCount());
        }
        var variants=new LinkedHashMap<Integer,ItemStack>();
        var allocation=GridRepair.plan(cells,inventory,currentBatchCrafts,(from,to)->{
            Slot src=handler.getSlot(from), dest=handler.getSlot(to);
            ItemStack stack=src.getStack();
            if(stack.isEmpty() || !src.canTakeItems(client.player) || !dest.canInsert(stack))return false;
            if(inventory.containsKey(to))return dest.getStack().isEmpty() && dest.getMaxItemCount(stack)>=stack.getCount();
            if(!RecipeStore.matches(stack,SavedRecipeGrid.expectedAt(recipe,to-currentGridStart)))return false;
            var previous=variants.getOrDefault(to,dest.getStack());
            if(!previous.isEmpty() && !ItemStack.canCombine(stack,previous))return false;
            variants.put(to,stack);
            return true;
        },manualRecoveryAttempts>0);
        if(allocation.crafts()<1)return false;
        writeDiagnostic(client,"CA-GRID-REPAIR","Сохраняю сетку: партия " + allocation.crafts()
                + ", переносов " + allocation.moves().size() + ", интервал " + pacingTicks);
        queueAllocation(client,handler,recipe,allocation);
        return true;
    }

    private void recoverManualGrid(MinecraftClient client, String reason) {
        boolean corrected=reason.startsWith("CA-GRID-DESYNC");
        repairTable = corrected ? manualHandler : null;
        if(corrected && client.player!=null && repairTable instanceof CraftingScreenHandler table
                && table==client.player.currentScreenHandler && stepIndex<plan.size()){
            RecipeDefinition recipe=plan.get(stepIndex).recipe();
            if(matchesPendingInputs(table,recipe)){
                int filled=0;
                for(var ingredient:recipe.ingredients()){
                    int count=table.getSlot(currentGridStart+ingredient.gridPosition()).getStack().getCount();
                    filled+=Math.min(count,(int)currentBatchCrafts*ingredient.stack().getCount());
                }
                // Do not count distinct, successful advances of the same grid
                // as consecutive failures. Alternating two states is not progress.
                if(gridRetries.advanced(filled))manualRecoveryAttempts=0;
            }
        }
        writeDiagnostic(client, "CA-GRID-RECOVERY", reason + " · действие " + lastManualAction);
        pacingTicks = Math.min(4, pacingTicks + 2);
        if(lastManualAction!=null && lastManualAction.type()==SlotActionType.QUICK_CRAFT && stepIndex<plan.size())
        {
            dragDisabledRecipes.add(RecipeStore.signature(plan.get(stepIndex).recipe()));
            dragFallbackBatches.remove(RecipeStore.signature(plan.get(stepIndex).recipe()));
        }
        if (++manualRecoveryAttempts >= 3 || reason.startsWith("CA-GRID-EMPTY")) recoveryBatchLimit = Math.max(1,(int)Math.min(recoveryBatchLimit,currentBatchCrafts/2));
        if (manualRecoveryAttempts > MAX_MANUAL_RECOVERIES) {
            // Only a transient mismatch BEFORE collection can be retried.
            // Repeated invalid recipes and ambiguous result transfers still stop.
            if (!corrected) {
                fail(client, reason + " Повторная безопасная раскладка не удалась.");
                return;
            }
            manualRecoveryAttempts=MAX_MANUAL_RECOVERIES;
        }
        actions.clear();
        fastLocalGridFillActions = false;
        clearManualClickState();
        stage = Stage.RECOVER_MANUAL_GRID;
        timeout = repairTable != null ? (manualRecoveryAttempts==1?3:15) : 20;
        if(manualRecoveryAttempts>=3 && corrected && currentBatchCrafts>recoveryBatchLimit)
            repairTable=null; // restart with fewer units only after repeated stalls
        if(manualRecoveryAttempts==MAX_MANUAL_RECOVERIES)timeout=200;
        actionCooldownTicks = 0;
        status = "Сервер скорректировал раскладку. Пересчитываю остаток (" +
                manualRecoveryAttempts + "/" + MAX_MANUAL_RECOVERIES + ").";
        notify(client.player, status);
    }

    private boolean recoverPreviousGrid(CraftingScreenHandler handler){
        if(previousTable!=handler || previousGrid==null || lateReturns>=3 || gridIsEmpty(handler)
                || !handler.getCursorStack().isEmpty() || !matchesPendingInputs(handler,previousGrid))return false;
        var result=handler.getSlot(currentResultSlot).getStack();
        if(!result.isEmpty() && (!RecipeStore.matches(result,previousGrid.output())
                || result.getCount()!=previousGrid.output().getCount()))return false;
        lateReturns++;
        loadLog("LATE_GRID_RETURN recipe="+previousGrid.label()+" retry="+lateReturns);
        actions.clear();
        clearManualClickState();
        repairTable=null;
        recountAfterClear=true;
        resetGridClearRetry();
        queueGridCleanup(handler);
        stage=Stage.WAIT_RECIPE_BOOK_CLEAR;
        status="Сервер вернул предыдущую сетку. Возвращаю материалы и пересчитываю заказ.";
        return true;
    }

    private void tickManualRecovery(MinecraftClient client) {
        if (--timeout > 0) return;
        ScreenHandler live = client.player.currentScreenHandler;
        if (!(client.currentScreen instanceof CraftingScreen)
                || !(live instanceof CraftingScreenHandler handler)
                || (repairTable != null && repairTable != live)) {
            repairTable = null;
            stage = Stage.WAITING_FOR_TABLE;
            return;
        }
        if (!live.getCursorStack().isEmpty()) {
            if (!tryReturnCursorToInventory(client, live, lastSourceSlot)) {
                status = "Освободи место в инвентаре для предмета на курсоре.";
            }
            timeout = MANUAL_SETTLE_TICKS;
            return;
        }
        if(stepIndex>=plan.size() || !matchesPendingInputs(handler,plan.get(stepIndex).recipe())){
            if(recoverPreviousGrid(handler))return;
            fail(client,"В сетке появились посторонние предметы. Остановил крафт, чтобы их не перемещать.");
            return;
        }
        if (repairInPlace(client, handler)) return;
        repairTable = null;
        queueGridCleanup(handler);
        recipeBookWaitTicks = 0;
        stage = Stage.WAIT_RECIPE_BOOK_CLEAR;
    }

    private String describeManualMismatch(ScreenHandler handler) {
        if (handler != manualHandler) return "обработчик верстака изменился";
        if (!ItemStack.areEqual(expectedManualCursor, handler.getCursorStack()))
            return "курсор ожидался " + expectedManualCursor + ", получен " + handler.getCursorStack();
        for (var entry : expectedManualSlots.entrySet()) {
            ItemStack actual = handler.getSlot(entry.getKey()).getStack();
            if (!ItemStack.areEqual(entry.getValue(), actual))
                return "слот " + entry.getKey() + ": ожидался " + entry.getValue() + ", получен " + actual
                        + "; тип/название совпадают=" + RecipeStore.matches(entry.getValue(), actual);
        }
        return "состояние изменилось";
    }

    /** Checks the observed client state; it is not a server acknowledgement. */
    private boolean verifyManualClickState(ScreenHandler handler) {
        if (handler != manualHandler || !sameObservedStack(expectedManualCursor, handler.getCursorStack())) return false;
        for (Map.Entry<Integer, ItemStack> entry : expectedManualSlots.entrySet()) {
            if (!sameObservedStack(entry.getValue(), handler.getSlot(entry.getKey()).getStack())) return false;
        }
        // Keep exact live NBT for the next vanilla canCombine check. The logical
        // identity policy does not grant permission to merge unlike stacks.
        expectedManualCursor = handler.getCursorStack().copy();
        for (Map.Entry<Integer, ItemStack> entry : expectedManualSlots.entrySet())
            entry.setValue(handler.getSlot(entry.getKey()).getStack().copy());
        return true;
    }

    private static boolean sameObservedStack(ItemStack expected, ItemStack actual) {
        return ItemStack.areEqual(expected, actual) ||
                (!expected.isEmpty() && !actual.isEmpty() && expected.getCount() == actual.getCount()
                        && RecipeStore.matches(expected, actual));
    }

    /** Simulate only safe PICKUP operations, never an incompatible stack swap. */
    private boolean predictManualClick(ClickAction action) {
        if (action.type() == SlotActionType.QUICK_CRAFT) {
            ItemStack cursor = expectedManualCursor.copy();
            int n=action.dragSlots().size();
            if(n<2 || cursor.getCount()<n) return false;
            int share=action.button()==1 ? 1 : cursor.getCount()/n;
            for(int id:action.dragSlots()) {
                ItemStack slot=expectedManualSlots.get(id);
                Slot live=manualHandler.getSlot(id);
                if(slot==null || !live.canInsert(cursor) || (!slot.isEmpty()&&!ItemStack.canCombine(slot,cursor))
                        || slot.getCount()+share>live.getMaxItemCount(cursor)) return false;
            }
            for(int id:action.dragSlots()) {
                ItemStack slot=expectedManualSlots.get(id).copy();
                if(slot.isEmpty()) slot=cursor.split(share);
                else { slot.increment(share); cursor.decrement(share); }
                expectedManualSlots.put(id,slot);
            }
            expectedManualCursor=cursor.isEmpty()?ItemStack.EMPTY:cursor;
            return true;
        }
        if (action.type() != SlotActionType.PICKUP || (action.button() != 0 && action.button() != 1)) return false;
        ItemStack slot = expectedManualSlots.get(action.slot()).copy();
        ItemStack cursor = expectedManualCursor.copy();
        Slot live = manualHandler.getSlot(action.slot());
        boolean right = action.button() == 1;
        if (cursor.isEmpty()) {
            if (slot.isEmpty()) return false;
            int count = right ? (slot.getCount() + 1) / 2 : slot.getCount();
            cursor = slot.split(count);
        } else {
            if (!live.canInsert(cursor) || (!slot.isEmpty() && !ItemStack.canCombine(slot, cursor))) return false;
            int capacity = Math.min(cursor.getMaxCount(), live.getMaxItemCount(cursor)) - slot.getCount();
            int count = Math.min(capacity, right ? 1 : cursor.getCount());
            if (count <= 0) return false;
            if (slot.isEmpty()) slot = cursor.split(count);
            else { slot.increment(count); cursor.decrement(count); }
        }
        expectedManualSlots.put(action.slot(), slot.isEmpty() ? ItemStack.EMPTY : slot);
        expectedManualCursor = cursor.isEmpty() ? ItemStack.EMPTY : cursor;
        return true;
    }

    private void clearManualClickState() {
        manualHandler = null;
        beforeClick = Map.of();
        beforeCursor = ItemStack.EMPTY;
        lastManualAction=null;
        expectedManualSlots.clear();
        expectedManualCursor = ItemStack.EMPTY;
        gridStableTicks = 0;
        manualMismatchTicks = 0;
    }

    private void waitForRecipeBookFill(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();

        if (pendingRecipeBookRecipe != null
                && RecipeBookBridge.gridMatchesInputs(pendingRecipeBookRecipe, client, handler)) {
            long filledCrafts = RecipeBookBridge.craftsAvailableInGrid(
                    pendingRecipeBookRecipe, recipe, handler, currentGridStart);
            if (filledCrafts > MAX_BATCH_CRAFTS) {
                // The physical grid limit is still enforced. Exceeding only
                // the requested remainder is allowed for mass crafting.
                recipeBookDisabledForStep = true;
                currentBatchUsesRecipeBook = false;
                pendingRecipeBookRecipe = null;
                queueGridCleanup(handler);
                recipeBookWaitTicks = 0;
                stage = Stage.WAIT_RECIPE_BOOK_CLEAR;
                status = "Книга рецептов сообщила невозможный размер партии. Возвращаю ингредиенты.";
                return;
            }
            if (BatchPolicy.preferLocalBulk(filledCrafts, nativePossibleBatch)) {
                // Wait briefly for a staged native fill before judging it limited.
                if (++recipeBookWaitTicks < 6) return;
                limitedNativeRecipes.add(RecipeStore.signature(recipe));
                recipeBookDisabledForStep = true;
                currentBatchUsesRecipeBook = false;
                pendingRecipeBookRecipe = null;
                queueGridCleanup(handler);
                recipeBookWaitTicks = 0;
                stage = Stage.WAIT_RECIPE_BOOK_CLEAR;
                status = "Серверная книга заполняет только один крафт. Перехожу на массовую локальную раскладку.";
                return;
            }
            if (BatchPolicy.validNativeBatch(filledCrafts)) {
                currentBatchCrafts = filledCrafts;
                resultWaitTicks = 0;
                resultWaitRetries = 0;
                timeout = RECIPE_BOOK_RESULT_TIMEOUT_TICKS;
                stage = Stage.WAIT_RESULT;
                status = "Книга рецептов разложила " + currentBatchCrafts
                        + " крафтов. Ожидаю серверный результат.";
                return;
            }
        }

        if (++recipeBookWaitTicks < RECIPE_BOOK_FILL_TIMEOUT_TICKS) return;

        limitedNativeRecipes.add(RecipeStore.signature(recipe));
        writeDiagnostic(client, "CA-RECIPEBOOK-FILL",
                "Сервер не заполнил сетку по recipe-book ID "
                        + (pendingRecipeBookRecipe == null ? "unknown" : pendingRecipeBookRecipe.getId()));

        if (gridIsEmpty(handler)) {
            recipeBookDisabledForStep = true;
            currentBatchUsesRecipeBook = false;
            pendingRecipeBookRecipe = null;
            clearStableTicks = 0;
            stage = Stage.WAIT_RECIPE_BOOK_CLEAR;
            status = "Книга рецептов не ответила. Пробую запасную ручную раскладку.";
            return;
        }

        recipeBookDisabledForStep = true;
        currentBatchUsesRecipeBook = false;
        pendingRecipeBookRecipe = null;
        queueGridCleanup(handler);
        recipeBookWaitTicks = 0;
        stage = Stage.WAIT_RECIPE_BOOK_CLEAR;
        status = "Серверная книга заполнила сетку частично. Возвращаю ингредиенты для локальной раскладки.";
    }

    private boolean matchesPendingInputs(CraftingScreenHandler handler, RecipeDefinition recipe) {
        for(int pos=0;pos<9;pos++){
            var stack=handler.getSlot(currentGridStart+pos).getStack();
            if(stack.isEmpty())continue;
            var expected=SavedRecipeGrid.expectedAt(recipe,pos);
            if(expected.isEmpty() || !RecipeStore.matches(expected,stack))return false;
        }
        return true;
    }

    private void waitForRecipeBookClear(MinecraftClient client, CraftingScreenHandler handler) {
        if (!actions.isEmpty()) return;
        if (!handler.getCursorStack().isEmpty()) {
            clearStableTicks = 0;
            if (!tryReturnCursorToInventory(client, handler, lastSourceSlot)) {
                status = "Освобождаю курсор после отмены заполнения. Нужен свободный слот инвентаря.";
            }
            return;
        }
        clearStableTicks = BatchPolicy.stableClearTicks(clearStableTicks, gridIsEmpty(handler));
        if (clearStableTicks > 0) {
            if (!BatchPolicy.clearConfirmed(clearStableTicks)) return;
            clearedTable = handler;
            resetGridClearRetry();
            cleanupQueued = false;
            stage = Stage.PLACE_INPUTS;
            if(reopenAfterClear){
                reopenAfterClear=false;
                clearedTable=null;
                client.player.closeHandledScreen();
                tableOpenCooldown=Math.min(400,20 << Math.min(5,emptyTableRetries-1));
                stage=Stage.WAITING_FOR_TABLE;
                status="Открываю верстак заново через "+tableOpenCooldown/20+" сек. Попытка "+emptyTableRetries;
                return;
            }
            if(recountAfterClear){
                recountAfterClear=false;
                drainingIntermediate=null;
                if(!rebuildPlanFromInventory(client))return;
            }
            status = "Сетка очищена. Заполняю сохранённую схему вручную.";
            return;
        }
        retryGridClear(client, handler);
    }

    private void resetGridClearRetry() {
        clearStableTicks = 0;
        clearSlot = -1;
        clearAttempts = 0;
        clearWait = 0;
        clearPrevious = ItemStack.EMPTY;
    }

    /** A rejected shift-click is not evidence that the slot is empty. */
    private void retryGridClear(MinecraftClient client, CraftingScreenHandler handler) {
        if (clearWait > 0 && --clearWait > 0) return;
        int slotId = -1;
        for (int i = 0; i < currentGridSize; i++) {
            if (!handler.getSlot(currentGridStart + i).getStack().isEmpty()) {
                slotId = currentGridStart + i;
                break;
            }
        }
        if (slotId < 0 || !handler.getCursorStack().isEmpty()) return;
        ItemStack stack = handler.getSlot(slotId).getStack();
        if (clearSlot != slotId || !ItemStack.areEqual(clearPrevious, stack)) {
            clearAttempts = 0;
            clearSlot = slotId;
        }
        if (!hasInventorySpace(client.player, stack)) {
            status = "Пауза: освободи место для ингредиентов в сетке.";
            clearWait = 10;
            return;
        }
        clearPrevious = stack.copy();
        if (++clearAttempts > MAX_MANUAL_RECOVERIES) {
            writeDiagnostic(client, "CA-RECIPEBOOK-CLEAR", "Слот " + slotId + " не очистился после повторов.");
            status = "Сервер не подтвердил очистку. Задача сохранена; повтор через 3 секунды.";
            clearAttempts = 0;
            clearWait = 60;
            return;
        }
        // First prefer shift transfer; if the server rejects it, pick up the
        // stack and let the existing cursor-return path put it into inventory.
        click(client, handler, slotId, 0,
                clearAttempts % 3 == 0 ? SlotActionType.PICKUP : SlotActionType.QUICK_MOVE);
        clearWait = 4;
        status = "Возвращаю ингредиент из ячейки " + slotId + ". Попытка " + clearAttempts + ".";

    }

    /** Only before any output click. Clear via observed slot transfers so closing
     * the table cannot drop a grid of ingredients into a full inventory. */
    private void reopenSilentTable(CraftingScreenHandler handler){
        emptyTableRetries=Math.min(1000000,emptyTableRetries+1);
        loadLog("CRAFT_TABLE_RETRY sync="+handler.syncId+" attempt="+emptyTableRetries+
                " recipe="+plan.get(stepIndex).recipe().label()+" batch="+currentBatchCrafts);
        actions.clear();
        fastLocalGridFillActions=false;
        clearManualClickState();
        repairTable=null;
        previousTable=null;
        pendingRecipeBookRecipe=null;
        currentBatchUsesRecipeBook=false;
        manualRecoveryAttempts=replayCount=pacingTicks=0;
        recoveryBatchLimit=MAX_BATCH_CRAFTS;
        gridRetries.reset();
        resetGridClearRetry();
        reopenAfterClear=true;
        stage=Stage.WAIT_RECIPE_BOOK_CLEAR;
        status="Нет результата. Возвращаю материалы перед повторным открытием верстака.";
    }

    private void waitForSavedGridConfirmation(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        SavedRecipeGrid.Inspection inspection =
                SavedRecipeGrid.inspect(handler, recipe, currentGridStart);

        if (!inspection.matches() || !SavedRecipeGrid.exactBatch(handler, recipe, currentGridStart, currentBatchCrafts)) {
            gridStableTicks = 0;
            if (--timeout <= 0) {
                String details = "Сохранённая сетка 3×3 не совпала после раскладки: " + inspection.message();
                writeDiagnostic(client, "CA-LOCAL-GRID-MISMATCH", details);
                recoverManualGrid(client, details);
            } else {
                status = "Сверяю сетку 3×3: " + inspection.message();
            }
            return;
        }

        if (++gridStableTicks < 3) return;
        ItemStack shown = handler.getSlot(currentResultSlot).getStack();
        if (!shown.isEmpty()) {
            if (RecipeStore.matches(shown, recipe.output()) && shown.getCount() == recipe.output().getCount()) {
                timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
                resultWaitRetries = 0;
                resultWaitTicks = 0;
                clearManualClickState();
                stage = Stage.WAIT_RESULT;
                status = "Сетка сервера совпала с сохранённым рецептом. Получен результат — забираю.";
                return;
            }

            // The preview may still correspond to an earlier subset of inputs.
            // No output click has been sent. Share the empty-slot timeout.
            status="Жду обновления результата «"+recipe.label()+"».";
            if(--timeout>0)return;
            String details = "Сетка совпала с рецептом «" + recipe.label()
                    + "», но сервер показал другой результат: " + shown.getName().getString()
                    + " x" + shown.getCount() + "; ожидался "
                    + recipe.output().getName().getString() + ".";
            writeDiagnostic(client, "CA-LOCAL-GRID-WRONG-OUTPUT", details);
            reopenSilentTable(handler);
            return;
        }

        if (--timeout <= 0) {
            String details = "Локальная сетка 3×3 точно совпадает с сохранённым рецептом «"
                    + recipe.label() + "», но сервер не показал выходной предмет. "
                    + "Это не ошибка recipe-book ID: сервер не принял или не вычислил эту раскладку.";
            writeDiagnostic(client, "CA-SERVER-NO-OUTPUT-FOR-SAVED-GRID", details);
            reopenSilentTable(handler);
        } else {
            status = "Сетка 3×3 совпадает. Жду, пока сервер рассчитает результат...";
        }
    }

    private void waitForRecipeResult(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        resultWaitTicks++;
        ItemStack result = handler.getSlot(currentResultSlot).getStack();
        if (!result.isEmpty() && RecipeStore.matches(result, recipe.output()) && result.getCount() == recipe.output().getCount()) {
            if (!currentBatchUsesRecipeBook && !SavedRecipeGrid.exactBatch(handler, recipe, currentGridStart, currentBatchCrafts)) {
                recoverManualGrid(client, "CA-GRID-DESYNC: сетка изменилась перед получением результата.");
                return;
            }
            if (currentBatchUsesRecipeBook) {
                long actual = RecipeBookBridge.gridMatchesInputs(pendingRecipeBookRecipe, client, handler)
                        ? RecipeBookBridge.craftsAvailableInGrid(pendingRecipeBookRecipe, recipe, handler, currentGridStart) : 0;
                if (!BatchPolicy.validNativeBatch(actual)) {
                    recipeBookDisabledForStep = true;
                    currentBatchUsesRecipeBook = false;
                    pendingRecipeBookRecipe = null;
                    queueGridCleanup(handler);
                    recipeBookWaitTicks = 0;
                    stage = Stage.WAIT_RECIPE_BOOK_CLEAR;
                    return;
                }
                currentBatchCrafts = actual;
            }
            calibrateAutoSpeed(resultWaitTicks);
            if (placeOnly) {
                placeOnly = false;
                active = false;
                stage = Stage.IDLE;
                actions.clear();
                timeout = 0;
                status = "Рецепт «" + recipe.label() + "» выложен. Результат готов в выходном слоте верстака.";
                notify(client.player, status + " Забери его вручную.");
                return;
            }
            inventoryCountBefore = countInPlayerInventory(handler, recipe.output(), client.player);
            lastObservedOutputCount = inventoryCountBefore;
            lastCollectionAttemptCount = inventoryCountBefore;
            outputPauseInitialized = false;
            stableTicks = 0;
            timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
            resultWaitRetries = 0;
            if (inventoryFreeFor(client.player, result) < result.getCount()) {
                enterOutputPause(client, handler);
                return;
            }
            click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
            stage = Stage.WAIT_BATCH_DONE;
            status = "Крафчу партию " + currentBatchCrafts + " через Shift+ЛКМ · " + currentBurstDescription();
            return;
        }
        if (--timeout <= 0) {
            if (currentBatchUsesRecipeBook) {
                writeDiagnostic(client, "CA-RECIPEBOOK-OUTPUT", "Книга не дала ожидаемый результат; пробую локальную схему.");
                recipeBookDisabledForStep = true;
                currentBatchUsesRecipeBook = false;
                pendingRecipeBookRecipe = null;
                queueGridCleanup(handler);
                recipeBookWaitTicks = 0;
                stage = Stage.WAIT_RECIPE_BOOK_CLEAR;
                return;
            }
            // The local output was previously observed. No result click has
            // been sent yet, so we may safely correct lost input slots here.
            if (!SavedRecipeGrid.exactBatch(handler, recipe, currentGridStart, currentBatchCrafts)) {
                recoverManualGrid(client,"CA-GRID-DESYNC: сервер изменил сетку до получения результата.");
                return;
            }
            if(!result.isEmpty()){
                writeDiagnostic(client,"CA-RESULT-CHANGED","Перед кликом результат сменился на "+result.getName().getString());
                reopenSilentTable(handler);
                return;
            }
            resultWaitRetries++;
            if (resultWaitRetries < MAX_RESULT_WAIT_RETRIES) {
                if (resultWaitRetries==2 && result.isEmpty()) {
                    reopenSilentTable(handler);
                    return;
                }
                slowAutoSpeedAfterTimeout();
                timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
                status = "Сервер медленно обновляет результат. Повторно ожидаю "
                        + resultWaitRetries + "/" + MAX_RESULT_WAIT_RETRIES + ". Темп: "
                        + currentBurstDescription();
                writeDiagnostic(client, "CA-SERVER-RETRY",
                        "Слот результата пока пуст после раскладки; ожидание продлено.");
            } else {
                fail(client, "Сервер не показал результат после "
                        + (SERVER_RESPONSE_TIMEOUT_TICKS * MAX_RESULT_WAIT_RETRIES / 20)
                        + " секунд. Ингредиенты оставлены в сетке. Проверь recipe-book ID и diagnostics.log.");
            }
        }
    }

    private void waitForBatchDone(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output(), client.player);
        ItemStack remainingOutput = handler.getSlot(currentResultSlot).getStack();
        if (!remainingOutput.isEmpty() && (!RecipeStore.matches(remainingOutput, recipe.output())
                || remainingOutput.getCount() != recipe.output().getCount())) {
            // Uneven refills can leave another valid recipe (three stones -> slabs).
            // Never collect that output. Only return known inputs after a stable receipt.
            long received=now-inventoryCountBefore;
            boolean residue=received>0 && received<=currentBatchCrafts*recipe.output().getCount()
                    && received%recipe.output().getCount()==0 && handler.getCursorStack().isEmpty()
                    && !gridIsEmpty(handler) && matchesPendingInputs(handler,recipe)
                    && SavedRecipeGrid.craftsAvailable(handler,recipe,currentGridStart)==0;
            if(receipts.residue(residue,received,8)){
                loadLog("CRAFT_RESIDUE expected="+recipe.label()+" actual="+remainingOutput.getName().getString()
                        +" received="+received+" action=return_inputs");
                finishProducedBatch(client,handler,received,recipe);
                return;
            }
            stableTicks=0;
            status="Жду синхронизации результата «"+recipe.label()+"».";
            if(--timeout<=0)fail(client, "Выходной предмет изменился во время получения партии.");
            return;
        }
        if (now - inventoryCountBefore > currentBatchCrafts * (long) recipe.output().getCount()) {
            fail(client, "Получено больше запланированной партии.");
            return;
        }

        long gained=now-inventoryCountBefore;
        long expected=currentBatchCrafts*(long)recipe.output().getCount();
        int required=client.isInSingleplayer()?4:6;
        if(gained==expected && !remainingOutput.isEmpty()){
            // A server can refill the bench after shift-craft. The completed
            // batch must never trigger another click with its old baseline.
            long next=handler.getCursorStack().isEmpty()?verifiedRefill(client,handler,recipe):0;
            if(receipts.refilled(gained,expected,next,required)){
                loadLog("CRAFT_REFILLED recipe="+recipe.label()+" before="+inventoryCountBefore+
                        " now="+now+" gained="+gained+" next="+next+" book="+currentBatchUsesRecipeBook);
                finishProducedBatch(client,handler,gained,recipe,next);
            }else if(--timeout<=0){
                loadLog("CRAFT_UNSETTLED recipe="+recipe.label()+" before="+inventoryCountBefore+
                        " now="+now+" gained="+gained+" next="+next);
                if(gridIsEmpty(handler) && handler.getCursorStack().isEmpty()){
                    // Only the result icon is stale. No input or result click needed.
                    finishProducedBatch(client,handler,gained,recipe);
                }else fail(client,"Получена партия, но новая сетка не совпадает с рецептом.");
            }
            return;
        }
        boolean settled=receipts.ready(remainingOutput.isEmpty() && handler.getCursorStack().isEmpty(),
                gained,required);
        if (now > inventoryCountBefore) {
            if (now == lastObservedOutputCount) stableTicks++;
            else stableTicks = 0;
            lastObservedOutputCount = now;

            long gridCraftsLeft = currentBatchUsesRecipeBook
                    ? RecipeBookBridge.craftsAvailableInGrid(pendingRecipeBookRecipe, recipe, handler, currentGridStart)
                    : SavedRecipeGrid.craftsAvailable(handler, recipe, currentGridStart);
            if (settled && gridCraftsLeft == 0) {
                finishProducedBatch(client, handler, now - inventoryCountBefore, recipe);
                return;
            }

            if (!remainingOutput.isEmpty() && stableTicks >= 1 && now > lastCollectionAttemptCount) {
                if (inventoryFreeFor(client.player, remainingOutput) >= remainingOutput.getCount()) {
                    click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
                    stableTicks = 0;
                    lastObservedOutputCount = now;
                    lastCollectionAttemptCount = now;
                    resultWaitRetries = 0;
                    timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
                    status = "Забираю следующую часть результата.";
                } else {
                    enterOutputPause(client, handler);
                    status = "Инвентарь заполнен — освободи место, результат ждёт в верстаке.";
                }
                return;
            }
        }

        if (--timeout <= 0) {
            if (settled && matchesPendingInputs(handler,recipe)) {
                finishProducedBatch(client, handler, now - inventoryCountBefore, recipe);
                return;
            }
            if (remainingOutput.isEmpty() || !RecipeStore.matches(remainingOutput, recipe.output())) {
                fail(client, "Сервер закрыл слот результата, но предмет не появился в инвентаре. Проверь сервер.");
                return;
            }

            if (inventoryFreeFor(client.player, remainingOutput) < remainingOutput.getCount()) {
                enterOutputPause(client, handler);
                return;
            }
            if (++resultWaitRetries <= 3) {
                lastCollectionAttemptCount = now;
                click(client, handler, currentResultSlot, 0, SlotActionType.QUICK_MOVE);
                timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
                return;
            }
            // Fallback for servers which don't implement quick-move on crafting output.
            // Keep the original batch baseline, including results already collected.
            click(client, handler, currentResultSlot, 0, SlotActionType.PICKUP);
            timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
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
                timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
                stage = Stage.WAIT_FALLBACK_STORE;
            } else {
                enterOutputPause(client, handler);
            }
            return;
        }
        if (--timeout <= 0) fail(client, "Не удалось забрать предмет из выходного слота.");
    }

    private void waitForFallbackStore(MinecraftClient client, CraftingScreenHandler handler) {
        RecipeDefinition recipe = plan.get(stepIndex).recipe();
        long now = countInPlayerInventory(handler, recipe.output(), client.player);
        if (handler.getCursorStack().isEmpty() && now > inventoryCountBefore) {
            long left = currentBatchUsesRecipeBook
                    ? RecipeBookBridge.craftsAvailableInGrid(pendingRecipeBookRecipe, recipe, handler, currentGridStart)
                    : SavedRecipeGrid.craftsAvailable(handler, recipe, currentGridStart);
            if (left > 0 && now - inventoryCountBefore < currentBatchCrafts * (long) recipe.output().getCount()) {
                lastObservedOutputCount = now;
                lastCollectionAttemptCount = now - 1;
                stableTicks = 0;
                timeout = SERVER_RESPONSE_TIMEOUT_TICKS;
                stage = Stage.WAIT_BATCH_DONE;
                return;
            }
            finishProducedBatch(client, handler, now - inventoryCountBefore, recipe);
            return;
        }
        if (--timeout <= 0) {
            enterOutputPause(client, handler);
            status = "Освободи место в инвентаре — результат ждёт перемещения.";
        }
    }

    private void finishProducedBatch(MinecraftClient client, CraftingScreenHandler handler,
                                     long producedItems, RecipeDefinition recipe) {
        finishProducedBatch(client,handler,producedItems,recipe,0);
    }

    private long verifiedRefill(MinecraftClient client,CraftingScreenHandler handler,RecipeDefinition recipe){
        if(currentBatchUsesRecipeBook){
            if(pendingRecipeBookRecipe==null || !RecipeBookBridge.gridMatchesInputs(pendingRecipeBookRecipe,client,handler))return 0;
            return RecipeBookBridge.craftsAvailableInGrid(pendingRecipeBookRecipe,recipe,handler,currentGridStart);
        }
        long next=SavedRecipeGrid.craftsAvailable(handler,recipe,currentGridStart);
        return SavedRecipeGrid.exactBatch(handler,recipe,currentGridStart,next)?next:0;
    }

    private void finishProducedBatch(MinecraftClient client,CraftingScreenHandler handler,
                                     long producedItems,RecipeDefinition recipe,long next){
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

        emptyTableRetries=0;
        previousGrid=recipe;
        previousTable=handler;
        if(order!=null && RecipeStore.matches(recipe.output(),targetOutput))order.credit(producedItems);
        gridRetries.reset();
        supplyPoll.reset();
        loadLog("CRAFT_BATCH recipe="+recipe.label()+" produced="+producedItems+" taskTicks="+taskTicks
                +" retries="+manualRecoveryAttempts+" replays="+replayCount+" book="+currentBatchUsesRecipeBook
                +" outstanding="+(order==null?"-":order.outstanding()));
        if(next>0 && !quickInventoryOnly && order!=null && order.outstanding()>0
                && remainingInStep>completedBatchCrafts
                && inventoryFreeFor(client.player,recipe.output())>=next*outputPerCraft){
            // WAIT_RESULT revalidates the live grid and starts a fresh inventory baseline.
            remainingInStep-=completedBatchCrafts;
            currentBatchCrafts=next;
            completedBatchCrafts=0;
            resultWaitTicks=resultWaitRetries=stableTicks=0;
            manualRecoveryAttempts=replayCount=0;
            receipts.reset();
            timeout=SERVER_RESPONSE_TIMEOUT_TICKS;
            stage=Stage.WAIT_RESULT;
            status="Партия получена. Проверяю следующую сетку.";
            return;
        }
        queueGridCleanup(handler);
        timeout = 100;
        stage = Stage.CLEANUP;
        status = "Получено " + producedItems + " предметов. Возвращаю остатки ингредиентов.";
    }



    private void queueGridCleanup(CraftingScreenHandler handler) {
        clearStableTicks = 0;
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
            if (tryReturnCursorToInventory(client, handler, lastSourceSlot)) {
                status = "Возвращаю остаток ингредиентов с курсора.";
            } else {
                status = "Пауза: не хватает места, чтобы вернуть предмет с курсора.";
            }
            return;
        }

        if (!gridIsEmpty(handler)) {
            if (!cleanupQueued) {
                queueGridCleanup(handler);
                timeout = 100;
                return;
            }
            retryGridClear(client, handler);
            return;
        }

        resetGridClearRetry();
        cleanupQueued = false;
        if (completedBatchCrafts <= 0) {
            fail(client, "Партия не создала предметов. Проверь рецепт и ограничения сервера.");
            return;
        }

        hasCompletedBatchInTask = true;
        // Probe once after two clean fallback batches. A second rejection
        // disables drag for this recipe for the rest of the task.
        if(stepIndex<plan.size()){
            String key=RecipeStore.signature(plan.get(stepIndex).recipe());
            if(manualRecoveryAttempts>0 || replayCount>0)dragFallbackBatches.remove(key);
            else if(dragDisabledRecipes.contains(key) && !dragProbed.contains(key)
                    && dragFallbackBatches.merge(key,1,Integer::sum)>=2){
                dragProbed.add(key);
                dragDisabledRecipes.remove(key);
            }
        }
        repairTable = null;
        if (manualRecoveryAttempts == 0 && replayCount == 0) pacingTicks=Math.max(0,pacingTicks-2);
        replayCount = 0;
        manualRecoveryAttempts = 0;
        recoveryBatchLimit = MAX_BATCH_CRAFTS;
        chestSweepsWithoutProgress = 0;
        // Keep producing an intermediate across multiple raw-material refills,
        // but only while the producer has room and the final target is not met.
        if (scheduleIntermediateRefill(client)) return;
        if (handleCapacityPressure(client)) return;
        if (!rebuildPlanFromInventory(client)) return;

        currentBatchUsesRecipeBook = false;
        pendingRecipeBookRecipe = null;

        if(previousGrid!=null && stepIndex<plan.size()
                && !RecipeStore.signature(previousGrid).equals(RecipeStore.signature(plan.get(stepIndex).recipe()))){
            pacingTicks=0;
            if(!client.isInSingleplayer())actionCooldownTicks=4;
        }
        // Exhaust all craftable batches from the current inventory first.
        // Only when the next complete recipe cannot be made do we start another
        // nearby-container pass (one second after the previous batch).
        if (canCraftOneCurrentStep(client.player)) {
            collectingIntermediateOutputs = false;
            setMissing(missingForCurrentStep(client.player));
            clearedTable = handler;
            stage = Stage.PLACE_INPUTS;
            status = "Продолжаю крафтить из оставшихся ресурсов инвентаря. Сундуки пока не открываю.";
            notify(client.player, status);
            return;
        }

        scheduleResourceRescan(client);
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
        long batch=Math.max(1,loadCrafts(player));
        var requirements=requirementsPerCraft(recipe);
        currentInputs=java.util.Set.copyOf(requirements.keySet());
        for (Map.Entry<String, Long> entry : requirements.entrySet()) {
            ItemStack template = stackForRequirement(recipe, entry.getKey());
            long available = countInPlayerInventory(player, template);
            long requiredForStep = entry.getValue() * batch;
            if (available < requiredForStep) {
                result.add(new CraftPlanner.MissingResource(template, requiredForStep - available));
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

    private boolean hasPartialInventoryMerge(PlayerEntity player, ItemStack stack) {
        for (int i = 0; i < 36; i++) {
            ItemStack existing = player.getInventory().getStack(i);
            if (!existing.isEmpty() && ItemStack.canCombine(existing, stack)
                    && existing.getCount() < existing.getMaxCount()) return true;
        }
        return false;
    }

    private int inventoryFreeFor(PlayerEntity player, ItemStack stack) {
        if (stack.isEmpty()) return 0;
        int free = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack existing = player.getInventory().getStack(i);
            if (existing.isEmpty()) free += stack.getMaxCount();
            else if (ItemStack.canCombine(existing, stack))
                free += Math.max(0, stack.getMaxCount() - existing.getCount());
        }
        return free;
    }

    private boolean hasInventorySpace(PlayerEntity player, ItemStack stack) {
        for (int i = 0; i < 36; i++) {
            ItemStack existing = player.getInventory().getStack(i);
            if (existing.isEmpty()) return true;
            if (ItemStack.canCombine(existing, stack) && existing.getCount() < existing.getMaxCount()) return true;
        }
        return false;
    }

    private int findOutputInventorySlot(CraftingScreenHandler handler, ItemStack output, MinecraftClient client) {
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

    private boolean tryReturnCursorToInventory(MinecraftClient client, ScreenHandler handler, int preferredSlot) {
        if (client.player == null || handler == null) return false;
        ItemStack cursor = handler.getCursorStack();
        if (cursor.isEmpty()) return true;

        int destination = findCursorDestination(handler, cursor, client, preferredSlot);
        if (destination < 0) return false;
        click(client, handler, destination, 0, SlotActionType.PICKUP);
        return true;
    }

    private int findCursorDestination(ScreenHandler handler, ItemStack cursor,
                                      MinecraftClient client, int preferredSlot) {
        if (preferredSlot >= 0 && preferredSlot < handler.slots.size()) {
            Slot preferred = handler.getSlot(preferredSlot);
            if (isSafeCursorDestination(preferred, cursor, client)) return preferredSlot;
        }

        int partialMerge = -1;
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.getSlot(i);
            if (slot.inventory != client.player.getInventory() || !slot.canInsert(cursor)) continue;
            ItemStack existing = slot.getStack();
            if (existing.isEmpty()) {
                if (slot.getMaxItemCount(cursor) >= cursor.getCount()) return i;
                if (partialMerge < 0) partialMerge = i;
            } else if (ItemStack.canCombine(existing, cursor)) {
                int free = slot.getMaxItemCount(cursor) - existing.getCount();
                if (free >= cursor.getCount()) return i;
                if (free > 0 && partialMerge < 0) partialMerge = i;
            }
        }
        return partialMerge;
    }

    private boolean isSafeCursorDestination(Slot slot, ItemStack cursor, MinecraftClient client) {
        if (slot.inventory != client.player.getInventory() || !slot.canInsert(cursor)) return false;
        ItemStack existing = slot.getStack();
        if (existing.isEmpty()) return slot.getMaxItemCount(cursor) > 0;
        return ItemStack.canCombine(existing, cursor)
                && slot.getMaxItemCount(cursor) > existing.getCount();
    }

    private final WarehouseWalk craftWalk=new WarehouseWalk().farmSafe();
    private BlockPos walkingTo;
    private Stage walkingStage;
    private int walkUntil;
    private final Map<BlockPos,Integer> retryPath=new java.util.HashMap<>();

    private boolean approach(MinecraftClient client,BlockPos pos){
        if(client.player==null||client.world==null||!client.player.currentScreenHandler.getCursorStack().isEmpty()
                ||!craftWalk.begin(client,List.of(pos)))return false;
        walkingTo=pos;walkingStage=stage;walkUntil=taskTicks+320;
        status=(stage==Stage.WAITING_FOR_TABLE?"Иду к верстаку • ":"Иду к сундуку • ")+pos.toShortString();
        loadLog("CRAFT_WALK stage="+stage+" target="+pos+" from="+client.player.getBlockPos());
        return true;
    }

    private void advanceWalk(MinecraftClient client){
        var target=walkingTo;
        if(client.player==null||client.world==null||stage!=walkingStage||client.currentScreen!=null||client.player.currentScreenHandler!=client.player.playerScreenHandler
                ||!client.player.currentScreenHandler.getCursorStack().isEmpty()){
            craftWalk.stop(client);walkingTo=null;return;
        }
        var result=taskTicks>=walkUntil?WarehouseWalk.Result.BLOCKED:craftWalk.tick(client);
        if(result==WarehouseWalk.Result.WALKING)return;
        craftWalk.stop(client);walkingTo=null;tableOpenCooldown=0;
        if(result==WarehouseWalk.Result.BLOCKED){
            retryPath.put(target,taskTicks+100);
            status="Нет подхода • "+target.toShortString()+" • ищу другой путь";
            loadLog("CRAFT_PATH_BLOCKED target="+target+" reason="+craftWalk.failure());
        }else loadLog("CRAFT_ARRIVED target="+target+" feet="+client.player.getBlockPos());
    }

    private boolean tryOpenNearbyCraftingTable(MinecraftClient client) {
        if(client.player==null||client.world==null||client.interactionManager==null)return false;
        var center=client.player.getBlockPos();
        var eye=client.player.getEyePos();
        BlockPos fallback=null;
        BlockHitResult hit=null;
        double best=Double.MAX_VALUE,near=Double.MAX_VALUE;
        for(var pos:BlockPos.iterate(center.add(-16,-8,-16),center.add(16,8,16))){
            if(!client.world.isChunkLoaded(pos)||!(client.world.getBlockState(pos).getBlock() instanceof CraftingTableBlock)
                   ||retryPath.getOrDefault(pos,0)>taskTicks)continue;
            double distance=eye.squaredDistanceTo(Vec3d.ofCenter(pos));
            double score=distance+(pos.equals(lastTableAttempt)?26:0);
            if(distance<=25&&score<best){
                var visible=WarehouseWalk.visible(client,eye,pos.toImmutable());
                if(visible!=null&&eye.squaredDistanceTo(visible.getPos())<=20.25){
                    hit=visible;best=score;continue;
                }
            }
            if(score<near){fallback=pos.toImmutable();near=score;}
        }
        if(hit==null)return fallback!=null&&approach(client,fallback);
        lastTableAttempt=hit.getBlockPos();
        status="Открываю верстак "+lastTableAttempt.toShortString();
        client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
        return true;
    }

    private void writeDiagnostic(MinecraftClient client, String code, String message) {
        try {
            StringBuilder entry = new StringBuilder();
            entry.append("============================================================\n");
            entry.append("time=").append(LocalDateTime.now()).append('\n');
            entry.append("code=").append(code).append('\n');
            entry.append("message=").append(message).append('\n');
            entry.append("stage=").append(stage).append('\n');
            entry.append("active=").append(active).append('\n');
            entry.append("modVersion=").append(FabricLoader.getInstance().getModContainer("craft_assistant")
                    .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("unknown")).append('\n');
            entry.append("mode=").append(placeOnly ? "placement" : "craft").append('\n');
            entry.append("queuedActions=").append(actions.size()).append('\n');
            entry.append("timeout=").append(timeout).append('\n');
            entry.append("resultWaitRetries=").append(resultWaitRetries).append('\n');
            entry.append("chestSlot=").append(chestSlot).append('\n');
            entry.append("missingKinds=").append(missing.size()).append('\n');
            for (String event : diagnosticTrace.snapshot()) entry.append("trace: ").append(event).append('\n');
            entry.append("step=").append(stepIndex + 1).append('/').append(plan.size()).append('\n');
            entry.append("remainingInStep=").append(remainingInStep).append('\n');
            entry.append("containerPassInProgress=").append(containerPassInProgress).append('\n');
            entry.append("containerPassCompleted=").append(containerPassCompleted).append('\n');
            entry.append("containerPassReachedTarget=").append(containerPassReachedTarget).append('\n');
            entry.append("containerPassContainersVisited=").append(containerPassContainersVisited).append('/')
                    .append(chestCandidates.size()).append('\n');
            entry.append("batch=").append(currentBatchCrafts).append('\n');
            if (stepIndex >= 0 && stepIndex < plan.size()) {
                RecipeDefinition recipe = plan.get(stepIndex).recipe();
                entry.append("recipe=").append(recipe.label()).append('\n');
                entry.append("recipeId=").append(recipe.recipeId()).append('\n');
                entry.append("recipeBookFill=").append(currentBatchUsesRecipeBook).append('\n');
                entry.append("localGridVerified=").append(stage == Stage.WAIT_RESULT
                        || stage == Stage.WAIT_GRID_CONFIRM).append('\n');
                entry.append("pendingRecipeBookId=").append(pendingRecipeBookRecipe == null
                        ? "none" : pendingRecipeBookRecipe.getId().toString()).append('\n');
                entry.append("output=").append(recipe.output().getName().getString())
                        .append(" x").append(recipe.output().getCount()).append('\n');
                for (RecipeDefinition.Ingredient ingredient : recipe.ingredients()) {
                    entry.append("ingredient[").append(ingredient.gridPosition()).append("]=")
                            .append(ingredient.stack().getName().getString())
                            .append(" x").append(ingredient.stack().getCount()).append('\n');
                }
            }
            if (client != null && client.player != null) {
                entry.append("screen=").append(client.currentScreen == null ? "none"
                        : client.currentScreen.getClass().getName()).append('\n');
                ScreenHandler handler = client.player.currentScreenHandler;
                entry.append("handler=").append(handler == null ? "none" : handler.getClass().getName()).append('\n');
                if (handler != null) {
                    ItemStack cursor = handler.getCursorStack();
                    entry.append("cursor=").append(cursor.isEmpty() ? "empty"
                            : cursor.getName().getString() + " x" + cursor.getCount()).append('\n');
                    if (handler instanceof CraftingScreenHandler crafting) {
                        int resultSlot = crafting.getCraftingResultSlotIndex();
                        int gridStart = resultSlot + 1;
                        ItemStack actualResult = handler.getSlot(resultSlot).getStack();
                        entry.append("actualResult=").append(actualResult.isEmpty() ? "empty"
                                : actualResult.getName().getString() + " x" + actualResult.getCount()).append('\n');
                        int gridSize = crafting.getCraftingWidth() * crafting.getCraftingHeight();
                        for (int i = 0; i < gridSize; i++) {
                            ItemStack stack = crafting.getSlot(gridStart + i).getStack();
                            if (!stack.isEmpty()) entry.append("grid[").append(i).append("]=")
                                    .append(stack.getName().getString()).append(" x").append(stack.getCount()).append('\n');
                        }
                    }
                }
            }
            Path log = FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-diagnostics.log");
            Files.createDirectories(log.getParent());
            DiagnosticTrace.append(log, entry.toString(), 2L * 1024 * 1024);
        } catch (IOException | RuntimeException ignored) {
            org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Diagnostic write failed", ignored);
        }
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

    private void click(MinecraftClient client, ScreenHandler handler, int slot,
                       int button, SlotActionType type) {
        if(slot==currentResultSlot && handler instanceof CraftingScreenHandler)receipts.reset();
        client.interactionManager.clickSlot(handler.syncId, slot, button, type, client.player);
    }

    private String currentBurstDescription() {
        int burst = store.isAutoSpeedEnabled()
                ? autoEffectiveBurstSize : store.getClickBurstSize();
        int delay = currentActionDelayTicks();
        return store.isAutoSpeedEnabled()
                ? "автоскорость " + burst + " кликов/тик, интервал " + delay
                : burst + " кликов/тик, интервал " + delay + " тиков";
    }

    private void failBeforeStart(MinecraftClient client, String message) {
        lastError = "[CA-PLAN-001] " + message;
        writeDiagnostic(client, "CA-PLAN-001", message);
        stopInternal("Не удалось подготовить крафт: " + message, true);
        if (client.player != null) notify(client.player, lastError
                + " Подробности: " + FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-diagnostics.log").toAbsolutePath());
    }

    private void fail(MinecraftClient client, String message) {
        lastError = "[CA-EXEC-001] " + message;
        writeDiagnostic(client, "CA-EXEC-001", message);
        if (client.player != null && client.player.currentScreenHandler != null
                && !client.player.currentScreenHandler.getCursorStack().isEmpty()) {
            tryReturnCursorToInventory(client, client.player.currentScreenHandler, lastSourceSlot);
        }
        stopInternal("Ошибка: " + lastError, false);
        if (client.player != null) notify(client.player, lastError
                + " Подробности: config/craft-assistant-diagnostics.log");
    }

    private void stopInternal(String newStatus, boolean clearPlan) {
        chestPortion=null;
        if (active) {
            try {
                if (Files.isRegularFile(FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-debug.flag"))) {
                    writeDiagnostic(null, "CA-TASK-END", newStatus);
                }
            } catch (RuntimeException ignored) {
                // Optional diagnostics must never interfere with stopping a task.
            }
        }
        if(active)loadLog("CRAFT_END stage="+stage+" ticks="+taskTicks+" result="+newStatus);
        if(walkingTo!=null)craftWalk.stop(MinecraftClient.getInstance());
        walkingTo=null;retryPath.clear();tableOpenCooldown=0;
        order=null;
        gridRetries.reset();
        checkAfterChest=false;
        productiveChest=null;
        supplyHistory.clear();
        lastObservedStage=null;
        taskTicks=idleTicks=waitCheckTicks=0;
        supplyPoll.reset();
        lastTableAttempt=null;
        selectingPickaxe=false;
        dragFallbackBatches.clear();
        dragProbed.clear();
        receipts.reset();
        previousGrid=null;
        previousTable=null;
        lateReturns=0;
        emptyTableRetries=tableOpenCooldown=0;
        reopenAfterClear=false;
        recountAfterClear=false;
        diagnosticTrace.clear();
        clearedTable = null;
        repairTable = null;
        replayCount = pacingTicks = 0;
        resetGridClearRetry();
        manualRecoveryAttempts = 0;
        clearManualClickState();
        active = false;
        stage = Stage.IDLE;
        actions.clear();
        fastLocalGridFillActions = false;
        timeout = 0;
        stableTicks = 0;

        resultWaitRetries = 0;
        resultWaitTicks = 0;
        actionCooldownTicks = 0;
        autoEffectiveBurstSize = 2;
        autoEffectiveDelayTicks = 0;
        recipeBookWaitTicks = 0;
        recipeBookDisabledForStep = false;
        currentBatchUsesRecipeBook = false;
        pendingRecipeBookRecipe = null;
        selectedTargetRecipe = null;
        collectingIntermediateOutputs = false;
        placeOnly = false;
        quickInventoryOnly = false;
        drainingIntermediate = null;
        refillingIntermediate = false;
        dragDisabledRecipes.clear();
        lastManualAction=null;
        recoveryBatchLimit = MAX_BATCH_CRAFTS;
        exhaustedRefills.clear();
        outputPauseInitialized = false;
        pendingChestCapacity = 0;
        resetGridClearRetry();
        resourceOpenDelay = 0;
        hasCompletedBatchInTask = false;
        containerPassInProgress = false;
        containerPassCompleted = false;
        containerPassReachedTarget = false;
        containerPassContainersVisited = 0;
        lastChestSearchCenter = null;
        chestSweepsWithoutProgress = 0;
        chestSweepMovedTotal = 0;
        lastObservedResourceInventoryCount = 0;
        lastSourceSlot = -1;
        cleanupQueued = false;
        chestCandidates.clear();
        verifiedPickaxeHandler = null;
        activeResourceSource = ResourceSource.CONTAINERS;
        pickaxeTransferSettleTicks = 0;
        pickaxeFailures = 0;
        pickaxeSlotRetries = 0;
        pickaxeRetryPending = false;
        limitedNativeRecipes.clear();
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

    private record ClickAction(int slot, int button, SlotActionType type, boolean sourceSlot, List<Integer> dragSlots) {
        ClickAction(int slot,int button,SlotActionType type,boolean sourceSlot) {
            this(slot,button,type,sourceSlot,List.of());
        }
    }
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
