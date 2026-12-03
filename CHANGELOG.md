# Changelog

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
