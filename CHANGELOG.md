# Changelog

## 0.1.0-alpha.109

- Walk off the entire wall course onto a supported service lane before filling occupied cells. Verify the exit under every rotation and mirror.

## 0.1.0-alpha.108

- Guard world resize events on disconnect. Test material chest assignment via the use callback and build a double-thickness wall in survival.

## 0.1.0-alpha.107

- Direct design picker and construction chest selection with Enter to save.
- Wall length, thickness and height keys in preview, centered switchbacks and full service galleries.
- Added rotated wall geometry tests and a client control check before survival construction.

## 0.1.0-alpha.106

- Top up bulk orders across pinned containers and rotate recently visited sources. Route to workbenches and selected supplies with bounded retries.
- Share exact vanilla drag and remainder handling with IPN manual refill. Check mixed capacities and keep the user cursor untouched.

## 0.1.0-alpha.105

- Recover reachable dirt at the base after removing wall access, bound cleanup time and check the return of surplus bricks.

## 0.1.0-alpha.104

- Add single walls with in-world sizing, middle-click material sampling, staged supply trips and removable dirt access.
- Feed Speed II from five labeled chests, isolate fuel and add a separate 10-second brewing-stage preset.

## 0.1.0-alpha.103

- Add a vanilla Speed II machine with a bottle cutoff, timed output, automatic repeater calibration and port labels. The brewer runs without Craft Assistant after one button press.

## 0.1.0-alpha.102

- Add in-world resizable sky garden shells with service stairs, galleries and staged supply trips.
- Add client-operated Speed II line with bottle filling, barrel input and automatic output.

## 0.1.0-alpha.101

- Ship pinned Inventory Profiles Next in the standard Fabric JAR. Coordinate automatic refills and record IPN operations, warnings and slot changes in a local rotating log.

## 0.1.0-alpha.100

- Keep supplies at the brewing site after construction so expansion and brewing can proceed without a warehouse trip.
- Build one, three or six brewing stands. Run parallel Speed II batches with inventory supplies, synchronized menus and NumPad 1 stop.
- Inspect ghost blocks by item, position, orientation and conflicts. Cycle layers with L in placement mode.

## 0.1.0-alpha.99

- Wait for a mismatched preview before collection. If it persists on a verified grid, return the inputs and reopen the bench without clicking the wrong output. Test a stale powder preview after a silent session.

## 0.1.0-alpha.98

- Recover a verified grid with no output by safely returning ingredients, reopening the table with backoff and replanning from inventory. Test an entire silent workbench session before brewing.

## 0.1.0-alpha.97

- Return incomplete brewing inputs without taking slabs. Replay 64 + 63 stands with three leftover stones. Guard both optional Inventory Profiles Next refill monitors during automation and check manual grid coverage before refill.

## 0.1.0-alpha.96

- Recognize a completed shift-craft when the server already refilled the workbench. Check the next grid and result, count the previous output once, then start with a fresh inventory baseline.
- Avoid requesting bulk manufactured intermediates from pickaxe storage. Replay a server-side refill of a 64-stand batch in the survival test.

## 0.1.0-alpha.95

- Wait out temporary output mismatches, recognise returned inputs from the previous workbench recipe and replan from live inventory. Align mixed-source top-ups to full consumer grids.
- Save ordered chest sets per recipe and world, accept old bindings, and keep the picker open for repeated selection. Unify controls and panel colors across modules.
- Exercise interrupted brewing receipts, multiple sources and four crafting screens at four GUI sizes.

## 0.1.0-alpha.94

- Budget multi-output crafting for the resulting stacks as well as inputs. Process available slabs and composters before refilling logs, and limit grid fills to available output capacity.
- Exercise a 100,000-composter order through the first 128 outputs in survival.

## 0.1.0-alpha.93

- Wait for container contents and use recent synchronised stock to avoid opening the same empty chest again for the next batch. Keep pinned chests and pickaxe menus independent. Clear short-lived hints on source change, idle rescan and stop.
- Run a stricter two-batch survival check for redundant visits. Guard the player and menu lifecycle around chest checks, selecting supplies, grid recovery and hotkey stop.

## 0.1.0-alpha.92

- Start crafting after the first productive container with enough items for a full recipe. Check the inventory after closing the container and keep searching when an ingredient is missing. This supersedes the older full-sweep requirement.
- Preserve confirmed output across unloading and plan very large orders in bounded parts. Retain the selected recipe, supply mode and world-scoped chest binding.
- Reconcile an already deposited drag remainder against the cursor and every tracked slot. Count repeated rollbacks per action and consecutive stalls by actual progress in the grid.
- Add a world picker to the crafting chest menu. Right-click binds, left-click removes the highlighted binding, and Escape cancels. Outline both halves of a double chest even with other overlays hidden.
- Handle keypad 1 synchronously and check physical key state as a fallback. Also support the top-row 1 during automation in gameplay and handled screens. Stop queued clicks and test with items on the cursor.

## 0.1.0-alpha.91

- Recheck depleted supplies after 3, 6, 12 and then 20 seconds of idle time. Respect source mode, world and pinned chest. Look for a missing pickaxe in the main inventory and rotate through reachable tables.
- Recalculate outstanding intermediate demand from actual stock before refilling. Collapse repeated inputs before expanding nested recipes and reuse immutable recipe signatures.
- Distribute residual items by a second drag where possible, balance shared inputs in mixed recipes and move ready stacks whole. Shorten drag pauses on stable grids and try drag again once after clean fallback batches.
- Record wait reasons, grid action counts, retries and production in craft-assistant-diagnostics.log. Exercise a stationary replenishment and a 64 + 17 → 9 → 1 chain in the survival scenario.

## 0.1.0-alpha.90

- Share inventory capacity across recipe inputs and reserve result space. Check each withdrawal against outstanding quotas, split physical container remainders and record plans and actual transfers in diagnostics.
- Pin one supply container to a recipe in the current world and dimension. Respect pickaxe-only mode and skip unrelated chests in combined mode. Select a hotbar pickaxe when needed.
- Speed up verified whole-stack placements and trim isolated surplus after server corrections. Test a five-slot, two-load brewing order with another barrel closer to the player.

## 0.1.0-alpha.89

- Index warehouse marks by world and position. Reuse destination lists and deposit estimates inside a tick, avoid repeated item serialization and skip full consolidation targets.
- Score each physical inventory once per audit pass. Yield between containers after eight checks or 2.5 ms, then resume on the next client tick. Preserve live transfer checks.
- Record slow sorter ticks and periodic timing summaries in the storage log. Exercise a 39-container warehouse with 286 different tagged stacks in the survival test.

## 0.1.0-alpha.88

- Run auto layout only in the selected nearby warehouse, refresh stock on new surveys and pause with a location if chunks are missing. Show the real target, distance and action in the HUD and route log.
- Persist zone visibility, highlight the selected bounds during editing, preview corner selection, support individual additions and exclusions and edit roles for both halves of a chest. Enter or F7 saves the draft. NumPad 1 cancels it.
- Test legacy zone data and a survival warehouse with a remote zone, movement, a fixed chest, an automatic assignment and an excluded chest.

## 0.1.0-alpha.87

- Replay a rejected click only when the same table, cursor and every tracked slot match its pre-click snapshot. Pace stack boundaries and slow individual actions after corrections, then accelerate on clean batches.
- Reconcile partially filled tables in place. Top up to an exact batch or return only the surplus to empty slots. Revalidate each cell and the output before collection. Retain bounded recovery for unrepairable grids.
- Keep recorded custom recipe IDs on the local path. Add diagnostics for replay and in-place repairs and a survival test with a reversed pickup and a displaced drag remainder.

## 0.1.0-alpha.86

- Confirm a cleared grid for five ticks. Recover late matching ingredients in the same table and retry corrected placements after 20 ticks. Keep the first retry fast and restore drag after successful batches.
- Use the remaining cursor item directly for uneven nine-cell batches and group transfers when drag is unavailable. Test 199 furnaces into 22 complete groups.
- Toggle overlays and table/pickaxe controls with minus or the crafting settings. Preserve the choice and support rebinding.
- Prioritize NumPad 1 across screens, cancel queued quick crafting and pending edit resumes, and pause construction and farming without losing their jobs.

## 0.1.0-alpha.85

- Check marked construction and supply chests in one food search and resume the interrupted farm action after eating.
- Give meals their own client-tick timers and log blocked attempts and food transfers.
- Follow berry rows in a fixed direction and collect nearby drops in batches and at the end of the field.

## 0.1.0-alpha.84

- Complete a single hoe search across marked supply and harvest storage before going back to the field.
- Sweep the full berry field for remaining drops and log an approximate yield alongside observed pickups.
- Add a farm dashboard with elapsed time, actions by crop, and item pickup and storage totals.

## 0.1.0-alpha.83
- Require a usable construction target from the lower stair landing and avoid one-way drops. Keep the builder on the accessible side of a dead-end descent.

## 0.1.0-alpha.82
- Validate the stairs and tool pickup together with a real supply chest. Scope single-player storage by save and dimension, and check half-step ascent from the lower tread.

## 0.1.0-alpha.81
- Calculate stepped descents at the actual tread height and seek existing stairs before cutting an approach. Temporarily yield to movement keys during field construction.
- Find suitable digging tools in both supply and construction chests before clearing hard blocks. Record the chest search and preserve existing treads in the survival regression.

## 0.1.0-alpha.80
- Route distant field construction in segments and validate terrain once loaded. Search groups of excavation targets and cut a safe one-block descent inside the selected footprint when needed.
- Keep clearing independently of missing materials, distinguish route calculation from movement and retry an inaccessible site without cancelling the project.

## 0.1.0-alpha.79
- Defer inaccessible or unsowable cells after checking the whole tile, allowing other fields to continue. Keep planting possible when inventory is full and let a temporary screen suspend and resume harvesting.
- Record farm state, deferred tiles, missing tools and menu interruptions; recover stationary scan, act and pickup stages after prolonged inactivity.

## 0.1.0-alpha.78
- Gate honey bottle collection on a full hive with a comparator and an isolated reference line. Keep observer-based collection for shears.

## 0.1.0-alpha.77
- Recover construction drops at 20% milestones and deposit collected materials when inventory fills.
- Select aisle paving separately; inspect the full perimeter before offering a field plan and trim obstructed edges.
- Add modular honey and honeycomb builds and two dry blaze spawner layouts.

## 0.1.0-alpha.76
- Retry construction supply trips and validate local irrigation before tilling. Fill multiple empty buckets per visit.
- Harvest and verify reseeding one field tile at a time; plant within reach during drop collection.
- Look for higher-value food in tool storage and rank usable food by hunger and saturation.

## 0.1.0-alpha.75
- Validate live rail geometry and neighboring tracks before placing or confirming a collector. Correct malformed legacy rails through the service opening.
- Try shorter placement searches and staged turning scaffolds. Highlight blocked construction and unload targets.
- Unbind removed chests by clicking the face bordering their former position.

## 0.1.0-alpha.74
- Hide stale farm chest markers and revalidate unload destinations. After a failed walking route, clear a nearby two-block passage with a pickaxe and recalculate from the live world.

## 0.1.0-alpha.73
- Stage farm storage edits, resume paused work after saving, and reacquire overlay lines after switching render layers.
- Retry harvest unloading, report unavailable storage and return spare mining tools to storage.

## 0.1.0-alpha.72
- Hold isolated carts behind a temporary bumper while servicing the dry front of a wet bed. Close the facade and dismantle a builder-placed bumper when done.
- Confirm rail placement separately from cart arrival, avoid searching for a route into closed collectors and check interactive supports.
- Test legacy and isolated collectors in survival through harvesting and delivery to the output chest.

## 0.1.0-alpha.71
- Reserve repair access until the live collector settles. Service covered straight rails through the facade, or isolate irrigation and reopen the bed from above. Recheck prerequisites immediately before interacting.
- Count carts across each track; inspect a stationary surplus collector before recovering it. Recheck player changes and resume independent work during repairs.
- Select materials per schematic role. Keep palette choices with the saved project, including windows, crop beds, containers, slabs, gates and lighting.
- Exercise the normal client builder in a local survival world with an occupied wet bed, a missing collector and a block removed during repair.

## 0.1.0-alpha.70
- Record construction actions, water recovery, cart decisions and route failures in a separate rotating log.
- Validate irrigation containment and stable cane beds, use dirt after repeated sand loss, and recover sources from incomplete basins.
- Bound legacy cart retries, wait for settled minecarts before accepting them, and continue independent cane work while other targets are blocked.


## 0.1.0-alpha.69
- Continue startup inventory cleanup across construction chests and use all enabled zones in every farm trial.
- Maintain farm motion across nearby waypoints and start sprinting on safe flat sections sooner.
- Resume cane blueprints from existing blocks and carts, build legacy track stops early, and defer failed cart cells while independent work continues.


## 0.1.0-alpha.68
- Partition the upper cane beds with glass to keep harvested items above their collectors.


## 0.1.0-alpha.67
- Ensure each cane bed has its own adjacent source before planting the continuous strip.


## 0.1.0-alpha.66
- Add three five-minute farm trials and log crop actions, inventory pickups, planting, storage and active time.
- Clear spare backpack items into construction storage and prioritize safe, filling food during farm and blueprint tasks.
- Plan construction approaches with crouched reach and collision clearance. Build cane as a continuous strip with individually enclosed, verified hopper minecarts.


## 0.1.0-alpha.65
- Build the sand-based sugar cane collector with stationary hopper minecarts on rails over the hopper line.


## 0.1.0-alpha.64
- Clear build footprints and reachable underground obstructions, request appropriate tools, and add removable steps when a higher block has no approach.
- Add movable and rotatable translucent previews, a searchable block picker, and separate construction controls.
- Harvest ordinary fields in 9×9 sections, gather drops before replanting, and defer distant berries to a final pass.


## 0.1.0-alpha.63
- Release movement before selecting food, hold the use input to finish eating, and resume the farm task afterward.


## 0.1.0-alpha.62
- Correct the transition from the spawner floor to the lateral water trench after a Java 1.20 world test. Allow a selected spawner to anchor its chamber.
- Use the designated renewable water zone for blueprints. Keep suitable solid paths and torch foundations during field rebuilds.


## 0.1.0-alpha.61
- Batch construction stock trips and log transfers. Return non-crop inventory and worn tools to building storage on completion.
- Replant area-harvested beds from single and batched server block updates.
- Add a survival construction catalogue with layer previews, a world overlay, selectable frames, modular bamboo and cane, spawner XP and loot chambers, and two houses.


## 0.1.0-alpha.60
- Harvest berries while moving along rows and gather drops after the row. Sweep field crops in strips and replant immediately where possible.
- Continue independent construction jobs while materials are missing. Add automatic eating and safe drops of up to three blocks.
- Plan lit aisles for new nether-wart fields and prefer routes across firm ground.

## 0.1.0-alpha.59
- Save farm boundary drafts explicitly, visualize construction chests and make supply controls easier to find. Accept compatible named hoes and check construction chests for replacements.
- Compare farm projects before building. Prepare access, foundations and cultivation in phases, with a choice of structural block.

## 0.1.0-alpha.58
- Allow new levels over shallow gaps and calculate mining confirmation time from the actual tool and block. Fetch an empty bucket when a water zone is assigned.

## 0.1.0-alpha.57
- Recover from shallow pits, stabilize construction footings, cap exposed lava within the work area, and retry unconfirmed build actions.
- Assign construction chests and renewable water zones, replenish tools and supplies, and work barehanded when suitable tools are unavailable.
- Label farms during resizing, expose new floor controls on the field screen, and check nearby crops during travel.

## 0.1.0-alpha.56
- Plan supported dirt steps for existing upper and lower platforms. Preserve the step route while clearing the field perimeter.

## 0.1.0-alpha.55
- Harvest before searching empty beds for planting routes, follow merged crop drops and show the current work target and approach.
- Adjust field priorities while paused, protect adjacent crops during expansions, and check accessible existing platforms for additional levels.
- Use suitable upgraded mining tools and select accessible construction work across the site.

## 0.1.0-alpha.54
- Manage field priority, crop, dimensions and active state. Harvest berry rows, replant from pickups, plant with the offhand and build access paths with mixed wooden materials.

## 0.1.0-alpha.53 — 2026-12-05
- Sweep drops in the first tile on every farm pass, including small farms that fit in a single tile. Escape from the expansion prompt returns to the farm menu with the selection intact.
- Report all missing construction supplies up front and pause at the first job that requires an unavailable material.

## 0.1.0-alpha.52 — 2026-12-05
- Separate farm stop/resume from clearing the current selection and work progress.
- Harvest crops with a hoe, pick berries at both fruiting stages, and keep berry routes and pickup out of bushes.
- Plan layouts for the full selected area, compare crop capacity, and confirm any proposed extension. Add fenced supports and trapdoor covers to new berry rows. Existing zone formats retain their planting pattern.

## 0.1.0-alpha.51 — 2026-12-05
- Scan farm tiles for dropped items even when no plants need work. Reduce crop hand changes and confirmation delays.
- Build resource-sized groups of 9×9 modules for all supported crops, with one-block aisles and staged earthworks. Record pickup and build timings.

## 0.1.0-alpha.50 — 2026-12-05
- Group harvest pickups, approach reachable drops from the bank with a bounded local search, and choose nearby visible crops within spatial tiles.
- Add farm water escape and a selectable 9×9 irrigated, lit field builder with checked block interactions, protected containers and resource-aware resume.

## 0.1.0-alpha.49 — 2026-12-05
- Add interactive six-face farm-zone resizing from the zone list. Protect against overlapping areas, invalid height and volume; remove only the explicitly selected zone.
- Before farm chest interaction select an empty or ordinary hand, reject the learned pickaxe GUI, recover from unexpected empty-cursor menus, and try other chests. Crafting resource scans skip farm-reserved chests too.
- Pause for manual movement instead of skipping a crop; improve local harvest pickup retry. Add zone geometry tests.
- Live multiplayer validation required.

## 0.1.0-alpha.48 — 2026-12-05
- Harvest capacity estimates use actual stack identity and shared free slots, including secondary drops. Improve seed and hoe supply recovery, alternate chest approaches, pickup positioning and partial exploration of unloaded farm sections.
- Keep dedicated farm chests out of warehouse operations. Preserve all crop/seed reserves across farm modes; only selected crop products are deposited.
- Monitor moisture and light of existing plants; show previous pass warnings and cumulative activity in the farm menu, including missing resources and unloaded terrain.
- Farm diagnostics, bounds and tests expanded. Live multiplayer validation required.

## 0.1.0-alpha.47 — 2026-12-05
- Add Farm Assistant module, F6 and main menu tab. Persistent crop zones, seed/tool and harvest chests, color overlays, route preview, reserve settings, single/continuous passes, status and diagnostics.
- Crop-specific harvest and planting for wheat, carrots, potatoes, beetroot, sugar cane, bamboo, nether wart, pumpkins, melons, cactus, sweet berries and cocoa. Validate soil, moisture, light, maturity, fruit attachment and safe column cut; replant after collection.
- Incremental scanning and shared warehouse routing with farm-safe movement; ordinary interactions and observed state verification. Use verified chest handlers, reserve seeds, protect unrelated and tagged items. Mutual exclusion with crafting and storage.
- Experimental multiplayer behavior; no irrigation construction, lighting construction, livestock, underwater crops or automatic crafting of tools.

## 0.1.0-alpha.46 — 2026-12-04
- Add SERVER_NBT category with nether-star icon; tagged stacks override base item classification, including server custom furnaces and plain vanilla tagged stacks.
- Include tagged stacks in auto survey and slot demand; preserve full stack identity for moves and capacity. Only deposit into dedicated NBT storage; no reserve or temporary buffer use for tagged stacks.
- Protect tagged hotbar items and exclude tagged inputs from all compression paths and estimates. Existing protected chests and saved category IDs are unchanged.
- Add tests for tagged classification, compression exclusion, hotbar protection and reserve policy.

## 0.1.0-alpha.45 — 2026-12-04
- Apply confirmed warehouse preferences: pufferfish to fish, glowstone dust to minerals, separate harvest, fertilizer, trophy, rare-item and obsidian categories; diamonds and emeralds share the existing precious category with their blocks.
- Add category icons and colors; permit explicitly classified plain non-stackable rare items (saddles, music discs, horse armor) while retaining the NBT and non-Minecraft item safety check.
- Preserve existing serialized category IDs and manual chest assignments; do not silently merge newly requested separate categories into legacy destinations. Auto zones recalculate assignments when restarted.
- Add unit tests for confirmed classification and unstackable-item policy.

## 0.1.0-alpha.44 — 2026-12-04
- Add fish, explosives, Nether stone, glass, fuel and utility categories; preserve broad legacy categories for manual storage when no dedicated destination exists.
- Compress plain iron/gold nuggets into ingots, then ingots into blocks; reserve capacity and reject server-tagged inputs.
- Close an unexpected crafting interface only with an empty cursor and retry another verified table. Prefer previously successful tables and search all available tables together.
- Explicit protected chest edit mode; both halves protected, including against reserve and buffer transfers. Display category item icons as camera-facing world overlays when zones are visible.
- Log actual initial item counts, estimate compacted slot demand across the whole stock, and group candidate visits by canonical chest. Improve route goal evaluation and reduce unnecessary repeated walks.
- Report estimated category slot shortages and remaining misplaced items; avoid assigning a weak category to a strongly occupied chest; cache overlay icons for zone-only chests and use safe flat route shortcuts.
- Live multiplayer testing required.

## 0.1.0-alpha.43 — 2026-12-04
- Recover from transient airborne conditions and movement while a route is being computed; bound waiting for a stable starting point.
- Stop walking once a real access point becomes visible; verify the entire route against current collision geometry during execution.
- Distinguish loaded container searches from exploration of unloaded chunks and cool down unsuccessful destinations during sorting.
- Route diagnostics include search outcome, start and target count. Live server validation required.

## 0.1.0-alpha.42 — 2026-12-04
- Survey considers every pending reachable chest before navigation, and searches for alternative access to all pending containers, not just the first eight. Both halves of double chests can be approached and opened while retaining canonical inventory identity.
- Incremental bounded A* on client ticks with explicit success/exhaustion diagnostics, unclamped target distance, and re-planning around failed movement edges. No full-route computation blocking one game tick.
- Collision support uses block geometry instead of entity occupancy; permit safe ice/slime surfaces with slower movement, conservative drops, and better jump approach. No block breaking or placement.
- Retry transient airborne/input conditions without losing survey progress; do not apply layouts until all containers are observed.
- Test incremental search, detours and distant reachable goals.

## 0.1.0-alpha.41 — 2026-12-04
- Rank storage visits by useful stack capacity and estimated travel cost, not first reachable chest; retain rejected item/container pairs until capacity changes.
- Bounded route recovery avoids recently failed edges, accepts safely passed waypoints, and uses look-ahead on straight ground. Improve ladder steering and reject hazardous gap landings.
- Abort warehouse compression on inventory-space pause, return to deposits and preserve the ordinary crafting recovery checks.
- Add pure motion and batch-priority tests. Live testing is still needed.

## 0.1.0-alpha.40 — 2026-12-04
- Explicit crafting-table navigation/open/confirmation phase; bounded compression output, stall recovery and per-table retries.
- Block multiplayer pause screen while automation is active. Preserve emergency stop.
- Surface-aware route nodes at 1/16 block precision, ladder movement, cautious one-block gap jumps, smooth yaw and continuous straight movement, visible route preview and failure diagnostics.
- Use snapshots and capacity-aware batch selection in all warehouse modes; avoid repeat audits and favor extraction with a destination. Reduce fixed per-click settle delay without sending speculative click bursts.
- In-world zone boundary editing with preview and direction controls; independent zone visibility toggle.
- Experimental multiplayer behavior requires live validation.

## 0.1.0-alpha.39 — 2026-12-04
- Estimate multi-stack deposits using shared empty slots and compatible partial stacks; rank reachable destinations by batch size rather than first inventory item.
- Bounded temporary buffer in auto-assigned ordinary storage chests only, when wrong-category items block an otherwise useful destination and the player cannot extract them. Verify live capacity, track buffer contents for recovery, and suspend if unresolved. Never use machine, manual or outside-zone containers as temporary storage.
- Skip redundant audits for confirmed clean snapshots and prioritize non-buffer repair. Walk during both survey and sorting with safe continuous straight segments; expose assigned category under crosshair.
- Auto layouts and buffer behavior are experimental, require multiplayer testing.

## 0.1.0-alpha.38 — 2026-12-04
- Half-block-height collision-aware warehouse routes, with step transitions, diagonals and bounded jump/descend movement. Auto mode enables navigation independently of the manual walk toggle.
- Deterministic serpentine survey order; live progress HUD and chest outlines for pending, surveyed and assigned containers.
- Plan demand using total counts per stack identity, stack limits and usable slots rather than number of observed partial stacks.
- Prefer inventory deposits in batches, exchange wrong and correct categories in one chest session, consolidate multiple stacks per trip up to known destination capacity.
- Search crafting tables on multiple levels, use real visible block hits, and reserve output capacity before compression.
- Experimental; live multiplayer validation required.

## 0.1.0-alpha.37 — 2026-12-04
- Bounded weighted 3D route planner: one-block steps, jump, limited straight-line sprint; custom flat warehouse controls.
- Keep explicit exclusions inside zones and protect pending jobs from competing crafting tasks. Correct regression guard for new dispatcher.

## 0.1.0-alpha.36 — 2026-12-04
- Resume paused sorting, retain twenty-minute session cache, use server inventory sync for faster survey, ignore game pause menu.
- Left-click unbinds, right-click assigns; zone editor with adjustable six faces; new colored warehouse controls.

## 0.1.0-alpha.35 — 2026-12-04
- Add post-audit consolidation using real observed stacks, fixed priority ranks and whole-stack capacity. Move only toward higher-priority same-category containers and reject failed pairs for the pass; verify live slots before each click.
- Detect bounded direct and chained hopper paths to furnace input/output; protect ambiguous/fuel networks. Preserve explicit categories and protect custom NBT.
- Add category item icons, active role and clear page sections in warehouse UI.
- Add planner and navigation regression tests. Complex vertical movement and live multiplayer validation remain open.

## 0.1.0-alpha.34 — 2026-12-04
- Keep auto assignment within selected regions; retain manual roles and refresh generated bindings on later scans. Track cumulative chunk coverage and use safe flat route segments toward unexplored regions. Protect ambiguous machine connections. Fix compilation of scoped completion reporting.

## 0.1.0-alpha.33 — 2026-12-04
- Check real slot capacity before deposit, skip impossible transfers, block failed item/container pairs for the current pass, and stop bounded no-progress loops. Log skipped capacity separately from server timeouts.
- Category changes take effect immediately in persistent editing mode. Add dirty zones, unrestricted selection dimensions and alchemy category; discover containers through loaded chunk block entities instead of scanning cuboid volume.
- Refresh storage controls with clear role names, item icons and two compact pages.
- Navigation stage 1: sample visible container faces, use collision checks instead of air-only checks, extend bounded flat routes and replan on blockage. Still no jumping or stair navigation.
- Auto warehouse stage 1: select automatic zones, inspect each discovered loaded container without moving items; derive dominant-category assignments, prefer existing stock, retain explicit roles, and recognize direct furnace input/output hopper layouts. Track cumulative chunk coverage and walk toward unexplored sections on safe flat routes; do not change assignments if coverage is incomplete. Auto assignments stay within the marked region and can be replanned on future runs.

## 0.1.0-alpha.32 — 2026-12-04
- Mixed drag and ordinary slot transfer plans; only use a drag when it reduces logical actions, with paced boundaries and exact remaining quantities. Reuse a supported drag in later recipes after unrelated corrections.
- On wide screens the local icon recipe book sits next to the live crafting table, retaining its real handler. Compact screens use the existing popup. Left-click fills, Shift-click crafts.
- Defer incomplete warehouse audits until inventory space or successful deposits permit another attempt. Report remaining unprocessed containers; allow removal of zones in edit mode.
- Includes alpha.30/31 changes; live server verification required.

## 0.1.0-alpha.31 — 2026-12-04
- Warehouse category picker, persistent right-click editing mode, color-coded chest/zone outlines, and a HUD showing the active edit mode. F7 opens configuration; NumPad 1 stops editing.
- Add tools, weapons, armor and precious blocks, preserving existing stored category names. Keep named/enchantmented items and held tools protected.
- Audit registered output containers and remove misplaced eligible items, re-route them to their category. Optional reserve fallback uses only explicitly enabled nearby unassigned containers and never reads these back as sources. No implicit placement into arbitrary chests by default.
- Warehouse operations and failures log separately to craft-assistant-storage.log.
- Client-side experimental features; in-game verification required.

## 0.1.0-alpha.30 — 2026-12-04
- Allow unlocked, exact-output server recipe IDs regardless of namespace; cache limited native fills per recipe.
- Retain drag support across unrelated recipe corrections; left drag for exact equal shares and right drag for single-item shares, with a paced settle boundary and per-recipe failure fallback.
- Expose local saved recipes directly from the crafting table in a searchable item-icon book; click fills the grid and Shift-click crafts the maximum.
- Real multiplayer confirmation still required.

## 0.1.0-alpha.29 — 2026-12-04
- Calculate the number of complete grid-sized producer batches that physically fit in the remaining inventory. For compressive recipes allow eight free slots to hold 512 cobblestone for 64 furnaces; do not require a ninth empty slot when the inputs themselves release space. Prefer another full refill before a small residual batch, and drain partial stock if the source cannot supply more.
- Retain the intermediate stage through a productive full refill; remember depleted refills for this task so a partial source does not cause repeated opening loops.
- Warehouse compression starts only with a nearby visible crafting table, or walks to a loaded table along a flat route when walking is enabled. Otherwise deposit raw resources rather than stall indefinitely.
- Includes earlier warehouse and grid changes. Multiplayer validation required.

## 0.1.0-alpha.28 — 2026-12-04
- Add opt-in warehouse walking on flat, loaded, clear corridors using normal movement keys and a bounded route search. Stop on obstruction, menu, manual movement input or timeout; no jumping, mining, teleporting or traversing ledges. Walk to reachable dirty and destination containers, including containers in assigned zones. Use visible block-hit targets.
- Retain manual approach fallback when no safe flat route exists.
- Correct raw-metal blocks routing (they cannot be smelted directly), preserve all earlier alpha.26/27 changes.
- Real-world navigation and transfer integration require testing in the user's warehouse.

## 0.1.0-alpha.27 — 2026-12-04
- Experimental Storage Assistant: inventory, verified pickaxe storage, and explicitly registered dirty containers; category-based destination containers and bounded rectangular destination zones; saved per server/dimension.
- Sort plain stackable vanilla items by registry ID/tags, protect named/NBT/nonstackable items, and optionally compress known reversible vanilla mineral recipes with the existing quick-craft engine. Raw metals/ores use the smelting-input category.
- Transfer only to registered destinations, never use dirty containers as outputs, and check inventory changes between clicks. Requires the player to walk to containers outside normal reach; autonomous navigation is not implemented. Stop with NumPad 1.
- Includes alpha.26 crafting improvements. Live sorting and custom storage must be tested on the server.

## 0.1.0-alpha.26 — 2026-12-04
- Keep the producer phase when collected raw materials can be crafted, and refill toward a full batch only if the required inputs can fit while reserving space. Advance when a full refill cannot fit or the source is depleted.
- Use vanilla left-drag QUICK_CRAFT for exact equal distribution from a source stack, with guarded expected final state. Disable drag after a rejected placement and reduce batch size on repeated recovery. Preserve normal PICKUP fallback.
- Print the absolute diagnostics file path on errors and add F8 to open the real configuration directory. Log diagnostic write failures to the game log.
- Multiplayer tests still required.

## 0.1.0-alpha.25 — 2026-12-04
- Preserve the unloading cooldown when the crafting screen is closed to open a storage menu; do not touch the player's cursor while waiting.
- Check room for the entire result before first or repeated result collection. Preserve resource mode changes during a capacity pause.
- Includes all alpha.24 capacity planning and pickaxe transfer improvements.

## 0.1.0-alpha.24 — 2026-12-04
- Under inventory pressure select a directly craftable downstream stage from the actual dependency plan instead of repeatedly requesting missing raw materials. When no useful stage or resource capacity remains, pause without cancelling the task.
- Resume a capacity-paused task only after inventory contents are stable for 40 ticks following unloading, and a relevant menu is closed. Output-space waits use the same stability period and preserve confirmed batch accounting.
- Count transfers using the actual 36 inventory slots. Skip rejected partial-capacity pickaxe transfers instead of repeatedly clicking an item that will not fit; log item-specific timeout context for server diagnosis. Keep existing positive-progress fast path.
- Sorting remains a design proposal, not part of this release. Multiplayer verification required.

## 0.1.0-alpha.23 — 2026-12-03
- Keep the intermediate producer active across pickaxe refills, stopping the accumulation phase when 35 of 36 inventory slots are occupied after raw inputs are consumed, the target is satisfied, or another refill cannot provide one craft. Replan from actual inventory before advancing. Reserve room for output and retain pickaxe-first behavior.
- Native shift-fill restricted to verified, unlocked vanilla recipes; recorded custom recipes use saved 3x3 immediately even if RecipeManager contains an ID.
- Retry rejected grid cleanup with live-slot checks and ordinary pickup if quick-move has not cleared a slot; never discard ingredients. Shorter waits and more bounded retries for transient failures.
- Faster guarded placement bursts (two clicks per tick initially, one on recovery); cached exact two-slot split paths and cheap full/half/capacity cases. Repeated output collection uses observed progress rather than resending before a response.
- Real server validation required; the 97% accumulation threshold is 35 occupied inventory slots, not a guarantee of stack fullness.

## 0.1.0-alpha.22 — 2026-12-03
- All mode crafts from each successful pickaxe pass before checking chests; rechecks the pickaxe after crafting. Chests are a fallback when a pickaxe pass cannot provide a craft.
- Close the pause menu automatically while multiplayer automation is running. Other menus are not automatically dismissed by this rule.
- Keep a started intermediate recipe while its existing ingredients can support more crafts, then replan the target. Avoid alternating furnace tiers every batch.
- N crafts all directly available repetitions of its assigned recipe from inventory, independent of existing output stock, without searching for more ingredients.
- Persist explicitly selected recipe by signature; saving a different recipe does not change it. Delete moved to Recipes with confirmation.
- Wait four ticks after closing a crafting/container screen before opening pickaxe; start looting immediately after verified menu settling. Keep observed-transfer checks.

## 0.1.0-alpha.21 — 2026-12-03
- Three persistent resource modes: containers, pickaxe only, and all (pickaxe before nearby containers). Movement does not trigger a scan in pickaxe-only mode.
- Pickaxe opening/transfer failures retry with cooldown and retain the task; exhausted retries pause or advance to containers in All mode. Unknown menus are never used.
- Source can change while waiting for resources without discarding the task; an active transfer is safely stopped before a source change.
- Detect native recipe fills restricted to a single craft despite a larger possible batch; remember this recipe for local bulk placement during the task. Repeated shift-result collection waits for observed progress, not a long fixed delay.
- Choose shorter exact left/right-click sequences for splitting and distributing stacks, with guarded live-state checks and slower recovery.
- Faster pickaxe transfers after observed progress, bounded per-slot retries. Real server timing and custom menu behavior require validation.

## 0.1.0-alpha.20 — 2026-12-03
- Always request native maximum recipe-book fill (Shift+LMB), accept the verified physical batch even above the outstanding target, and replan from live inventory after collecting it. The target is a minimum, not a strict cap. Local fallback remains exact and conservative.
- Persistent resource source selector: nearby containers or held pickaxe storage; inventory remains first in both modes.
- Pickaxe mode uses normal sneak and main-hand item interaction, then waits for a verified generic container. Learn the actual server storage title/row count once via a button in the manually opened storage. Unknown menus are never clicked.
- Reuse the existing resource transfer loop for matching materials only; no automatic chest fallback in pickaxe mode. Stop on unknown interface or opening timeout. Real server validation required.

## 0.1.0-alpha.19 — 2026-12-03
- Prioritize crafting the selected output from available inventory before planning missing intermediate items. Replan against actual inventory after every completed batch or container sweep.
- Collect up to the full outstanding requirement, not 95%; traverse nearby containers until the demand is satisfied or the list is exhausted.
- Prefer the server recipe book even for small requested remainders: use the normal single-fill action when a maximum fill could overcraft.
- Resolve an unambiguous synced recipe with matching input and output type/count even when the server changes output NBT; verify the live result before collecting it. Otherwise retain the local saved-grid fallback.
- Pace local placement conservatively and wait for corrections; on persistent desync, return cursor, clear the grid safely and retry up to twice. Record the differing slot and quantities.
- No changes to saved recipe files or the Minecraft/Fabric version. Multiplayer validation required.

## 0.1.0-alpha.18 — 2026-12-03
- Restore Minecraft-aware JUnit via matching Fabric Loader JUnit; adjust headless client environment.
- Allocate each local grid cell from physically compatible stacks only; reduce batch size if needed and stop safely on impossible allocation.
- Validate expected slots/cursor before and after each local placement click; limit bursts to four and respect configured delay. Verify exact grid counts before collecting output.
- Validate output identity/count before repeated collection and retain the original inventory baseline when falling back from shift-click.
- Normalize newly recorded ordinary Minecraft recipes to one item per occupied slot only when a matching standard recipe and exact output are verified. Preserve custom and existing saved recipe counts.
- Add deterministic allocation tests. Real multiplayer testing remains required.

## 0.1.0-alpha.17 — 2026-12-03
- Infrastructure release: Gradle 8.6 Wrapper (official distribution checksum), JUnit 5, JaCoCo and advisory SpotBugs.
- Existing regression checks retained; added checks for build infrastructure, exact client compatibility and installable JAR metadata.
- Local diagnostics retain recent state transitions, version and queue/counter context; bounded log rotation and optional task-end debug snapshots.
- GitHub Actions builds, verifies and uploads the installable JAR and quality reports; successful main builds can create a versioned pre-release. Experimental client title-screen smoke job is separate from the release gate.
- No intended changes to crafting, inventory transfer or container scanning behavior. Real-server behavior requires manual verification.

## 0.1.0-alpha.16
- Inventory-first crafting, including between completed batches.
- Empty shulker boxes handled via their native handler.
- Batched local saved-recipe placement, up to 64 crafts subject to inventory and slot limits; vanilla clickRecipe preferred when compatible.
- Baseline commit: 6515cce5aca91f81977648ad1b07be7744147049.

Warehouse navigation stage: bounded weighted 3D A*, safe one-block ascents and descents, jump and straight-line sprint; custom flat buttons. No block modification.
