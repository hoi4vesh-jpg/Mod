# Craft Assistant 0.1.0-alpha.9 — Minecraft Java 1.20.0

Client-side Fabric mod for Minecraft Java 1.20.0. It records server-visible 3×3 crafting recipes and automates crafting through ordinary client inventory interactions. The server does not need the mod.

## Alpha.9

- Added configurable click interval in Settings: 1–20 ticks between inventory slot actions. Lower is faster; higher gives slower servers more time to process each click. Default: 3 ticks. The setting is stored in the existing recipe config and old alpha.8 configs default safely to 3.
- The executor now sends one inventory click at a time instead of a burst of up to 32 clicks in a single client tick.
- Server crafting-result waits are extended to 20 seconds per check and retried up to three times before a clear diagnostic error is raised.
- The task starts with resources already available for the current recipe step, even when later steps in the chain still lack resources.
- When materials run out, the executor searches for only the materials needed to perform at least one craft of the current step. It continues in partial batches instead of waiting for all resources required by the entire chain.
- While waiting for materials, the player inventory is checked continuously. Nearby containers are rescanned every 2 seconds and immediately after moving at least 2 blocks from the previous search area. Picked-up drops such as cobblestone are therefore noticed when they enter the inventory.
- Container searches still support chests, barrels and shulker boxes; the search is refreshed around the player's current position.
- Added a static regression guard in `tools/regression_guard.py`. GitHub Actions runs it before Gradle compilation and verifies critical behaviors from previous releases and alpha.9 additions.

## Use

1. Open a normal crafting table, lay out the recipe, wait for the server to display the result, then press R or click the record button.
2. Record all recipes that make up the crafting chain. Recipes remain in `.minecraft/config/craft-assistant-recipes.json`.
3. Press G, select the target recipe, then open Settings. Configure quantity, container radius and click delay. Save and press Start.
4. Begin near a crafting table and within reach of your resource containers. The mod opens a nearby vanilla crafting table, crafts what it can, and pauses when it needs materials.
5. When paused, move toward another area with chests or collect dropped materials. The mod rescans its surroundings and continues as soon as it has enough items for one craft of the current step.
6. Press H to stop.

## Click interval

| Value | Approximate rate |
|---|---|
| 1 tick | Fastest, about 10 clicks/second due to one tick of spacing |
| 3 ticks | Default, about 5 clicks/second |
| 5 ticks | Slower, about 3.3 clicks/second |
| 10 ticks | Conservative, about 1.8 clicks/second |
| 20 ticks | Slowest, about 1 click/second |

These are client-side spacing targets, not a guarantee of server acceptance. If a server has cooldowns, start at 5–10 ticks and lower the delay gradually.

## Regression guard and diagnostics

`tools/regression_guard.py` checks that click pacing, cursor-safe queued placement, server result retries, partial-step crafting, movement-based rescans, supported container types, exact recipe selection, recipe output identity and the UI speed setting remain present. GitHub Actions runs these checks and then compiles the Fabric mod.

Unrecoverable runtime errors are written to `.minecraft/config/craft-assistant-diagnostics.log`. Send this file if the server still rejects a recipe; it includes the active plan step, expected ingredients, screen and cursor state.

## Limitations

- The client cannot discover server recipes that are not displayed in a crafting interface. Each required recipe must be recorded once.
- A dropped resource is usable only after Minecraft picks it up into the player's inventory.
- Container search is limited to loaded containers in the selected radius and normal server interaction range. The mod does not walk to remote containers or bypass protections.
- Furnace-like items are still treated as crafting outputs. Automated smelting and fuel management are not included.
- The server may enforce recipe cooldowns or anti-cheat checks. The configurable interval and longer waits reduce timing issues but cannot force the server to accept an action.

## Install and build

Install Fabric Loader and Fabric API for Minecraft 1.20.0, then put the JAR in the `mods` folder used by the TLauncher Fabric profile. Target: Minecraft 1.20.0, Yarn 1.20+build.1, Fabric Loader 0.14.21, Fabric API 0.83.0+1.20, Java 17, Fabric Loom 1.6.12.