# Craft Assistant 0.1.0-alpha.6 — Minecraft Java 1.20.0

Client-side Fabric mod for Minecraft Java 1.20.0. It records server-visible 3×3 crafting recipes and automates crafting with ordinary client slot interactions. The server does not need the mod.

## Alpha.6 changes

- Responsive recipe library layout: narrower fixed panels, separated labels and fields, clipped text, clearer spacing, searchable list and paging.
- Batch planning now derives the batch size from the available count of every ingredient, including repeated ingredients used in more than one crafting-grid cell. It will craft the available portion instead of attempting an impossible full batch.
- Recipe matching first uses full ItemStack equality and can fall back to matching item identity plus displayed name, allowing lookup of server items that carry additional harmless NBT.
- Missing resources no longer cancel the plan. The mod pauses, checks the inventory periodically, automatically retries nearby containers, and resumes when at least one craft can be made.
- Container search supports chests, barrels and shulker boxes within the selected 1–5 block radius and normal interaction range. It transfers matching stacks with quick-move and retries partial transfers from the same container slot.
- Result pickup uses Shift+Left Click first. If the server does not implement quick-move on the result slot, the mod tries a normal pickup. If the inventory is full, the job waits for space instead of discarding the plan.
- After a batch, leftover ingredients are returned to the inventory; the number of completed crafts is based on the actual output count observed in the inventory.

## Use

1. Open a normal crafting table, put a recipe into the 3×3 grid, wait until the server displays the result, then press R or click the visible “Записать рецепт [R]” button.
2. Record each recipe in the chain at least once. Recipes remain in `.minecraft/config/craft-assistant-recipes.json`.
3. Open the assistant with G, search and select the target recipe, set the requested quantity and optional label/group/level, then press Start.
4. If resources are missing, the mod searches nearby accessible chests, barrels and shulker boxes. If it still cannot find enough, it keeps the plan paused and checks again. Put the items in your inventory or in a nearby container; when resources are available, open a crafting table and the job resumes.
5. Keep the 3×3 grid empty when starting or resuming. Do not manually move items while automation is actively placing them. Press H to stop.

## Controls

| Control | Action |
|---|---|
| G | Open recipe library |
| R on crafting screen | Record current server recipe |
| “Записать рецепт [R]” button | Record without keyboard shortcut |
| H | Emergency stop |

## Important limitations

- The mod cannot discover recipes the server does not expose. Record each required recipe by displaying its result in the ordinary crafting table.
- Container search only works for containers loaded in the client world and accessible by ordinary Minecraft interaction range/line of sight. A configurable radius does not let the client open distant containers through walls or walk to them.
- The server may apply its own crafting cooldowns, recipe conditions, anti-cheat rules or custom slot behavior. The mod uses normal client slot clicks and does not bypass server checks.
- For custom items, matching uses the full ItemStack when possible and item identity plus displayed name as a fallback. If a server uses the same item ID and same displayed name for two logically different items, the client may not be able to distinguish them from visible data alone.
- A large batch is limited by the number of ingredients available and the 3×3 grid slot capacities. If the server only permits one craft per click, the mod falls back to one result at a time; it cannot force the server to accept a batch.
- Test with a small quantity first, make sure your inventory has free space, and keep the player near the workbench and containers.

## Install

Install Fabric Loader and Fabric API for Minecraft 1.20.0, then put the installable Craft Assistant JAR into the `mods` folder used by the TLauncher Fabric profile. The server does not need a mod.

## Build

Target: Minecraft 1.20.0, Yarn 1.20+build.1, Fabric Loader 0.14.21, Fabric API 0.83.0+1.20, Java 17, Fabric Loom 1.6.12.