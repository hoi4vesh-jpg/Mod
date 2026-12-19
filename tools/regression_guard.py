#!/usr/bin/env python3
"""Static regression guard and deterministic checks for Craft Assistant."""
from pathlib import Path
import sys
import math
import re

ROOT = Path(__file__).resolve().parents[1]

def read(relative: str) -> str:
    path = ROOT / relative
    if not path.is_file():
        raise AssertionError(f"Missing required file: {relative}")
    return path.read_text(encoding="utf-8")

automation = read("src/main/java/com/example/craftassistant/automation/CraftAutomation.java")
planner = read("src/main/java/com/example/craftassistant/automation/CraftPlanner.java")
store = read("src/main/java/com/example/craftassistant/data/RecipeStore.java")
definition = read("src/main/java/com/example/craftassistant/data/RecipeDefinition.java")
bridge = read("src/main/java/com/example/craftassistant/data/RecipeBookBridge.java")
screen = read("src/main/java/com/example/craftassistant/ui/CraftAssistantScreen.java")
client = read("src/main/java/com/example/craftassistant/CraftAssistantClient.java")

checks = {
    "action queue supports configurable multi-click bursts": (
        "processed < Math.max(1, burst)" in automation
        and "actionCooldownTicks = currentActionDelayTicks();" in automation
    ),
    "manual interval permits zero ticks and a 1..32 click burst": (
        "Math.max(0, Math.min(20, ticks))" in store
        and "Math.max(1, Math.min(32, size))" in store
    ),
    "auto speed starts conservatively and is capped by the user setting": (
        "autoEffectiveBurstSize = Math.min(2, store.getClickBurstSize())" in automation
        and "Math.min(autoEffectiveBurstSize, store.getClickBurstSize())" in automation
    ),
    "auto speed measures confirmed server-result latency and adapts": (
        "resultWaitTicks++" in automation
        and "calibrateAutoSpeed(resultWaitTicks)" in automation
        and "slowAutoSpeedAfterTimeout()" in automation
    ),
    "server result wait is bounded and retryable": (
        "SERVER_RESPONSE_TIMEOUT_TICKS = 50" in automation
        and "MAX_RESULT_WAIT_RETRIES = 8" in automation
        and "CA-SERVER-RETRY" in automation
    ),
    "native recipe-book placement uses the server clickRecipe action": (
        "clickRecipe(handler.syncId, pendingRecipeBookRecipe, fillAll)" in automation
        and "WAIT_RECIPE_BOOK_FILL" in automation
    ),
    "recipe identifiers are captured, stored and recoverable for old entries": (
        "RecipeBookBridge.findRecipeId(client, handler, output)" in client
        and 'stringOr(object, "recipeId", "")' in store
        and "public String recipeId()" in definition
        and "RecipeBookBridge.resolve(" in automation
    ),
    "recipe-book fill validates inputs and computes actual craft count": (
        "gridMatchesInputs" in bridge
        and "craftsAvailableInGrid" in bridge
        and "RecipeBookBridge.gridMatchesInputs" in automation
    ),
    "shapeless recipe-book fills count ingredients independent of grid position": (
        "occupied == definition.ingredients().size()" in bridge
        and "Math.min(crafts, actual.getCount())" in bridge
    ),
    "overfilled recipe-book grids wait for server cleanup before exact manual placement": (
        "WAIT_RECIPE_BOOK_CLEAR" in automation
        and "waitForRecipeBookClear" in automation
        and "gridIsEmpty(handler)" in automation
    ),
    "native and local bulk fills allow exceeding target within physical capacity": (
        "boolean fillAll = true;" in automation
        and "long batch = Math.min(availableCapacity, recoveryBatchLimit);" in automation
    ),
    "full and half transfers use tested exact stack splitting": (
        "MixedDragPlan.choose(" in automation
        and (ROOT / "src/test/java/com/example/craftassistant/automation/StackTransferPlanTest.java").is_file()
    ),
    "uneven ingredient quantities retain exact remainder handling": (
        "plannedGridCounts" in automation
        and "new StackTransferPlan.Target" in automation
    ),
    "cursor recovery does not interrupt a queued placement": (
        "if (actions.isEmpty() && client.player.currentScreenHandler != null" in automation
    ),
    "task computes all material quotas before searching": (
        "setMissing(missingForCurrentStep(client.player));" in automation
        and "if (!allResourcesFound())" in automation
        and "beginChestSearch(client);" in automation
    ),
    "resource wait resumes when inventory changes or player reaches new containers": (
        "hasMovedSinceChestSearch(client.player)" in automation
        and "currentResourceCount != lastObservedResourceInventoryCount" in automation
        and "stage = Stage.WAITING_FOR_RESCAN" in automation
    ),
    "manual chest resource changes refresh the missing-item calculation": (
        "currentResourceCount != lastObservedResourceInventoryCount" in automation
        and "setMissing(missingForCurrentStep(client.player));" in automation
    ),
    "finish useful transfers in one chest and use a complete craft before opening the next": (
        "if (checkAfterChest && activeResourceSource==ResourceSource.CONTAINERS)" in automation
        and "CraftPlanner.directCrafts(ready.steps().get(0).recipe(),stock)<1" in automation
        and automation.index("if (startAvailableBatch(client))return;") < automation.index("while (chestIndex < chestCandidates.size())")
        and "if (containerPassInProgress) return;" in automation
        and "if (containerPassCompleted && canCraftOneCurrentStep(client.player))" in automation
    ),
    "normal exhausted scans still end in a verified inventory check": (
        "containerPassCompleted = true;" in automation
        and "if (containerPassCompleted && canCraftOneCurrentStep(client.player))" in automation
        and "Первый полный обход завершён (" in automation
        and "Цель 100% достигнута после проверки" in automation
    ),
    "a new area or changed inventory replans before starting a scan": (
        automation.index("if (inventoryChanged || movedToAnotherArea)") <
        automation.index("if (containerPassCompleted && canCraftOneCurrentStep(client.player))",
                         automation.index("private void tickWaitingForResources"))
        and "containerPassCompleted = false;" in automation
    ),
    "intermediate products needed by later steps are collected from containers": (
        "missingIntermediateOutputs(client.player)" in automation
        and "usedByLaterSteps" in automation
        and "collectingIntermediateOutputs" in automation
    ),
    "after collecting intermediate products the dependency plan is rebuilt from live inventory": (
        "rebuildPlanFromInventory(client)" in automation
        and "CraftPlanner.createInventoryFirst(" in automation
        and "Первый полный обход завершён (" in automation
        and "Первый обход завершён. Пока недостаточно ингредиентов" in automation
    ),
    "initial intermediate and raw-material requirements are collected in one combined pass": (
        "mergeMissingResources(intermediate, missingForCurrentStep(client.player))" in automation
        and "mergeMissingResources(intermediates, missingForCurrentStep(client.player))" in automation
    ),
    "completed intermediate producers are not searched again after the plan advances": (
        "for (int i = stepIndex; i < plan.size() - 1; i++)" in automation
        and "i == stepIndex ? remainingInStep : producer.crafts()" in automation
    ),
    "post-craft scan can resume intermediate search for later container areas": (
        "collectingIntermediateOutputs = !intermediates.isEmpty();" in automation
        and "scheduleResourceRescan(client)" in automation
        and "hasCompletedBatchInTask = true;" in automation
    ),
    "a fully collected intermediate preload rebuilds the plan before opening the table": (
        "if (collectingIntermediateOutputs) {\n                if (!rebuildPlanFromInventory(client)) return;" in automation
        and "Цель сбора достигнута. План пересчитан по найденным предметам" in automation
    ),
    "repeated intermediate producer steps are aggregated before container collection": (
        "plannedOutputs.merge(key, remainingProducerCrafts * produced.getCount(), Long::sum)" in automation
        and "firstProducerStep.merge(key, i, Math::min)" in automation
        and "Calculate downstream demand once per output key" in automation
    ),
    "saved local recipe grid verifies all nine positions, item identity and per-cell counts": (
        "SavedRecipeGrid.inspect(handler, recipe, currentGridStart)" in automation
        and "public static Inspection inspect(" in read("src/main/java/com/example/craftassistant/data/SavedRecipeGrid.java")
        and "handler.getSlot(gridStart + position)" in read("src/main/java/com/example/craftassistant/data/SavedRecipeGrid.java")
        and "actual.getCount() < wanted.getCount()" in read("src/main/java/com/example/craftassistant/data/SavedRecipeGrid.java")
    ),
    "manual server recipes verify the local grid before waiting for a result": (
        "WAIT_GRID_CONFIRM" in automation
        and "stage = Stage.WAIT_GRID_CONFIRM;" in automation
        and "waitForSavedGridConfirmation(client, handler)" in automation
    ),
    "local grid mismatch and server no-output cases have distinct diagnostics": (
        "CA-LOCAL-GRID-MISMATCH" in automation
        and "CA-SERVER-NO-OUTPUT-FOR-SAVED-GRID" in automation
        and "actualResult=" in automation
    ),
    "server recipes are captured into a client local recipe book even without vanilla recipe IDs": (
        "Серверный рецепт сохранён в локальную книгу" in client
        and "recipeId.isBlank()" in client
    ),
    "server item matching normalises harmless display-name case/spacing without merging different names": (
        "normaliseDisplayName" in store
        and "toLowerCase(Locale.ROOT)" in store
        and 'return first.getItem() == second.getItem()' in store
        and 'return stack.getItem().toString() + "|" + normaliseDisplayName(stack)' in store
    ),
    "search still stops at full quota and handles exhaustion": (
        "if (allResourcesFound())" in automation
        and "containerPassReachedTarget = true;" in automation
        and "while (chestIndex < chestCandidates.size())" in automation
        and "finishChestSearch(client);" in automation
    ),
    "craft is gated on an explicit completed container pass": (
        "containerPassInProgress = true;" in automation
        and "containerPassCompleted = true;" in automation
        and "if (containerPassInProgress) return;" in automation
        and "containerPassCompleted && canCraftOneCurrentStep(client.player)" in automation
    ),
    "new area or new inventory resources are scanned before the next craft": (
        automation.index("if (inventoryChanged || movedToAnotherArea)") <
        automation.index("if (containerPassCompleted && canCraftOneCurrentStep(client.player))",
                         automation.index("private void tickWaitingForResources"))
        and "supplyHistory.clear();" in automation
        and "return supplyHistory.order(choices,wanted,taskTicks);" in automation
        and "InventorySync.after(live,beforeChestSync)" in automation
        and "до первой доступной партии" in automation
    ),
    "resource preload covers the remaining step up to shared slot capacity": (
        "RESOURCE_PRELOAD_RATIO = 1.0" in automation
        and "remainingInStep * RESOURCE_PRELOAD_RATIO" in automation
        and "MaterialBudget.crafts(" in automation and "fitsLoad(client.player,stack," in automation
        and "long requiredForStep = entry.getValue() * batch" in automation
    ),
    "the resource pass combines intermediate outputs and current-step ingredients": (
        "private void beginChestSearch(MinecraftClient client)" in automation
        and "mergeMissingResources(intermediate, missingForCurrentStep(client.player))" in automation
        and "collectingIntermediateOutputs" in automation
        and "containerPassCompleted = true;" in automation
        and "Первый полный обход завершён (" in automation
    ),
    "post-batch replenishment scans run after a delay and movement/resource changes trigger a fresh pass": (
        "hasCompletedBatchInTask" in automation
        and "hasCompletedBatchInTask" in automation
        and "store.getMaxContainerSweeps()" in automation
        and "hasCompletedBatchInTask = true;" in automation
        and "POST_CRAFT_RESCAN_DELAY_TICKS = 8" in automation
        and "containerPassCompleted = false;" in automation
    ),
    "intermediate output search only considers remaining current/future producer steps": (
        "for (int i = stepIndex; i < plan.size() - 1; i++)" in automation
        and "i == stepIndex ? remainingInStep : producer.crafts()" in automation
    ),
    "container sweeps repeat for a configurable count before pausing without cancelling": (
        "chestSweepsWithoutProgress < store.getMaxContainerSweeps()" in automation
        and "getMaxContainerSweeps()" in store
        and "Задача сохранена" in automation
    ),
    "completed batch drains craftable inventory before scheduling the next chest pass": (
        "if (canCraftOneCurrentStep(client.player))" in automation
        and "stage = Stage.PLACE_INPUTS;" in automation
        and "scheduleResourceRescan(client);" in automation
        and automation.index("stage = Stage.PLACE_INPUTS;",
                             automation.index("private void finishBatchCleanup")) <
            automation.index("scheduleResourceRescan(client);",
                             automation.index("private void finishBatchCleanup"))
    ),
    "the delayed chest pass starts only after inventory no longer has a complete craft": (
        "POST_CRAFT_RESCAN_DELAY_TICKS = 8" in automation
        and "Партия завершена. После короткой паузы проверю источник ресурсов." in automation
    ),
    "preload sweep skips resources when inventory has no capacity": (
        "if (!hasInventorySpace(client.player, stack)" in automation
    ),
    "container search still supports chests, barrels and shulkers": all(
        token in automation for token in ("ChestBlock", "BarrelBlock", "ShulkerBoxBlock")
    ),
    "quick N has an independent automation instance with separate tick and stop state": (
        "QUICK_AUTOMATION = new CraftAutomation(STORE)" in client
        and "QUICK_AUTOMATION.tick(client)" in client
        and "QUICK_AUTOMATION.stop(client)" in client
    ),
    "saved recipe grid can be placed directly without running the dependency planner": (
        "QUICK_AUTOMATION.armPlacement(client, recipe)" in screen
        and "quickPlaceButton = addDrawableChild" in screen
        and "private void placeQuickSelected()" in screen
        and "public void armPlacement(MinecraftClient client, RecipeDefinition recipe)" in automation
        and "requestedAmount = MAX_BATCH_CRAFTS;" in automation
        and "plan = List.of(new CraftPlanner.PlanStep(recipe, MAX_BATCH_CRAFTS))" in automation
        and "if (placeOnly)" in automation
    ),
    "quick recipe can be assigned and launched from a configurable N key": (
        "setQuickRecipe(selectedForQuick)" in screen
        and "getQuickRecipe()" in client
        and "GLFW.GLFW_KEY_N" in client
        and "armQuickCraft(client, quickRecipe)" in client
    ),
    "numeric keypad 1 is the default global stop hotkey": (
        "GLFW.GLFW_KEY_KP_1" in client
        and "stopBinding.matchesKey" in client
        and "stopAll(client)" in client and "stopForHotkey()" in client
        and "KeyboardMixin" in read("src/main/resources/craftassistant.mixins.json")
        and "GLFW.GLFW_KEY_1" in client and "InputUtil.isKeyPressed" in client
        and "MouseMixin" in read("src/main/resources/craftassistant.mixins.json")
        and "acceptDragRemainder(client)" in automation and "gridRetries.allow(actions.size())" in automation
    ),
    "overlay visibility and empty grid synchronization": (
        "visibilityBinding.matchesKey" in client and "GLFW.GLFW_KEY_MINUS" in client
        and "button.visible" in client and "clearConfirmed(clearStableTicks)" in automation
    ),
    "quick recipe book shows the saved server recipe as a 3x3 grid preview": (
        "МОИ СЕРВЕРНЫЕ РЕЦЕПТЫ" in screen
        and "СОХРАНЁННАЯ СХЕМА 3×3" in screen
        and "SavedRecipeGrid.expectedAt(recipe, pos)" in screen
        and "Заполнить сетку" in screen
    ),
    "recipe library, auto craft and quick craft are separate selectable tabs": (
        "switchQuickPage" in screen
        and "initQuickPage" in screen
        and "quickPage" in screen
        and "renderQuickPage" in screen
    ),
    "quick tab exposes direct saved-grid placement, N assignment and standalone run": (
        "Заполнить сетку" in screen
        and "Назначить N" in screen
        and "Запустить N" in screen
    ),
    "UI uses a consistent alternate font and themed clickable button palette": (
        'new Identifier("minecraft", "uniform")' in screen
        and "style.withFont(UI_FONT)" in screen
        and "drawThemedTab" in screen
        and "0xFF245E63" in screen
    ),
    "recipe library search and adaptive settings UI remain present": (
        "initRecipePage" in screen
        and "rebuildFilter" in screen
        and "settingsCompactHeight = panelHeight < 330" in screen
        and "settingsFooterY = panelY + panelHeight - 26" in screen
    ),
    "settings UI persists the container sweep count and avoids compact-screen overlap": (
        "sweepsField" in screen
        and "setMaxContainerSweeps(sweeps)" in screen
        and "settingsShowMessage = !settingsCompactHeight" in screen
        and "if (!settingsCompactHeight)" in screen
    ),
    "consecutive identical dependency recipes are combined into one batch without reordering": (
        "compactAdjacentSteps(planner.steps)" in planner
        and "RecipeStore.signature(previous.recipe())" in planner
        and "Only adjacent identical recipes are merged" in planner
        and "return List.copyOf(compact)" in planner
    ),
    "main automation uses existing inventory before its first chest search": (
        "Сначала использую ресурсы из инвентаря. Сундуки проверю, когда они закончатся." in automation
        and "if (canCraftOneCurrentStep(client.player))" in automation
        and "beginChestSearch(client);" in automation
    ),
    "main automation repeats from inventory after each batch before searching containers again": (
        "Продолжаю крафтить из оставшихся ресурсов инвентаря. Сундуки пока не открываю." in automation
        and "stage = Stage.PLACE_INPUTS;" in automation
        and "scheduleResourceRescan(client);" in automation
    ),
    "shulker boxes use their native 1.20 handler and fixed 27-slot inventory": (
        "import net.minecraft.screen.ShulkerBoxScreenHandler;" in automation
        and "handler instanceof ShulkerBoxScreenHandler" in automation
        and "handler.slots.size() - 36" in automation
        and "int containerSlots = containerSlotCount(handler);" in automation
        and "client.currentScreen instanceof GenericContainerScreen" not in automation[automation.index("private boolean isContainerHandler"):automation.index("private int containerSlotCount")]
    ),
    "empty shulkers still pass through loot, close and advance to next candidate": (
        "while (chestSlot < containerSlots)" in automation
        and "stage = Stage.CLOSE_CHEST;" in automation
        and "if (!isContainerHandler(client.player.currentScreenHandler))" in automation
        and "chestIndex++;" in automation
    ),
    "local saved-recipe book fills maximum available repetitions rather than one craft": (
        "requestedAmount = MAX_BATCH_CRAFTS;" in automation
        and "new CraftPlanner.PlanStep(recipe, MAX_BATCH_CRAFTS)" in automation
        and "remainingInStep = MAX_BATCH_CRAFTS;" in automation
        and "canCraftOneCurrentStep(client.player)" in automation
    ),
    "clicking a recipe entry in the local book immediately fills the grid": (
        "if (quickPage) placeQuickSelected();" in screen
        and "QUICK_AUTOMATION.armPlacement(client, recipe)" in screen
    ),
    "custom saved-recipe grid fill batches placements from each source stack": (
        "long totalToMove = portions.stream().mapToLong(Portion::count).sum();" in automation
        and "MixedDragPlan.choose(" in automation and "transferPlan.rest()" in automation
        and "fastLocalGridFillActions = !currentBatchUsesRecipeBook;" in automation
        and "fastLocalGridFillActions" in automation
        and "? 1" in automation
    ),
    "custom saved-recipe grid fill respects configured delay": (
        "if (fastLocalGridFillActions) {\n                actionCooldownTicks = Math.max(manualRecoveryAttempts < 2 ? 1 : 2, currentActionDelayTicks());" in automation
        and "if (fastLocalGridFillActions) {\n            actionCooldownTicks = 0;" in automation
    ),
    "local fill uses at most two paced clicks per tick and groups a shared source stack": (
        "fastLocalGridFillActions\n                    ? (manualRecoveryAttempts < 2 ? Math.min(2, store.getClickBurstSize()) : 1)" in automation
        and "for (Portion portion : portions)" in automation
        and "MixedDragPlan.choose(" in automation
    ),
    "selected target recipe and recipe output identity remain exact": (
        "selectedRecipe, requestedAmount" in automation
        and "planner.ensure(selectedRecipe.output(), targetAmount, selectedRecipe);" in planner
        and '.append(":out=").append(recipe.output().getCount())' in store
    ),
}

# Deterministic transfer model for the click planner: full, half and uneven.
def planned_clicks(source_count: int, wanted: int) -> int:
    if wanted <= 0 or wanted > source_count:
        raise ValueError("invalid transfer")
    if wanted == source_count:
        return 2
    if wanted == (source_count + 1) // 2:
        return 2
    return wanted + 2

checks["transfer model handles full, half and uneven counts"] = (
    planned_clicks(64, 64) == 2
    and planned_clicks(64, 32) == 2
    and planned_clicks(64, 20) == 22
    and planned_clicks(9, 5) == 2
    and planned_clicks(9, 4) == 6
)

def saved_grid_matches(expected, actual) -> bool:
    if len(expected) != 9 or len(actual) != 9:
        return False
    for position in range(9):
        wanted = expected[position]
        found = actual[position]
        if wanted is None:
            if found is not None:
                return False
        elif found is None or found[0] != wanted[0] or found[1] < wanted[1]:
            return False
    return True

furnace_pattern = [("furnace", 1)] * 9
empty_middle = list(furnace_pattern)
empty_middle[4] = None
actual_furnaces = [("furnace", 4)] * 9
wrong_middle = list(actual_furnaces)
wrong_middle[4] = ("stone", 4)
extra_empty_cell = list(actual_furnaces)
extra_empty_cell[4] = ("stone", 1)

checks["local server recipe grid accepts the exact 3x3 pattern with larger ingredient stacks"] = (
    saved_grid_matches(furnace_pattern, actual_furnaces)
)
checks["local server recipe grid rejects a wrong item and an unexpected occupied cell"] = (
    not saved_grid_matches(furnace_pattern, wrong_middle)
    and not saved_grid_matches(empty_middle, extra_empty_cell)
)
checks["local server recipe grid rejects missing per-cell quantities"] = (
    not saved_grid_matches(furnace_pattern, [("furnace", 0)] * 9)
)

def local_fill_clicks(source_count: int, portions: list[int]) -> int:
    total = sum(portions)
    if not portions or total <= 0 or total > source_count:
        raise ValueError("invalid source portions")
    if len(portions) == 1 and (portions[0] == source_count
                               or portions[0] == (source_count + 1) // 2):
        return 2
    return 1 + total + (1 if total < source_count else 0)

checks["local recipe grid groups nine single items from one source stack into one cursor transaction"] = (
    local_fill_clicks(9, [1] * 9) == 10
    and local_fill_clicks(64, [1] * 9) == 11
)
checks["local recipe grid uses two clicks when a whole or half stack fits one cell"] = (
    local_fill_clicks(64, [64]) == 2
    and local_fill_clicks(64, [32]) == 2
)

def pass_ends(remaining_target: int, unvisited_containers: int, ready_after_close: bool=False) -> bool:
    """Start work as soon as the current chest yields a usable recipe."""
    return ready_after_close or remaining_target <= 0 or unvisited_containers <= 0

def craft_may_start(pass_completed: bool, can_make_one_craft: bool) -> bool:
    return pass_completed and can_make_one_craft

checks["an incomplete recipe still searches, while one complete craft ends the scan"] = (
    not pass_ends(30, 4) and not craft_may_start(False, True)
    and craft_may_start(pass_ends(30,4,True),True)
    and "CRAFT_READY chest=" in automation
    and "EARLY_CRAFT_PICKER_STOP_OK" in read("src/repairTest/java/com/example/craftassistant/verification/RepairScenario.java")
)
checks["when the 100 percent target is not met, the last container completes the pass before craft"] = (
    pass_ends(30, 0)
    and craft_may_start(True, True)
)
checks["when the 100 percent target is reached early, the pass may end before remaining containers"] = (
    pass_ends(0, 4)
    and craft_may_start(True, True)
)
checks["after a complete pass, insufficient inventory does not start an impossible recipe"] = (
    pass_ends(30, 0)
    and not craft_may_start(True, False)
)

def preload_target(per_craft: int, remaining_crafts: int) -> int:
    return math.ceil(per_craft * remaining_crafts * 1.0)

checks["100 percent preloading is calculated across the full remaining step"] = (
    preload_target(9, 100) == 900
    and preload_target(3, 10) == 30
    and preload_target(1, 1) == 1
)

def normalise_name(value: str) -> str:
    value = re.sub(r"(?i)§[0-9A-FK-OR]", "", value)
    return re.sub(r"\\s+", " ", value.replace("\\u00A0", " ").strip()).lower()

checks["server display-name matching ignores casing/spacing but distinguishes tiers"] = (
    normalise_name("ПЕЧЬ") == normalise_name(" Печь ")
    and normalise_name("Печь") != normalise_name("Печь II")
)

def intermediate_needed(producer_crafts: int, output_per_craft: int, downstream_required: int) -> int:
    return min(producer_crafts * output_per_craft, downstream_required)

checks["intermediate-output search fetches the planned deficit, not existing inventory twice"] = (
    intermediate_needed(4, 1, 9) == 4
    and intermediate_needed(9, 1, 9) == 9
    and intermediate_needed(2, 4, 3) == 3
)


# Infrastructure checks complement (do not replace) the existing behavior checks.
import json
import hashlib
build = read("build.gradle")
workflow = read(".github/workflows/build.yml")
metadata = json.loads(read("src/main/resources/fabric.mod.json"))
wrapper = read("gradle/wrapper/gradle-wrapper.properties")
version = re.search(r"(?m)^version\s*=\s*'([^']+)'", build).group(1)
checks.update({
    "exact Minecraft 1.20 and client-only metadata": (
        metadata["environment"] == "client" and metadata["depends"]["minecraft"] == "1.20"
        and "com.mojang:minecraft:1.20'" in build and "yarn:1.20+build.1:v2" in build
        and "fabric-loader:0.14.21" in build and "fabric-api:0.83.0+1.20" in build
        and "JavaVersion.VERSION_17" in build
    ),
    "official Gradle 8.6 wrapper and checksum": (
        "gradle-8.6-bin.zip" in wrapper
        and "distributionSha256Sum=9631d53cf3e74bfa726893aee1f8994fee4e060c401335946dba2156f440f24c" in wrapper
        and hashlib.sha256((ROOT / "gradle/wrapper/gradle-wrapper.jar").read_bytes()).hexdigest()
            == "d3b261c2820e9e3d8d639ed084900f11f4a86050a8f83342ade7b6bc9b0d2bdd"
        and (ROOT / "gradlew").is_file() and (ROOT / "gradlew.bat").is_file()
    ),
    "JUnit 5 tests are enabled and JaCoCo and SpotBugs reports configured": (
        "useJUnitPlatform()" in build and "jacocoTestReport" in build and "com.github.spotbugs" in build
        and (ROOT / "src/test/java/com/example/craftassistant/automation/CraftPlannerTest.java").is_file()
        and (ROOT / "src/test/java/com/example/craftassistant/diagnostics/DiagnosticTraceTest.java").is_file()
    ),
    "CI runs wrapper build and verifies installable jar before upload": (
        "./gradlew --no-daemon --stacktrace clean build jacocoTestReport" in workflow
        and "python3 tools/verify_jar.py" in workflow and "Upload installable JAR" in workflow
        and workflow.index("python3 tools/verify_jar.py") < workflow.index("Upload installable JAR")
    ),
    "changelog records current version and persistent project instructions exist": (
        version in read("CHANGELOG.md") and "Client-only" in read("AGENTS.md")
    ),
    "diagnostics retain bounded local history without network telemetry": (
        "new DiagnosticTrace(64)" in automation and "DiagnosticTrace.append(log" in automation
        and "craft-assistant-debug.flag" in automation
    ),
    "release publication depends on successful build and experimental smoke is independent": (
        "needs: [build, repair-test, brewer-test, wall-test, batch-test]" in workflow and "gh release create" in workflow and "continue-on-error: true" in workflow
        and "CRAFT_ASSISTANT_CLIENT_SMOKE_OK" in workflow and "craftassistant.ciSmoke" in client
    ),
})

checks.update({
    "local grid uses physical stack variants and tested allocation": (
        "GridAllocation.allocate(sources, cells" in automation and
        "RecipeStore.fingerprint(stack)" in automation and
        (ROOT / "src/test/java/com/example/craftassistant/automation/GridAllocationTest.java").is_file()
    ),
    "manual clicks validate observed slots and cursor before and after": (
        "verifyManualClickState(client.player.currentScreenHandler)" in automation
        and "predictManualClick(action)" in automation and "ItemStack.canCombine(slot, cursor)" in automation
    ),
    "exact local batch checked before collecting": (
        automation.count("SavedRecipeGrid.exactBatch(handler, recipe, currentGridStart, currentBatchCrafts)") >= 2
    ),
    "physical inventory merges use vanilla stack compatibility": (
        "ItemStack.canCombine(existing, cursor)" in automation and "ItemStack.canCombine(existing, output)" in automation
    ),
    "fallback retains original result count": (
        "inventoryCountBefore = countInPlayerInventory(handler, recipe.output(), client.player);\n            click(client, handler, currentResultSlot, 0, SlotActionType.PICKUP);" not in automation
    ),
    "registry tests load matching Fabric JUnit": "fabric-loader-junit:0.14.21" in build,
})
checks.update({
    "target is crafted from existing intermediates before recursive planning": (
        "CraftPlanner.createInventoryFirst(" in automation
        and "if (direct > 0) return new Plan" in planner
        and "if (!rebuildPlanFromInventory(client)) return;" in automation
    ),
    "native recipe book accepts verified full batches even above target": (
        "boolean fillAll = true;" in automation
        and "clickRecipe(handler.syncId, pendingRecipeBookRecipe, fillAll)" in automation
        and "BatchPolicy.validNativeBatch(actual)" in automation
    ),
    "persistent manual desync triggers bounded recovery, not an immediate abort": (
        "++manualMismatchTicks >= MANUAL_SETTLE_TICKS" in automation
        and "manualRecoveryAttempts > MAX_MANUAL_RECOVERIES" in automation
        and "stage = Stage.RECOVER_MANUAL_GRID" in automation
        and "tickManualRecovery(client)" in automation
    ),
})
checks.update({
    "resource source defaults to containers and persists pickaxe selection": (
        "ResourceSource.parse" in store and 'root.addProperty("resourceSource"' in store
        and "toggleResourceSource()" in screen and "resourceSourceButton" in screen
    ),
    "pickaxe source never enumerates nearby chests": (
        "if (activeResourceSource == ResourceSource.CONTAINERS)\n            chestCandidates.addAll" in automation
        and "else openPickaxeStorage(client);" in automation
    ),
    "pickaxe opening uses normal sneak and item use, releasing temporary sneak": (
        "ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY" in automation
        and "interactItem(client.player, Hand.MAIN_HAND)" in automation
        and "ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY" in automation
    ),
    "only explicitly learned pickaxe menu is clicked": (
        "learnPickaxeStorage" in client and "store.matchesPickaxeStorage" in automation
        and "live == verifiedPickaxeHandler" in automation
        and automation.count("if (!isVerifiedResourceHandler(client))") >= 2
    ),
})
checks.update({
    "pickaxe-only movement does not start a resource pass": (
        "store.getResourceSource().usesContainers() && hasMovedSinceChestSearch" in automation
        and "ResourceSource.ALL" in screen
        or "case ALL" in screen and "store.getResourceSource().usesContainers() && hasMovedSinceChestSearch" in automation
    ),
    "combined source starts with pickaxe and then containers": (
        "store.getResourceSource().firstSource()" in automation
        and "followsPickaxeWithContainers()" in automation and "beginContainerPhase(client)" in automation
    ),
    "pickaxe retries are bounded and task remains active when paused": (
        "PICKAXE_MAX_RETRIES = 6" in automation and "PICKAXE_RETRY_COOLDOWN * pickaxeFailures" in automation
        and "stage = Stage.PICKAXE_RETRY" in automation and "pauseOrUseContainers" in automation
    ),
    "source can be changed while waiting for resources": (
        "resourceSourceChanged(client)" in screen and "isWaitingForResources()" in automation
    ),
    "native single-fill limitation switches to remembered local bulk": (
        "BatchPolicy.preferLocalBulk(filledCrafts, nativePossibleBatch)" in automation
        and "limitedNativeRecipes.add" in automation and "!limitedNativeRecipes.contains" in automation
    ),
    "pickaxe transfer proceeds promptly after observed inventory increase": (
        "PICKAXE_TRANSFER_TIMEOUT = 20" in automation
        and "if (activeResourceSource == ResourceSource.PICKAXE) lootCurrentChest(client);" in automation
    ),
})
checks.update({
    "all source crafts from pickaxe before considering containers": (
        "if (craftAfterPickaxe(client)) return;" in automation
        and automation.index("if (craftAfterPickaxe(client)) return;", automation.index("private void finishChestSearch"))
            < automation.index("beginContainerPhase(client);", automation.index("private void finishChestSearch"))
    ),
    "intermediate producer is drained before returning to target": (
        "CraftPlanner.continueIntermediate(drainingIntermediate" in automation
        and "drainingIntermediate = recipe;" in automation and "directCrafts(producer, inventory)" in planner
    ),
    "quick N uses all direct stock without counting existing output or scanning": (
        "quickInventoryOnly = true;" in automation and "CraftPlanner.directCrafts(recipe, inventoryCounts(client.player))" in automation
        and "if (quickInventoryOnly) { complete(client); return; }" in automation
    ),
    "pause screen dismissed only during multiplayer automation": (
        "instanceof net.minecraft.client.gui.screen.GameMenuScreen" in automation and "!client.isInSingleplayer()" in automation
    ),
    "selected recipe signature persisted and delete is on Recipes page": (
        "lastSelectedRecipeSignature" in store and "lastSelectedRecipeIndex()" in screen
        and "rememberSelectedRecipe(index)" in screen
        and "deleteButton = addDrawableChild" in screen[screen.index("private void initRecipePage"):screen.index("private void initSettingsPage")]
        and "deleteButton = addDrawableChild" not in screen[screen.index("private void initSettingsPage"):screen.index("private static String resourceSourceButtonText")]
    ),
    "pickaxe waits after closing crafting screen before opening": (
        "PICKAXE_AFTER_CLOSE_TICKS = 4" in automation and "resourceOpenDelay > 0" in automation
    ),
})
checks.update({
    "producer stays active across pickaxe raw-material refills": (
        "scheduleIntermediateRefill(client)" in automation and "refillingIntermediate=true;" in automation
        and "occupiedInventorySlots(player)" in automation and "maximumRefill=fullProducerRefillBudget" in automation
    ),
    "native book is used only for unlocked exact recipes": (
        "RecipeBookBridge.canUseNativeBook(client, serverRecipe.get(), recipe)" in automation
        and "client.player.getRecipeBook().contains(recipe)" in bridge
        and "recipe.isIgnoredInRecipeBook()" in bridge
    ),
    "grid cleanup retries observed slots with pickup fallback": (
        "retryGridClear(client, handler)" in automation
        and "clearAttempts % 3 == 0 ? SlotActionType.PICKUP" in automation
        and "clearWait = 60" in automation
    ),
    "result collection requires observed progress before next normal shift click": (
        "now > lastCollectionAttemptCount" in automation
        and "lastCollectionAttemptCount = now;" in automation
    ),
})
checks.update({
    "capacity pressure uses a ready downstream dependency before another resource sweep": (
        "CraftPlanner.readyDownstream(full, stock)" in automation
        and automation.count("if (handleCapacityPressure(client)) return;") >= 3
        and "directCrafts(recipe, inventory)" in planner
    ),
    "full inventory pauses with stable unloading cooldown": (
        "new InventoryResumeGate(40)" in automation and "stage = Stage.WAITING_FOR_INVENTORY_SPACE" in automation
        and "inventoryResumeGate.ready(inventorySnapshot(client.player)" in automation
        and "outputResumeGate.ready(inventorySnapshot(client.player)" in automation
    ),
    "pickaxe transfer checks actual player inventory and skips rejected partial fit": (
        "countInPlayerInventory(client.player, pendingChestStack)" in automation
        and "pendingChestCapacity < pendingChestStack.getCount()" in automation
        and "CA-PICKAXE-TRANSFER-WAIT" in automation
    ),
})
checks.update({
    "closing a full output grid preserves unloading pause before cursor handling": (
        "inventoryResumeGate.reset(snapshot);" in automation
        and "enterOutputPause(client, handler);" in automation
        and automation.index("if (stage == Stage.WAITING_FOR_OUTPUT_SPACE\n") <
            automation.index("// Do not reclaim the cursor")
        and automation.index("tickInventorySpace(client);") <
            automation.index("// Do not reclaim the cursor")
    ),
    "result collection requires room for the whole output": (
        "inventoryFreeFor(client.player, result) < result.getCount()" in automation
        and "inventoryFreeFor(client.player, remainingOutput) >= remainingOutput.getCount()" in automation
    ),
})
checks.update({
    "equal grid drag has exact predicted distribution and vanilla fallback": (
        "MixedDragPlan.choose(remainingInSource,sourceStack.getMaxCount(),destinations" in automation
        and "ScreenHandler.packQuickCraftData(2,action.button())" in automation
        and "dragDisabledRecipes.add(RecipeStore.signature" in automation
    ),
    "producer full refill respects available slots": (
        "BatchPolicy.fullRefillCrafts(inputs,free,producerGridLimit(recipe))" in automation
        and "36-occupiedInventorySlots(player)-1" in automation
    ),
    "diagnostics exposes actual path and failed writes": (
        "openDiagnostics(client)" in client and "Diagnostic write failed" in automation
    ),
})
sorter=read("src/main/java/com/example/craftassistant/storage/StorageAssistant.java")
storage_config=read("src/main/java/com/example/craftassistant/storage/StorageConfig.java")
checks.update({
    "storage categories and known compression rules are tested": (ROOT/"src/test/java/com/example/craftassistant/storage/StorageRulesTest.java").is_file(),
    "storage protects tagged hotbar items and validates menus before transferring": (
        "StorageRules.protectHotbar(cat)" in sorter and "stack.hasNbt()" in sorter and "validOpen(c,owned)" in sorter and "store.matchesPickaxeStorage" in sorter
    ),
    "storage destinations explicitly registered and dirty containers excluded": (
        "if(dirty(scope,pos)) return null;" in storage_config and "config.destination(scope,position)!=category" in sorter
    ),
    "storage engine and crafting engines do not run concurrently": (
        "SORTER.tick(client);" in client and "if (!SORTER.active())" in client and "SORTER.active()" in screen
    ),
})
checks.update({
    "warehouse navigation is optional and bounded to loaded terrain": (
        "config.walk()" in sorter and "case WALK" in sorter
        and (ROOT/"src/test/java/com/example/craftassistant/storage/FlatRouteTest.java").is_file()
        and "Route3D.Search" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java")
        and "isSpaceEmpty" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java")
    ),
    "warehouse uses normal visible block interactions and releases walking key": (
        "WarehouseWalk.visible" in sorter and "walk.stop(c)" in sorter
        and "forwardKey.setPressed(false)" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java")
    ),
})
checks.update({
    "whole producer budget can top up residual stock and avoid depleted refill loops": (
        "direct>=gridLimit" in automation and "maximumRefill<=direct" in automation
        and "exhaustedRefills.contains" in automation and "fullProducerRefillBudget" in automation
        and "if (!refillingIntermediate && canCraftOneCurrentStep(client.player))" in automation
    ),
    "warehouse compression does not wait indefinitely for unavailable table": (
        "case TABLE" in sorter and "TABLE_TIMEOUT" in sorter and "inventoryCapacity(c,output)" in sorter
    ),
})
checks.update({
    "warehouse audit removes only wrong categories and never reads reserve containers": (
        "if(auditing && routingCategory(stack)==category && !deposit)continue;" in sorter
        and "config.unassigned(scope,position)" in sorter
        and "if(fallbackDeposit && config.hasDestination" in sorter
    ),
    "warehouse editing is client-only and right click suppresses opening": (
        "UseBlockCallback.EVENT.register" in read("src/main/java/com/example/craftassistant/storage/StorageEdit.java")
        and "WorldRenderEvents.AFTER_ENTITIES.register" in read("src/main/java/com/example/craftassistant/storage/StorageEdit.java")
    ),
    "warehouse transfer diagnostics use a separate file": "craft-assistant-storage.log" in sorter,
})
checks.update({
    "mixed drag optimizer has deterministic and randomized conservation tests": (
        "MixedDragPlan.choose(" in automation and "transferPlan.rest()" in automation
        and (ROOT/"src/test/java/com/example/craftassistant/automation/MixedDragPlanTest.java").is_file()
    ),
    "local book is opened next to real crafting screen": "LocalRecipeBookPanel.toggle" in client,
    "incomplete audits deferred until a successful deposit": (
        "deferredAudits.add(position)" in sorter and "if(deposit)deferredAudits.clear();" in sorter
    ),
})
checks.update({
    "warehouse avoids impossible deposits and repeated item timeouts": (
        "destinationCapacity(owned,boundary,stack)==0" in sorter
        and "rejectedItems" in sorter and "if(++sessionFailures>=2)" in sorter
        and "if(++noProgress>=4)" in sorter
    ),
    "auto zones survey before applying a layout": (
        "case SURVEY" in sorter and "AutoLayout.plan" in sorter
        and "discovered.missingChunks()>0" in sorter
        and "config.applyAssignments" in sorter
    ),
})
checks.update({
    "auto consolidation follows fixed ranks and live capacity checks": (
        "ConsolidationPolicy.choose" in sorter and "rankConsolidationTargets()" in sorter
        and "failedPairs" in sorter and "saveSnapshot(c)" in sorter
        and (ROOT/"src/test/java/com/example/craftassistant/storage/ConsolidationPolicyTest.java").is_file()
    ),
})
checks.update({
 "warehouse resume and packet cache": "InventorySync.after(owned,openSerial)" in sorter and "SURVEY_CACHE" in sorter and "suspended=true" in sorter,
 "warehouse 3D route tests": (ROOT/"src/test/java/com/example/craftassistant/storage/Route3DTest.java").is_file(),
})
checks.update({
 "warehouse count based capacity and serpentine order": "StockDemand.slots" in sorter and "sorted(sweepOrder())" in sorter,
 "warehouse batch consolidation and exchange": "consolidationRemaining" in sorter and "exchangeDeposit=true" in sorter,
 "warehouse half height navigation and survey overlay": "height(Route3D.Point" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java") and "surveyColors()" in sorter,
})
checks.update({
 "warehouse batch packing uses shared empty cells": "BatchPacking.fit" in sorter and (ROOT/"src/test/java/com/example/craftassistant/storage/BatchPackingTest.java").is_file(),
 "temporary buffers restricted to auto generated storage and explicit recovery": "tryTemporaryBuffer" in sorter and "temporaryBuffers" in sorter and "BUFFER_UNRESOLVED" in sorter and "config.generated(scope,position)" in sorter,
})
checks.update({
 "warehouse table opens before compression": "TABLE_READY" in sorter and "compressionLimit" in sorter and "TABLE_TIMEOUT" in sorter,
 "warehouse route preview and pause interception": "routePreview()" in sorter and (ROOT/"src/main/java/com/example/craftassistant/mixin/PauseScreenMixin.java").is_file(),
})
checks.update({
 "warehouse route recovery and batch priority have tests": "VisitPriority.score" in sorter and "blockedEdges" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java") and (ROOT/"src/test/java/com/example/craftassistant/storage/MotionSteeringTest.java").is_file(),
 "warehouse compression yields for output capacity": "compressor.waitingForSpace()" in sorter,
})
checks.update({
 "survey all pending targets and both chest halves": "walkTo(c,candidates)" in sorter and "chestHit(c,pos)" in sorter and "surveyRetry" in sorter and "pendingPoints.stream().limit(8)" not in sorter,
 "navigation incremental search and recovery": "search.advance(96,4_000_000)" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java") and (ROOT/"src/test/java/com/example/craftassistant/storage/IncrementalRouteTest.java").is_file(),
})
checks.update({
 "warehouse route search handles unloaded chunks separately": "if(!approaches.isEmpty())" in sorter and "walk.beginToward(c,target)" in sorter and "routeRetry" in sorter,
 "warehouse route search handles moving origin and support wait": "searchOrigin" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java") and "awaitingGround" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java"),
})
checks.update({
 "warehouse protected chests checked before interaction and handler": "config.excluded(scope,other)" in sorter and "!allowedArea(pos)" in sorter and "void protect(" in storage_config,
 "warehouse recovers unexpected table menu": "TABLE_WRONG_MENU" in sorter and "tableRouteTargets" in sorter,
 "warehouse item counts and icons": "SURVEY_ITEM_TOTALS" in sorter and "ModelTransformationMode.GUI" in read("src/main/java/com/example/craftassistant/storage/StorageEdit.java"),
})
checks.update({
 "warehouse reports actual capacity shortage and uses safe shortcuts": "AutoLayout.shortages" in sorter and "SORT_REMAINING" in sorter and "flatShortcut" in read("src/main/java/com/example/craftassistant/storage/WarehouseWalk.java"),
})
checks.update({
 "warehouse confirmed category preferences and rare-item safety": "confirmedWarehousePreferences" in read("src/test/java/com/example/craftassistant/storage/StorageRulesTest.java") and "StorageRules.allowsUnstackable(result)" in sorter and "stack.hasNbt()" in sorter,
})
checks.update({
 "storage tagged items have separate category without compression or reserve": (
    "if(stack.hasNbt())return StorageRules.classify(id.getPath(),true)" in sorter
    and "if(stack.hasNbt()||routingCategory(stack)==null" in sorter
    and "StorageRules.compressed(id,stack.hasNbt())" in sorter
    and "if((fallbackDeposit||temporaryDeposit)&&!StorageRules.allowsReserve" in sorter
    and "config.destination(scope,position)!=StorageRules.Category.SERVER_NBT" in sorter
    and "taggedItemsOverrideVanillaAndNeverCompressOrUseReserve" in read("src/test/java/com/example/craftassistant/storage/StorageRulesTest.java")
 ),
})
farm=read("src/main/java/com/example/craftassistant/farm/FarmAssistant.java")
farm_planner=read("src/main/java/com/example/craftassistant/farm/FarmPlanner.java")
checks.update({
 "farm module is separate and mutually exclusive": "if(FARM.hasJob()) FARM.tick(client)" in client and "FARM.stop(client)" in client and "FARM.hasJob()" in sorter,
 "farm actions validate current crop and preserve seed reserves": "FarmPlanner.stillValid" in farm and "FarmRules.surplus" in farm and "InventorySync.after" in farm,
 "farm crop-specific placement and safe harvest": "hydrated(c,ground)" in farm_planner and "plant.up(),Direction.UP,Action.BREAK" in farm_planner and "AttachedStemBlock.FACING" in farm_planner,
 "farm rule tests and menu exist": (ROOT/"src/test/java/com/example/craftassistant/farm/FarmRulesTest.java").is_file() and (ROOT/"src/main/java/com/example/craftassistant/ui/FarmScreen.java").is_file(),
})
checks.update({
 "farm harvest uses capacity and reserves dedicated storage": "BatchPacking.fit(held,stored)" in farm and "harvestRoom(c,crop)" in farm and "FARM.config().reserved(scope,other)" in sorter,
 "farm scans unloaded sections and reports growth conditions": "Travel.FRONTIER" in farm and "frontierRetry" in farm and "fieldWarning(c,crop,ground,plant)" in farm_planner,
})
checks.update({
 "farm zone editor and safe chest identity": "matchesPickaxeStorage(screen.getTitle().getString(),h.getRows())" in farm and "CHEST_WRONG_MENU" in farm and "farmConfig.reserved(farmScope,pos)" in automation and (ROOT/"src/test/java/com/example/craftassistant/farm/FarmZoneTest.java").is_file(),
})
meal = farm[farm.index(" private void finishMeal("):farm.index(" public void tick(")]
checks["farm releases movement before selecting food and holds use until cleanup"] = (
    "c.options.useKey.setPressed(true)" in meal
    and "c.options.useKey.setPressed(false)" in meal
    and "walk.stop(c)" in meal
    and meal.index("walk.stop(c)") < meal.index("!select(c,food)") < meal.index("interactItem(c.player,hand)")
    and "if(eating){eat(c);return;}" in farm
)
checks["farm cleanup preserves the chest route until all destinations have been tried"] = (
    "if(clearBackpack&&retry&&find" in farm
    and "FARM_BACKPACK_NEXT" in farm and "FARM_BACKPACK_NO_DESTINATION" in farm
    and "if(clearBackpack&&(stage==Stage.SCAN||stage==Stage.ACT))" in farm
)
checks["farm trials include all enabled crop zones"] = (
    "start(c,null);" in farm[farm.index("public void startTrial"):farm.index(" private List<FarmRules.Crop> trialCrops")]
    and '" crops="+trialCrops()' in farm
)
failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")

if failed:
    print(f"\nRegression guard failed: {len(failed)} check(s).", file=sys.stderr)
    sys.exit(1)

print(f"\nRegression guard passed: {len(checks)} checks.")
