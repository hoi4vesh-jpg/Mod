# Craft Assistant 0.1.0-alpha.3 — Minecraft Java 1.20 (Fabric, client-side)

Craft Assistant is a client-side mod for Minecraft 1.20.0. It records recipes visible in an ordinary 3x3 crafting table and replays them using normal client slot clicks. It does not add recipes to the server and does not require the server owner to install anything.

## New in alpha.3

- Reliable recipe recording while the crafting table is open: the R key is handled by Fabric's screen-specific keyboard event before the crafting screen processes the key.
- Visible recording button: the crafting-table screen gets a Record Recipe [R] button and a Craft Assistant [G] button.
- Redesigned recipe library: searchable recipe list, wheel scrolling, previous/next page buttons, selected recipe details, editable label/group/level, amount input, delete/save/start/stop actions, status and guidance.

## Features

- Record a server recipe: open a normal crafting table, put ingredients into the 3x3 grid until the server displays the result, then press R or click the visible recording button. The mod stores the output and all nine input positions, including full item NBT where exposed to the client.
- Open assistant: press G or click Craft Assistant [G] in the crafting table.
- Recipe library: search by output name, custom label, group, or level. Browse a long list using the mouse wheel or page buttons. Set your own label, group and level, save changes, or delete a recipe.
- Recursive planner: enter a target quantity. The planner uses items already in the inventory first, follows saved recipes to make missing intermediate items, and produces a dependency-ordered craft plan.
- Automated crafting: press Start, then open a regular crafting table. The mod places ingredients, waits for the server to show the expected output, takes one result with a normal pickup click, moves it into a safe player-inventory slot, and verifies that the output reached the inventory before continuing.
- Emergency stop: press H at any time.
- Recipes are stored in .minecraft/config/craft-assistant-recipes.json.

## Important limitations

1. Record each server recipe at least once. The mod cannot discover custom server recipes that are not sent to the client.
2. The server must allow the corresponding normal crafting actions. Server-side limits, permissions, cooldowns, recipe conditions, anti-cheat rules, or custom inventory behavior can stop automation. This mod does not bypass those checks.
3. Item matching uses the item's complete serialized NBT. Different server item names/tiers are distinguishable when the server sends those differences to the client as item NBT. If two displayed items have identical item ID and NBT, Minecraft exposes no reliable difference for the mod to match.
4. The automated executor performs one crafting result at a time to avoid shift-click batch overcrafting; very large jobs can take a long time.
5. Keep the 3x3 crafting grid and mouse cursor empty when automation starts. Do not manually move items while it is running. Stop with H before taking over manually.
6. This project targets exactly Minecraft 1.20.0, not 1.20.1. Use a matching Fabric installation/profile in TLauncher. Fabric API is required.

## Install

1. Install Fabric Loader for Minecraft 1.20.0 in TLauncher.
2. Install Fabric API for Minecraft 1.20.
3. Put the installable Craft Assistant JAR into the mods folder used by that Fabric profile.
4. Start Minecraft.

## Controls

| Key / UI | Action |
|---|---|
| G | Open Craft Assistant |
| R while the crafting table is open | Record the recipe currently visible in the 3x3 crafting grid |
| Record Recipe [R] button | Record without using the keyboard shortcut |
| Craft Assistant [G] button | Open the recipe library from the crafting table |
| H | Stop automation |

## How to use

1. Open a crafting table.
2. Put one example of a server recipe into the grid and wait until the server displays the result.
3. Press R or click the visible Record Recipe button. A chat message confirms the saved recipe and library count.
4. Repeat for every tier/recipe used in the chain.
5. Open Craft Assistant with G or the button in the crafting GUI.
6. Search and select the target recipe. Edit its label/group/level if desired, enter how many outputs you want, and press Start.
7. Open a normal crafting table with an empty grid. The assistant begins the planned sequence. The UI can be closed after starting; automation keeps running.
8. Use H to stop it immediately. Test with a small quantity first, and do not manually move items while automation is running.

## Build target

- Minecraft: 1.20.0
- Yarn mappings: 1.20+build.1
- Fabric Loader: 0.14.21+
- Fabric API: 0.83.0+1.20
- Java bytecode target: 17
- Fabric Loom: 1.6.12
