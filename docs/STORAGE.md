# Experimental storage assistant (alpha.32)

- F7 opens the warehouse screen. Aim at the actual container first. G > Warehouse is also available.
- Select a category, bind a destination. Register an input chest as dirty, not as a destination. For a category zone, aim at one corner, F7, remember corner 1, close, aim at opposite corner, F7, remember corner 2. A zone is at most 32 x 16 x 32 blocks.
- A category zone is not a mixed-category auto-discovery area; designate a separate zone for each category. Adjacent dirty chests conservatively exclude neighbors from destination routing to avoid double-chest overlap.
- Inventory mode sorts the current inventory. Pickaxe mode uses the previously learned storage GUI (held pickaxe required). Dirty mode processes the registered input containers.
- Compression uses known reversible vanilla mineral recipes and a reachable visible crafting table. If walking is enabled, it attempts to walk to a loaded table; otherwise it stores the resource uncompressed when no table can be used. Raw ores go to the smelting-input category; use hoppers for actual smelting. Named/NBT items and non-stackables are protected; unassigned categories stay put. Configure destinations before starting.
- Enable Walking to use experimental flat-floor navigation. It searches loaded terrain up to 32 blocks, avoids blocked cells and gaps, and uses normal forward movement. If no visible target can be reached along a flat safe route, walk manually. No jumping, breaking, or custom movement packets. Keep corridors clear, at least two blocks high, with solid full-block floors. Test with walking disabled first.
- NumPad 1 stops sorting and crafting. Real multiplayer testing is required; first test with small quantities in a dedicated area.

## Editing and auditing
F7 opens the category dropdown. Choose output, dirty, removal or zone editing, then right-click multiple blocks without reopening the menu. Colored outlines and the HUD show active assignments. NumPad 1 exits editing. Audit checks marked destination containers and removes mismatched items with available routing. Optional reserve permits nearby unassigned containers only when there is no configured category; enable only in your own warehouse. Named/NBT items and hotbar equipment are protected. Storage-specific diagnostics: config/craft-assistant-storage.log.

Recipe book: use the «Книга CA» button on the crafting table. It opens a live side panel at wide GUI sizes and a compact popup otherwise. Left-click fills, Shift-click crafts all available. Switch to vanilla book by clicking its usual button.

## alpha.33
Select a category while in edit mode; it is applied immediately. Warehouse, dirty and automatic zones have no fixed selection dimension limit. Automatic mode surveys loaded containers, preserves manual roles, identifies simple direct furnace hopper connections and assigns categories using observed occupied slots. It accumulates loaded chunk coverage and walks toward unexplored chunks using bounded flat route segments where possible. It refuses to apply a layout before all discovered containers are inspected and the entire zone has been observed. Large zones may still require manual approach where safe routes do not exist; stairs and jumps are not yet supported. Generated assignments may be replaced on later scans, while explicit roles are preserved. Automatic sorting uses only destinations in the selected auto zones. Named/NBT items remain protected. The transfer log distinguishes NO_CAPACITY from TRANSFER_TIMEOUT.

## alpha.35
After ordinary category repair and dirty chest processing, automatic mode attempts consolidation within a category. It ranks the original dominant chest first, then nearby overflow, uses observed stack capacities, and only moves toward higher-priority chests. Live capacity is verified again during deposit. Failed pairs are excluded for the run. Hopper paths to/from furnaces are recognized within bounded networks; ambiguous machinery and fuel routes are protected. The UI shows item icons for categories. Autonomous traversal of stairs and jumps is still out of scope for this stage; protected items, inaccessible containers, and warehouses without enough temporary inventory or storage capacity may remain unsorted.

## alpha.37
F7 → Продолжить restores a suspended job; same-source restart resumes it. Settings → Сброс памяти clears the current-world in-memory 20-minute cache when idle. Server full-inventory packet drives survey timing; no assumed empty chest. Left-click removes in edit mode; exclusions override inherited categories, right-click restores. Границы зон adjusts six coordinates (1/5/16/64 block step). Navigation uses bounded weighted 3D search and ordinary movement keys; full stair/slab, ladder and gap traversal is not yet implemented. Cache is advisory and not persistent across client restart.

## alpha.38
Automatic zone mode enables walking, uses half-block-height collision probes and a four-block serpentine survey sweep. HUD and outlines display observed/remaining containers, then assigned colors. Capacity demand aggregates counts per stack identity with actual stack limits. Consolidation carries multiple stacks per trip up to estimated destination capacity, and an audit may refill its chest before closing. Compression requires initial output space and a visible table, with a broader vertical search. The route and transfers require live validation. Ladders, water, long jumps and arbitrary temporary use of category chests remain unsupported.

## alpha.39
Auto mode ranks deposit batches by estimated shared-slot capacity and skips clean observed chests. A temporary buffer may be selected only in auto-generated storage inside the auto zone, with spare empty cells and a known inventory-capacity deadlock. It is not a permanent category change. Buffers are audited after other storage and unresolved buffers pause the job; transfer diagnostics identify them. If a job is interrupted, the next survey/audit uses live capacity to recover misplaced items. No guarantee for fully occupied storage with no usable buffer. Test in a small area first.

## alpha.40
F7 → Границы зон → Правка в мире: arrows expand faces relative to view direction, PageUp/PageDown change height, Shift shrinks, Ctrl steps five blocks. Changes are saved immediately in world editing; F7 or Num1 exits. The main F7 menu toggles visibility independently of route preview. Compression explicitly waits for a verified crafting screen and limits output to reserved capacity. Routes use collision surfaces at 1/16 block precision, experimental ladder and one-block gap movement, and bounded turning. Water/long gaps and unusual server movement still require testing.

## alpha.41
The planner ranks deposits by estimated usable stacks and travel distance, retains failed route edges for 15 seconds, and uses smoother turning with straight-line look-ahead. If compression enters an output-space pause, storage releases the crafting task and resumes distribution instead of waiting indefinitely. Movement still needs multiplayer validation. Long jumps, water movement and block modification are not enabled.

## alpha.42
Inventory survey tests every visible pending container and plans against all remaining approach points, including both halves of compatible double chests. A* runs incrementally on client ticks, with node/time budgets, and retries failed edges without clearing the survey. Unreachable or unopened chests are not treated as surveyed. New log markers ROUTE_SEARCH, ROUTE_BLOCKED, SURVEY_RETRY identify failures. Live validation is required; no destructive pathing.

## alpha.43
Route recovery waits briefly for a stable position, restarts planning when the player moves, and ends walking when an actual access point is visible. Unloaded targets are approached via exploration instead of raycasting absent blocks. Unsuccessful sorting targets have a temporary cooldown. ROUTE_PLAN records search outcome, nodes and path length. Multiplayer movement requires testing.

## alpha.44
F7 → Настройки → Не трогать: right click protects the entire chest, left click removes protection. Protected chest markers use the barrier icon. World category icons are visible with zone rendering. New categories: fish, explosives, Nether blocks, glass, fuel, workstations; brewing ingredients retain priority. Manual storage falls back to existing broad categories when the new one has no assigned destination. Plain nuggets compress 9:1 into ingots. Wrong crafting interfaces are closed only with empty cursor, then another verified table is sought. SURVEY_ITEM_TOTALS logs actual surveyed vanilla item counts. Existing custom NBT items are protected. Multiplayer and rendering require validation.
