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
Select a category while in edit mode; it is applied immediately. Warehouse, dirty and automatic zones have no fixed selection dimension limit. Automatic mode surveys loaded containers, preserves manual roles, identifies simple direct furnace hopper connections and assigns categories using observed occupied slots. It refuses to apply a layout before all known containers are inspected and zone chunks are loaded. Large zones may require the player to approach additional parts; full autonomous chunk exploration and vertical navigation are not yet implemented. Named/NBT items remain protected. The transfer log distinguishes NO_CAPACITY from TRANSFER_TIMEOUT.
