# Craft Assistant 0.1.0-alpha.8 — Minecraft Java 1.20.0

Client-side Fabric mod for Minecraft Java 1.20.0. It records recipes shown in a normal 3×3 crafting table and performs the inventory actions locally through standard Minecraft slot interactions. The server does not need the mod.

## Alpha.8 changes

- Compact two-page recipe manager designed for scaled Minecraft GUI resolutions, including GUI scale 4.
- Automatically returns an item carried by the screen cursor into the player inventory before opening a crafting table or continuing a task. This also applies when the task is stopped with H.
- If the crafting grid contains old items, the executor tries to return them to the player inventory instead of terminating immediately.
- When the task is waiting for a crafting table, the client searches for a nearby vanilla crafting table and attempts to open it.
- The exact selected target recipe is passed directly into the planner. Duplicate recipes are not resolved by output name for the requested target.
- Recipe records retain the output count and the count in each occupied 3×3 input slot. Recipes with the same item and inputs but different output counts are stored separately.
- Intermediate recipe selection prefers exact ItemStack/NBT matches; if only loose matches remain, configured recipe level and recency are used.
- Recoverable conditions pause/retry. Fatal failures receive an error code and write a state snapshot to `.minecraft/config/craft-assistant-diagnostics.log`.

## Use

1. Open a normal crafting table, lay out the recipe, wait for the server to display the result, then press R or click the record button.
2. Record all recipes that make up the crafting chain. The saved library is in `.minecraft/config/craft-assistant-recipes.json`.
3. Press G, select the exact target recipe in the Recipes page, then open Settings and set the quantity and container radius. Save and press Start.
4. The mod tries to open a nearby vanilla crafting table itself. Keep within normal interaction reach. If resources are missing, it checks nearby chests, barrels and shulker boxes; if necessary it pauses and retries after resources are replenished.
5. Press H to stop. If a carried stack is present, the mod tries to place it safely into the inventory before stopping.

## Controls

| Control | Action |
|---|---|
| G | Open recipe library |
| R on crafting screen | Record the recipe currently shown by the server |
| H | Stop automation |

## Diagnostics

If a task cannot be recovered, the on-screen status reports a short error code. Send the complete `.minecraft/config/craft-assistant-diagnostics.log` file to the developer. It records the actual recipe step and inventory/cursor state and should make failures reproducible. It does not contain passwords or account credentials.

## Limitations

- The client cannot discover server recipes that are not displayed in a crafting interface. Each required recipe must be recorded once.
- The selected target recipe is exact. For intermediate ingredients where multiple saved recipes can create the same logically named item, exact item/NBT match is preferred; if the server gives indistinguishable item stacks different recipes, choose/configure their levels to disambiguate them.
- The mod detects nearby vanilla crafting tables and searches nearby chests/barrels/shulker boxes. It does not walk to remote blocks, open containers through walls, bypass protection plugins, or override server cooldowns/anti-cheat.
- Items named like furnaces are treated as ordinary crafting outputs. This build does not automate furnace smelting recipes or fuel management; it automates recorded 3×3 crafting recipes.
- The server may reject unusually fast or non-standard slot actions. The executor verifies inventory changes, attempts safe recovery and logs unrecoverable states; it cannot force server acceptance.
- Start with a small quantity and keep free inventory space available.

## Install and build

Install Fabric Loader and Fabric API for Minecraft 1.20.0, then put the JAR in the `mods` folder used by the TLauncher Fabric profile. Target: Minecraft 1.20.0, Yarn 1.20+build.1, Fabric Loader 0.14.21, Fabric API 0.83.0+1.20, Java 17, Fabric Loom 1.6.12.