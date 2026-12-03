#!/usr/bin/env python3
"""Static regression guard and deterministic checks for Craft Assistant."""
from pathlib import Path
import sys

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
    "partial-resource crafting starts with the available current step": (
        "setMissing(missingForCurrentStep(client.player));" in automation
        and "Начинаю с доступных ресурсов" in automation
    ),
    "resource wait rescans after movement and on a timer": (
        "hasMovedSinceChestSearch(client.player)" in automation
        and "RESOURCE_RESCAN_INTERVAL_TICKS = 40" in automation
    ),
    "container search still supports chests, barrels and shulkers": all(
        token in automation for token in ("ChestBlock", "BarrelBlock", "ShulkerBoxBlock")
    ),
    "quick recipe can be assigned and launched from a configurable N key": (
        "setQuickRecipe(selectedForQuick)" in screen
        and "getQuickRecipe()" in client
        and "GLFW.GLFW_KEY_N" in client
        and "armQuickCraft(client, quickRecipe)" in client
    ),
    "recipe library search and adaptive settings UI remain present": (
        "initRecipePage" in screen
        and "rebuildFilter" in screen
        and "settingsTightWidth = innerWidth < 560" in screen
        and "settingsTightWidth && panelHeight >= 390" in screen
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

failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")

if failed:
    print(f"\nRegression guard failed: {len(failed)} check(s).", file=sys.stderr)
    sys.exit(1)

print(f"\nRegression guard passed: {len(checks)} checks.")
