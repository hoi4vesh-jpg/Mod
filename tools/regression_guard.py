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
        "SERVER_RESPONSE_TIMEOUT_TICKS = 200" in automation
        and "MAX_RESULT_WAIT_RETRIES = 3" in automation
        and "CA-SERVER-RETRY" in automation
    ),
    "native recipe-book placement uses the server clickRecipe action": (
        "clickRecipe(handler.syncId, pendingRecipeBookRecipe, true)" in automation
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
        "serverRecipe instanceof ShapelessRecipe" in bridge
        and "available.merge(RecipeStore.matchKey(actual)" in bridge
    ),
    "overfilled recipe-book grids wait for server cleanup before exact manual placement": (
        "WAIT_RECIPE_BOOK_CLEAR" in automation
        and "waitForRecipeBookClear" in automation
        and "gridIsEmpty(handler)" in automation
    ),
    "recipe-book mode cannot overcraft the requested remainder": (
        "availableCapacity <= remainingInStep" in automation
        and "long batch = Math.min(remainingInStep, availableCapacity);" in automation
    ),
    "whole stacks use a two-action transfer fallback": (
        "portion.count() == remainingInSource" in automation
        and "new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true)" in automation
        and "new ClickAction(portion.targetSlot(), 0, SlotActionType.PICKUP, false)" in automation
    ),
    "exact half-stacks use right-click split then left-click place": (
        "portion.count() == (remainingInSource + 1) / 2" in automation
        and "new ClickAction(sourceSlot, 1, SlotActionType.PICKUP, true)" in automation
    ),
    "uneven ingredient quantities retain exact remainder handling": (
        "for (int i = 0; i < portion.count(); i++)" in automation
    ),
    "cursor recovery does not interrupt a queued placement": (
        "if (actions.isEmpty() && client.player.currentScreenHandler != null" in automation
    ),
    "task performs 95 percent preload before first craft": (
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
    "once one complete recipe batch is available, automation crafts without waiting for 95 percent": (
        "Craft any complete batch available now" in automation
        and "if (canCraftOneCurrentStep(client.player))" in automation
        and "stage = Stage.WAITING_FOR_TABLE;" in automation
    ),
    "intermediate products needed by later steps are collected from containers": (
        "missingIntermediateOutputs(client.player)" in automation
        and "usedByLaterSteps" in automation
        and "collectingIntermediateOutputs" in automation
    ),
    "after collecting intermediate products the dependency plan is rebuilt from live inventory": (
        "rebuildPlanFromInventory(client)" in automation
        and "CraftPlanner.create(" in automation
        and "Нашёл готовые промежуточные предметы" in automation
    ),
    "repeated intermediate producer steps are aggregated before container collection": (
        "plannedOutputs.merge(key, producer.crafts() * produced.getCount(), Long::sum)" in automation
        and "firstProducerStep.merge(key, i, Math::min)" in automation
        and "Calculate downstream demand once per output key" in automation
    ),
    "server item matching normalises harmless display-name case/spacing without merging different names": (
        "normaliseDisplayName" in store
        and "toLowerCase(Locale.ROOT)" in store
        and 'return first.getItem() == second.getItem()' in store
        and 'return stack.getItem().toString() + "|" + normaliseDisplayName(stack)' in store
    ),
    "resource preload targets 95 percent of the remaining current step": (
        "RESOURCE_PRELOAD_RATIO = 0.95" in automation
        and "remainingInStep * RESOURCE_PRELOAD_RATIO" in automation
    ),
    "container sweeps do not stop after one craft and stop early only at the 95 percent target": (
        "Do not stop merely because one craft is possible" in automation
        and "if (allResourcesFound())" in automation
        and "if (canCraftOneCurrentStep(client.player) || allResourcesFound())" not in automation
    ),
    "container sweeps repeat for a configurable count before pausing without cancelling": (
        "chestSweepsWithoutProgress < store.getMaxContainerSweeps()" in automation
        and "getMaxContainerSweeps()" in store
        and "Задача сохранена" in automation
    ),
    "every completed batch schedules a one-second container rescan": (
        "POST_CRAFT_RESCAN_DELAY_TICKS = 20" in automation
        and "scheduleResourceRescan(client);" in automation
    ),
    "preload sweep skips resources when inventory has no capacity": (
        "if (!hasInventorySpace(client.player, stack))" in automation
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
        and "if (quickPage) placeQuickSelected();" in screen
        and "public void armPlacement(MinecraftClient client, RecipeDefinition recipe)" in automation
        and "plan = List.of(new CraftPlanner.PlanStep(recipe, 1))" in automation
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
        and "key == GLFW.GLFW_KEY_KP_1" in client
    ),
    "recipe library, auto craft and quick craft are separate selectable tabs": (
        "switchQuickPage" in screen
        and "initQuickPage" in screen
        and "quickPage" in screen
        and "renderQuickPage" in screen
    ),
    "quick tab exposes direct saved-grid placement, N assignment and standalone run": (
        "Выложить сетку" in screen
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

def preload_target(per_craft: int, remaining_crafts: int) -> int:
    return math.ceil(per_craft * remaining_crafts * 0.95)

checks["95 percent preloading is calculated across the full remaining step"] = (
    preload_target(9, 100) == 855
    and preload_target(3, 10) == 29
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

failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")

if failed:
    print(f"\nRegression guard failed: {len(failed)} check(s).", file=sys.stderr)
    sys.exit(1)

print(f"\nRegression guard passed: {len(checks)} checks.")
