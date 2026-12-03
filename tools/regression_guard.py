#!/usr/bin/env python3
"""Static regression guard for Craft Assistant.

This intentionally checks integration invariants which are easy to regress when
editing the client state machine. Gradle compilation still runs afterwards.
"""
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
    "slot clicks are paced by the saved delay": (
        "actionCooldownTicks = store.getActionDelayTicks();" in automation
        and "ClickAction action = actions.removeFirst();" in automation
    ),
    "cursor recovery does not interrupt a queued placement": (
        "if (actions.isEmpty() && client.player.currentScreenHandler != null" in automation
    ),
    "queued placements are safely cancelled if the crafting window closes": (
        "Верстак был закрыт во время раскладки." in automation
    ),
    "server result wait is extended and retried": (
        "SERVER_RESPONSE_TIMEOUT_TICKS = 400" in automation
        and "MAX_RESULT_WAIT_RETRIES = 3" in automation
        and "CA-SERVER-RETRY" in automation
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
    "container search stops as soon as the current craft step is supplied": (
        "canCraftOneCurrentStep(client.player) || allResourcesFound()" in automation
    ),
    "speed setting is persisted and backward compatible": (
        '"actionDelayTicks"' in store
        and 'intOr(root, "actionDelayTicks", 3)' in store
        and "setActionDelayTicks(int ticks)" in store
    ),
    "selected target recipe is still passed exactly to the planner": (
        "selectedRecipe, requestedAmount" in automation
        and "planner.ensure(selectedRecipe.output(), targetAmount, selectedRecipe);" in planner
    ),
    "recipe output count remains part of recipe identity": (
        '.append(":out=").append(recipe.output().getCount())' in store
    ),
    "settings screen exposes delay and validates 1..20": (
        "delayField" in screen
        and "setActionDelayTicks(delay)" in screen
        and "delay < 1 || delay > 20" in screen
    ),
    "recipe list and search UI remain present": (
        "initRecipePage" in screen and "rebuildFilter" in screen
    ),
}

failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(f"[{'PASS' if ok else 'FAIL'}] {name}")

if failed:
    print(f"\nRegression guard failed: {len(failed)} check(s).", file=sys.stderr)
    sys.exit(1)

print(f"\nRegression guard passed: {len(checks)} checks.")
