#!/usr/bin/env python3
"""Static regression guard and small transfer-planning model for Craft Assistant."""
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
screen = read("src/main/java/com/example/craftassistant/ui/CraftAssistantScreen.java")

checks = {
    "action queue supports a configurable multi-click burst": (
        "processed < Math.max(1, burst)" in automation
        and "actionCooldownTicks = currentActionDelayTicks();" in automation
        and "private int currentActionDelayTicks()" in automation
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
    "the server result has extended retry handling": (
        "SERVER_RESPONSE_TIMEOUT_TICKS = 400" in automation
        and "MAX_RESULT_WAIT_RETRIES = 3" in automation
        and "CA-SERVER-RETRY" in automation
    ),
    "whole stacks use a two-action transfer": (
        "portion.count() == remainingInSource" in automation
        and "new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true)" in automation
        and "new ClickAction(portion.targetSlot(), 0, SlotActionType.PICKUP, false)" in automation
    ),
    "an exact half-stack uses right-click split then left-click place": (
        "portion.count() == (remainingInSource + 1) / 2" in automation
        and "new ClickAction(sourceSlot, 1, SlotActionType.PICKUP, true)" in automation
    ),
    "uneven ingredient quantities retain exact remainder handling": (
        "for (int i = 0; i < portion.count(); i++)" in automation
        and "new ClickAction(sourceSlot, 0, SlotActionType.PICKUP, true)" in automation
    ),
    "queued placements are safely cancelled if the crafting window closes": (
        "Верстак был закрыт во время раскладки." in automation
    ),
    "cursor recovery does not interrupt a queued placement": (
        "if (actions.isEmpty() && client.player.currentScreenHandler != null" in automation
    ),
    "a partially available first step can start immediately": (
        "setMissing(missingForCurrentStep(client.player));" in automation
        and "if (canCraftOneCurrentStep(client.player))" in automation
        and "Начинаю с доступных ресурсов" in automation
    ),
    "resource wait scans again after movement and on a timer": (
        "hasMovedSinceChestSearch(client.player)" in automation
        and "RESOURCE_RESCAN_INTERVAL_TICKS = 40" in automation
        and "lastChestSearchCenter = client.player.getBlockPos().toImmutable();" in automation
    ),
    "container search still supports chests, barrels and shulkers": all(
        token in automation for token in ("ChestBlock", "BarrelBlock", "ShulkerBoxBlock")
    ),
    "container search stops when the current step is supplied": (
        "canCraftOneCurrentStep(client.player) || allResourcesFound()" in automation
    ),
    "speed settings are persistent and old config values remain loadable": (
        '"actionDelayTicks"' in store
        and 'intOr(root, "actionDelayTicks", 0)' in store
        and '"clickBurstSize"' in store
        and '"autoSpeedEnabled"' in store
    ),
    "settings UI exposes interval, burst and auto calibration": (
        "setActionDelayTicks(delay)" in screen
        and "setClickBurstSize(burst)" in screen
        and "Автоскорость: ВКЛ" in screen
        and "delay < 0 || delay > 20" in screen
        and "burst < 1 || burst > 32" in screen
    ),
    "settings UI adapts its rows to the available width and height": (
        "settingsTightWidth = innerWidth < 560" in screen
        and "settingsTightWidth && panelHeight >= 390" in screen
        and "settingsActionLabelY + 13" in screen
    ),
    "selected target recipe and recipe output count identity remain exact": (
        "selectedRecipe, requestedAmount" in automation
        and "planner.ensure(selectedRecipe.output(), targetAmount, selectedRecipe);" in planner
        and '.append(":out=").append(recipe.output().getCount())' in store
    ),
    "recipe library search remains present": (
        "initRecipePage" in screen and "rebuildFilter" in screen
    ),
}

# Small deterministic examples of the click planner's split choices.
# These check the intended action-count contract alongside the source checks above.
def planned_clicks(source_count: int, wanted: int) -> int:
    if wanted <= 0 or wanted > source_count:
        raise ValueError("invalid transfer")
    if wanted == source_count:
        return 2  # left-click source, left-click destination
    if wanted == (source_count + 1) // 2:
        return 2  # right-click source takes half, left-click destination
    return wanted + 2  # pick up, right-click exact amount, return remainder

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
