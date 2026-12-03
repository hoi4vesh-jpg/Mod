# Craft Assistant 0.1.0-alpha.11 — Minecraft Java 1.20.0

Client-side Fabric mod for Minecraft Java 1.20.0. It records server-visible 3×3 crafting recipes and automates crafting through ordinary client/server inventory interactions. The server does not need the mod.

## Alpha.11 changes

- Uses the vanilla Minecraft recipe-book protocol whenever a recorded recipe can be resolved to a server-synchronised crafting recipe. The mod calls `ClientPlayerInteractionManager.clickRecipe(syncId, recipe, true)`, equivalent to shift-clicking the recipe-book entry to fill the grid with the maximum supported ingredients.
- Stores the recipe's server recipe identifier in each saved entry. Existing alpha.8–alpha.10 recipe files remain readable; old entries attempt to recover their recipe ID by matching their saved 3×3 ingredients and output against the client's synchronised recipe manager.
- Waits for the server to populate the grid, validates the real recipe against the filled grid, calculates the actual number of crafts in the grid (position-aware for shaped recipes and item-count aggregated for shapeless recipes), then shift-clicks the result slot to move output into inventory.
- If recipe-book placement exceeds the remaining target quantity, the mod waits until the grid is confirmed empty before switching to exact manual placement; it does not race a cleanup click against a new fill.
- Recipe-book placement is used only when the maximum available fill will not exceed the requested remaining amount. Smaller exact quantities retain the precise manual fallback rather than silently overcrafting.
- If the server does not answer the recipe-book fill, the mod records `CA-RECIPEBOOK-FILL`; if it fills ingredients but does not calculate the output, it records `CA-RECIPEBOOK-OUTPUT` and preserves the grid for inspection.
- Manual placement remains available for server-defined crafting recipes that are not present in the client's recipe manager.
- Added a configurable-by-Minecraft-controls quick-craft key with default N. In Settings, select a recipe and choose `N: Назначить выбранный рецепт`. Press N in the world or at a crafting table to run a maximum-size batch of that recipe; it uses the normal multi-step planner and resource recovery.
- The quick-craft key appears in Options → Controls → Craft Assistant and can be rebound to another key.
- Diagnostics now include the stored recipe ID and whether the current batch used the native recipe-book path.

## Quick recipe hotkey

1. Open the recipe library with G and select the recipe you want to use as a shortcut.
2. Open Settings and click `N: Назначить выбранный рецепт`.
3. Press N in the world or while a crafting table is open. The shortcut requests up to one grid-sized batch (up to 64 recipe operations), uses the same resource search and multi-step planning, and pauses for missing materials rather than deleting the task.
4. Rebind N from Options → Controls → Craft Assistant if another key is more convenient.

## Native recipe book versus fallback

When a recipe exists in the server-synchronised vanilla recipe manager, Craft Assistant asks the server to fill the crafting grid using Minecraft's own recipe-book placement. This should match the same result as shift-clicking the recipe entry manually and avoids sending one click per ingredient. A recorded recipe that has no matching recipe-book identifier falls back to the mod's exact slot-placement routine.

The recipe-book path uses craft-all only when its maximum fill does not exceed the remaining requested quantity. When the remaining request is smaller than the available maximum, the exact manual route is used to avoid producing extra items.

## Existing features retained

- Adaptable two-page recipe library and settings interface.
- Manual interval (0–20 ticks), click burst (1–32) and automatic speed calibration based on visible result latency.
- Search of nearby chests, barrels and shulker boxes; rescans after movement and periodically while waiting.
- Progressive crafting from resources currently available for the active recipe step.
- Cursor recovery, stop hotkey H and diagnostic log at `.minecraft/config/craft-assistant-diagnostics.log`.

## Diagnostics

If the server still does not fill the grid or show the result, send `.minecraft/config/craft-assistant-diagnostics.log`. The important new codes are `CA-RECIPEBOOK-FILL` and `CA-RECIPEBOOK-OUTPUT`. The log includes the exact recipe ID, active stage, cursor and grid contents.

## Limitations

- The native recipe-book path requires the recipe to be present in the server-synchronised client recipe manager and usable by the player's recipe book. Recipes that are not synchronised use the manual fallback.
- Some server plugins implement custom crafting outside Minecraft's recipe manager. A client cannot send a vanilla recipe-book click for a recipe that the server has not registered/synchronised; the manual fallback may be required.
- Quick craft N runs the selected recipe through the multi-step planner and is intended for a maximum grid-sized batch. It does not add custom server recipes or bypass server cooldowns/anti-cheat.
- Nearby container search is limited to loaded containers in the configured radius and normal server interaction range. It does not walk to remote containers or bypass protections.
- Furnace-like crafting outputs are handled as crafting recipes. Automated smelting and fuel management are not included.

## Install and build

Install Fabric Loader and Fabric API for Minecraft 1.20.0, then put the JAR in the `mods` folder used by the TLauncher Fabric profile. Target: Minecraft 1.20.0, Yarn 1.20+build.1, Fabric Loader 0.14.21, Fabric API 0.83.0+1.20, Java 17, Fabric Loom 1.6.12.