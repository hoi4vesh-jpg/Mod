# Craft Assistant 0.1.0-alpha.10 — Minecraft Java 1.20.0

Client-side Fabric mod for Minecraft Java 1.20.0. It records server-visible 3×3 crafting recipes and automates crafting through ordinary client inventory interactions. The server does not need the mod.

## Alpha.10 changes

- Rebuilt the Settings layout so each label is placed on a separate line above its input. Wide screens use one row for quantity/radius/interval/burst; narrow screens use a second row. The compact layout is selected using both GUI width and height so the controls do not overlap the footer.
- Added Auto/Manual speed mode. Auto starts at 2 actions per client tick, uses the selected burst size as an upper limit, and adjusts its burst and interval after observing the time until the server-visible crafting result appears. Slow/no response reduces the burst and increases the interval for subsequent batches.
- Manual speed mode supports 0–20 ticks between bursts and 1–32 slot actions per client tick. Zero interval means send the configured burst on each client tick without an extra wait.
- Changed the action queue from one click per several ticks to configurable bursts. This is especially important for uneven ingredient amounts that still require several right-click placements.
- Optimized ingredient placement: a whole required stack is moved with two left-click actions; an exact half-stack is split using right-click on the source and placed with one left-click; arbitrary uneven counts remain exact and use right-clicks only for the required remainder.
- Preserved the progressive crafting behavior: start with materials available for the current recipe step, pause only when the next craft cannot be made, rescan nearby containers after movement and periodically, and resume when items enter the player inventory.
- Kept the extended wait/retry path for servers that update the crafting result slowly. If no server-visible result arrives, the mod retains the ingredients in the grid and writes diagnostic information instead of blindly re-placing them.
- The GitHub Actions regression guard now verifies click burst pacing, auto calibration, whole/half/uneven stack placement, adaptive UI, exact target recipe selection, partial-resource crafting and container rescanning before Gradle compilation.

## Settings

| Setting | Range | Meaning |
|---|---:|---|
| Auto speed | On/Off | Adapts action burst and interval to observed crafting-result response |
| Interval | 0–20 ticks | Manual mode: extra wait between action bursts; 0 means no extra wait |
| Clicks/tick | 1–32 | Manual burst size; in Auto mode this is the maximum burst size |
| Container radius | 1–5 blocks | Nearby loaded chests, barrels and shulker boxes |

Auto mode starts conservatively at two slot actions per tick. When the expected result appears quickly, the next batch may use a larger burst; when the response is slow, the mod reduces the burst and adds a delay. This measures the visible crafting-result response, not a direct network ping, and cannot override server cooldowns or anti-cheat rules.

## Use

1. Open a normal crafting table, lay out the recipe, wait for the server to display the result, then press R or click the record button.
2. Record all recipes that make up the crafting chain. Recipes remain in `.minecraft/config/craft-assistant-recipes.json`.
3. Press G, select the target recipe, then open Settings. Choose Auto or Manual, set the burst cap/interval and container radius, save and start.
4. The mod opens a nearby vanilla crafting table, crafts the amount supported by current inventory, and pauses when it needs materials.
5. When paused, move toward another area with containers or collect dropped materials. The mod rescans its surroundings and continues as soon as it has enough items for one craft of the current step.
6. Press H to stop.

## Regression guard and diagnostics

`tools/regression_guard.py` runs deterministic checks for speed settings and transfer-count examples (full stack, exact half, uneven count), and checks that prior recipe-selection, cursor, crafting-chain and container-search behaviors remain present. GitHub Actions runs this guard before Gradle compilation.

Unrecoverable runtime errors are written to `.minecraft/config/craft-assistant-diagnostics.log`. Send this file if the server still rejects a recipe; it includes the active plan step, expected ingredients, screen and cursor state.

## Limitations

- The client cannot discover server recipes that are not displayed in a crafting interface. Each required recipe must be recorded once.
- A dropped resource is usable only after Minecraft picks it up into the player's inventory.
- Container search is limited to loaded containers in the selected radius and normal server interaction range. The mod does not walk to remote containers or bypass protections.
- Furnace-like items are still treated as crafting outputs. Automated smelting and fuel management are not included.
- Auto speed adapts to visible result timing; it cannot detect or bypass every server-side anti-cheat/cooldown rule. If the server continues to reject fast input, disable Auto and increase the manual interval.

## Install and build

Install Fabric Loader and Fabric API for Minecraft 1.20.0, then put the JAR in the `mods` folder used by the TLauncher Fabric profile. Target: Minecraft 1.20.0, Yarn 1.20+build.1, Fabric Loader 0.14.21, Fabric API 0.83.0+1.20, Java 17, Fabric Loom 1.6.12.