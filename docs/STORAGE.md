# Experimental storage assistant (alpha.27)

- F7 opens the warehouse screen. Aim at the actual container first. G > Warehouse is also available.
- Select a category, bind a destination. Register an input chest as dirty, not as a destination. For a category zone, aim at one corner, F7, remember corner 1, close, aim at opposite corner, F7, remember corner 2. A zone is at most 32 x 16 x 32 blocks.
- A category zone is not a mixed-category auto-discovery area; designate a separate zone for each category. Adjacent dirty chests conservatively exclude neighbors from destination routing to avoid double-chest overlap.
- Inventory mode sorts the current inventory. Pickaxe mode uses the previously learned storage GUI (held pickaxe required). Dirty mode processes the registered input containers.
- Compression uses known reversible vanilla mineral recipes and a reachable crafting table. Raw ores go to the smelting-input category; use hoppers for actual smelting. Named/NBT items and non-stackables are protected; unassigned categories stay put. Configure destinations before starting.
- This is a client-side sorter within normal interaction reach. For larger zones walk to the indicated containers; automated navigation is not yet implemented. No movement packets or server-side code.
- NumPad 1 stops sorting and crafting. Real multiplayer testing is required; first test with small quantities in a dedicated area.
