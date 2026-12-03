# Craft Assistant 0.1.0-alpha.7 — Minecraft Java 1.20.0

Client-side Fabric mod for Minecraft Java 1.20.0. It records recipes shown in a normal 3×3 crafting table and performs the inventory actions locally through standard Minecraft slot interactions. The server does not need the mod.

## Alpha.7 changes

- Replaced the two-column fixed-size window with separate Recipes and Settings pages. It adapts to the actual scaled Minecraft GUI dimensions, including narrow windows caused by GUI scale 4.
- The executor no longer treats a non-empty mouse cursor as an error. Before and after moving ingredients it tries to return carried stacks into the original or another compatible inventory slot. On stop it makes the same recovery attempt.
- If the crafting grid contains old items, the executor tries to return them to the player inventory instead of terminating immediately.
- When the task is waiting for a crafting table, the client searches for a nearby vanilla crafting table and attempts to open it. It still respects the server's interaction checks and normal interaction range.
- The requested target recipe is passed into the planner as the exact selected RecipeDefinition. It is not re-selected by output name from the recipe library. For intermediate ingredients the planner prefers exact ItemStack/NBT matches; if only loose matches remain, it uses configured recipe level and recency.
- Recipe output stack count and every occupied crafting-grid slot's stack count are retained. The plan calculates crafts from output count and per-slot ingredient counts, including the same item used in multiple grid positions.
- Recoverable conditions (missing resources, no crafting table in reach, cursor return, unavailable output space) pause or retry rather than being treated as an immediate hard failure.
- Fatal errors are written with a state snapshot to `.minecraft/config/craft-assistant-diagnostics.log`: error code, stage, selected recipe, step, expected ingredients, cursor stack, current screen and crafting-grid contents.

## Use

1. Open a normal crafting table, lay out the recipe, wait for the server to display the result, then press R or click the record button.
2. Record all recipes that make up the crafting chain. The saved library is in `.minecraft/config/craft-assistant-recipes.json`.
3. Press G, select the exact target recipe in the Recipes page, then open Settings and set the quantity and container radius. Save and press Start.
4. The mod will try to open a nearby vanilla crafting table itself. Keep within normal interaction reach. If resources are missing, it checks nearby chests, barrels and shulker boxes; if necessary it pauses and retries after resources are replenished.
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