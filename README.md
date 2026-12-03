# Craft Assistant 0.1.0-alpha.15 — Minecraft Java 1.20.0

Client-side Fabric mod for Minecraft Java 1.20.0. It records server-visible 3×3 crafting recipes and automates crafting through ordinary client/server inventory interactions. The server does not need the mod.

## Alpha.15 changes

- Makes the container-pass boundary explicit in the automation state. A crafting batch cannot start while a pass is in progress.
- A pass ends early only when the configured 95% resource target is reached. The fact that there are enough items for one craft does **not** end the scan or cause an early craft.
- If the 95% target is not reached, the mod continues through the entire nearby candidate list. Only after the last accessible container has been checked does it attempt crafting from the resources collected so far.
- At the end of the first full pass, if the inventory has enough for at least one complete recipe batch, crafting starts immediately even when the 95% target was not reached. If it cannot make one complete craft, it keeps the collected items and waits for more resources or a new container area.
- After a successful batch, the mod waits one second and starts another container pass. The configured **Обходы** limit applies to these post-batch replenishment passes.
- Moving to another container area or manually adding relevant resources now schedules a new complete pass before crafting resumes; it does not skip straight to the crafting table merely because one recipe can be made from the current inventory.
- Diagnostics record whether a container pass is active/completed, whether the 95% target ended it, and how many nearby containers were visited.

## Alpha.14 changes

- First-pass resource collection now searches for ready-made intermediate products and ingredients for the earliest remaining recipe step in the same container sweep. The first pass no longer reopens the same containers merely to approach 95 percent.
- After that first pass, the dependency plan is rebuilt from the actual inventory. If at least one full craft is possible, it starts immediately. If no single craft is possible, the task pauses with collected items retained until the player reaches a new container area or inventory resources change.
- Additional container sweeps are retained for post-batch replenishment only. They are controlled by the existing **Обходы** setting and begin after at least one successful crafting batch.
- Intermediate-item lookup now considers only the current and future plan steps, and uses the remaining craft count for the active step. Already completed intermediate producers are not searched again.
- Added SavedRecipeGrid, an independent 3×3 server-recipe matcher that does not require the recipe to exist in Minecraft's vanilla RecipeManager. It verifies each saved grid position, item identity/name, per-cell count and empty cells.
- Custom recipe placement now enters a dedicated grid-confirmation stage after inventory clicks. The mod checks the actual crafting table against the locally recorded pattern before it waits for the server output.
- Added separate error codes for grid mismatch, wrong output and a matching grid that receives no server result. Diagnostics now include the actual output slot and all nine live grid cells.
- The client UI's **КНИГА РЕЦЕПТОВ** tab now displays saved server recipes on the left and a 3×3 pattern plus output preview on the right. `Заполнить сетку` places the selected saved pattern into the normal crafting table.
- Recipe recording now explains that the recipe is stored in the local server-recipe book; a vanilla recipe-book ID is optional rather than required.
- The client remains server-authoritative: local patterns can fill and validate the grid, but only the server can accept the recipe and produce its output.

## Alpha.13 changes

- Fixes partial-batch progression: after a complete container pass, if the inventory can make at least one full craft, automation starts that batch immediately. It no longer waits for the 95% preload goal before crafting.
- Fixes intermediate-product collection for multi-level recipes. Before collecting raw materials, the planner identifies outputs from earlier planned steps that are ingredients of later steps (for example, ordinary furnaces needed for Furnace II). It searches nearby containers for those finished products first.
- After collecting intermediate products, the mod rebuilds the entire dependency plan from the live player inventory. Existing tier-one furnaces found in chests therefore replace unnecessary tier-one crafting steps; only any remaining deficit is crafted.
- Normalises server item display-name casing and whitespace for matching while still keeping the item id and display name in the key. Differently named furnace tiers remain separate.
- Added a third UI tab, **БЫСТРЫЙ КРАФТ**, separate from **АВТОКРАФТ** and **РЕЦЕПТЫ**.
- The quick-craft tab lists saved recipes. Clicking a saved recipe row immediately loads its saved 3×3 grid; `Выложить сетку` repeats the action on demand. If the server does not know the recipe, the mod manually places the saved ingredients in their recorded positions and leaves the output ready. The other actions are `Назначить N` and `Запустить N` (run the independent quick-craft automation instance).
- The N hotkey now runs its own `QUICK_AUTOMATION` instance and its own task state, separately from the main `AUTOMATION` instance. To prevent two controllers clicking the same screen concurrently, the UI asks you to stop one before starting the other. NumPad 1 stops both.
- Kept the N assignment button in the main automation settings as well, so the quick recipe remains accessible while configuring the main craft workflow.
- Updated the interface palette to a dark navy base with teal active tabs, blue save/action buttons, teal start buttons and restrained red stop/delete buttons. Added a consistent built-in Minecraft `uniform` UI font style to headings, labels, list text and action buttons, avoiding an extra client mod dependency.

## Alpha.12 changes

- Stop hotkey default changed to NumPad 1 (`GLFW_KEY_KP_1`). It is registered as a normal Minecraft key binding and can be rebound in Options → Controls → Craft Assistant. H is retained as a stop key while a screen is open for backward compatibility.
- Resource preload now targets 95% of the total ingredients needed for the entire remaining quantity of the active recipe step, not merely enough for a single craft.
- The container search no longer stops when the inventory contains enough for one craft. It continues until the 95% preload target is reached; if that target cannot be reached, it completes the full accessible nearby container list before starting the batch.
- During a pass, matching stacks are shift-clicked into inventory until the 95% target is met or inventory space runs out. The rest of the known container list is still visited before the crafting phase begins.
- After every completed crafting batch, the mod waits 1 second and recalculates the remaining-step resource target before scanning containers again.
- Added a configurable number of full no-progress sweeps before the automation pauses: 1–20, default 3. A sweep means attempting every nearby loaded chest, barrel and shulker box within configured radius/normal interaction range. Only a sweep that transfers no new matching resources increments the counter.
- Once the configured number of full sweeps yields no new resources and the current step cannot craft, the task is kept and paused. It resumes after the player moves to another container area or the relevant inventory resource count changes.
- Prevented futile shift-click attempts when the player's inventory has no available slot/merge capacity for the matching item.
- Rebuilt the settings form for Minecraft's scaled GUI sizes. Short screens hide the selected-item preview and help/message paragraphs, place fields in a compact non-overlapping layout, and keep the status above the bottom action buttons. Wider/taller screens use a second controls row where needed.
- Added regression checks for 95% whole-step resource calculations, complete container sweeps, the configured retry count, one-second rechecks, NumPad 1 stop and responsive form layout.

## Intermediate items and multi-level recipes

For a target such as **Печь II**, the planner may initially need to craft ordinary furnaces as an earlier step. Alpha.13 now treats those ordinary furnaces as possible ready-made resources in nearby containers:

1. Build the first dependency plan from the player's inventory.
2. Look at earlier planned outputs that are required by later planned recipes.
3. Search containers for those intermediate products before looking for raw materials.
4. If any are found, move them into the inventory and rebuild the plan from the updated inventory.
5. Repeat while more useful intermediate products are being found. When no more are available, collect the ingredients for the first remaining crafting step.

This means ordinary furnaces already stored in chests can be used directly for Furnace II instead of being ignored while the mod searches for cobblestone to make replacements.

## First-pass collection and post-batch scans

The collection phase has a strict boundary:

1. At task start, calculate the remaining resources needed for 95% of the current recipe step (including ready-made intermediate products that can replace planned lower-tier crafts).
2. Visit nearby accessible containers and shift-click matching stacks into inventory.
3. Stop the pass early only if the 95% target is reached. Having enough materials for one craft is not a reason to interrupt the scan.
4. If 95% is not reached, continue through the entire nearby container list. When the last candidate is checked, end the pass and start crafting from the resources already collected, provided at least one complete craft is possible.
5. If even one complete craft is impossible, keep the collected resources in inventory and wait for new resources or a new container area. Do not repeatedly rescan the same nearby list during the initial pass.
6. After a successful crafting batch, wait one second and start another resource pass. The **Обходы** setting controls additional no-progress passes during these post-batch replenishment cycles.

Therefore the exact rule is: **95% reached OR all nearby containers checked → end collection pass → craft what is possible**. The mod must never begin crafting mid-pass just because one recipe is possible, and it must never wait for 95% after the entire first pass has already finished.

## Local server-recipe grid

The **КНИГА РЕЦЕПТОВ** page stores the 3×3 pattern observed when a recipe is recorded with R. The pattern includes each cell position, its item identity/display name and the observed per-cell amount. The page shows a 3×3 preview and the output item.

A saved recipe can be placed even when the server does not publish a vanilla recipe-book ID. The mod fills the ordinary crafting-table slots using normal client inventory interactions, then verifies that all nine live cells match the saved pattern. Only after that verification does it wait for the server to display the output item.

This is a client-side recipe book and grid matcher; it does not register new recipes on the server. The server remains authoritative and must accept the same ingredient arrangement.

## Container collection behavior

1. At task start, calculate the amount of each ingredient needed for 95% of the remaining crafts in the current recipe step.
2. Search accessible loaded chests, barrels and shulker boxes in the configured radius (subject to normal block-interaction reach). Finding enough for one craft is not a reason to stop; it continues until the 95% preload target is reached or the candidate list is exhausted.
3. Transfer matching stacks to inventory while there is still a shortage and inventory capacity is available. Once the 95% target is reached, it can start crafting immediately; if the target is not reached, it completes the entire candidate list. The final amount can exceed the exact target slightly because Shift-click moves legal stacks rather than arbitrary partial amounts.
4. After the full pass, start crafting if at least one craft can be made from inventory. If not, repeat a complete pass after one second until the configured no-progress sweep count is reached.
5. After each completed batch, wait one second, recalculate the resource target for the remaining current step, and search again if materials are still missing.
6. If the no-progress sweep limit is reached, the task is paused, not deleted. Move near another group of containers or collect relevant dropped resources to resume the search. Manually transferring a relevant item from a container into inventory also triggers a fresh preload pass; an already-open container is closed safely before automation resumes.

**Important:** The 95% target is based on the ingredients for the current recipe step and the remaining number of crafts in that step. It is not a promise that 95% of a multi-step plan's total materials will fit in the player's 36 inventory slots. If the inventory becomes full, the mod crafts from what it has, then checks again after the next batch.

## Settings

| Setting | Range | Default | Meaning |
|---|---:|---:|---|
| Container radius | 1–5 | 4 | Search radius around player; normal interaction reach still applies |
| Container sweeps | 1–20 | 3 | Number of full passes without new items before pausing |
| Interval | 0–20 ticks | 0 | Manual action-burst interval |
| Clicks/tick | 1–32 | 8 | Manual burst size; auto mode uses this as upper cap |
| Auto speed | On/Off | On | Adjusts click burst based on visible server result latency |

## Quick craft tab

The **БЫСТРЫЙ КРАФТ** tab is independent of the main multi-step automation task. Select one of the recorded recipes and use:

- `Выложить сетку`: uses the saved 3×3 recipe definition. If the server recipe is present in the vanilla recipe manager it uses the recipe-book fill; otherwise it manually places the saved ingredients in their recorded grid cells. It stops after the server displays the result, leaving that result in the output slot for you to take manually.
- `Назначить N`: saves the selected recipe as the N hotkey target.
- `Запустить N`: starts the separate quick-craft automation instance for the selected recipe. The N hotkey starts the same independent runner when the game screen is closed or a crafting table is open.

The main **АВТОКРАФТ** tab retains its own recipe quantity, resource collection, dependency planning and start/stop controls. The main and quick runners use separate state machines but are not allowed to click inventories concurrently; stop the active runner before starting the other.

## Hotkeys

| Key | Action |
|---|---|
| G | Open recipe library |
| R | Record recipe from an open crafting table |
| N | Run the assigned quick recipe |
| NumPad 1 | Stop automation |
| H | Legacy stop key while a screen is open |

Rebind the normal key bindings through Options → Controls → Craft Assistant.

## Regression guard and diagnostics

`tools/regression_guard.py` checks the recipe-book path, exact requested amounts, cursor recovery, 95% resource target calculation, complete container sweeps, no-progress sweep limit, post-batch one-second delay, NumPad 1 stop key and UI layout invariants before Gradle compilation.

Runtime errors are written to `.minecraft/config/craft-assistant-diagnostics.log`. Send this file if the server still rejects transfers or crafting; it includes the active plan step, recipe ID, state, cursor and crafting grid contents.

## Limitations

- Container searches operate only on loaded nearby chests, barrels and shulker boxes within the configured search radius and normal interaction range. The mod does not walk to remote containers or bypass protections.
- The server may reject inventory transfers, impose cooldowns or restrict access to containers. The client cannot force server acceptance.
- A dropped resource is usable after Minecraft picks it up into the player's inventory.
- Recipe-book filling requires the recipe to exist in the server-synchronised client recipe manager; custom recipes not synchronised to the client use the recorded manual fallback.
- Furnace-like outputs are handled as crafting recipes. Automated smelting and fuel management are not included.

## Install and build

Install Fabric Loader and Fabric API for Minecraft 1.20.0, then put the JAR in the `mods` folder used by the TLauncher Fabric profile. Target: Minecraft 1.20.0, Yarn 1.20+build.1, Fabric Loader 0.14.21, Fabric API 0.83.0+1.20, Java 17, Fabric Loom 1.6.12.