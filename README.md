# Craft Assistant 0.1.0-alpha.2 — Minecraft Java 1.20 (Fabric, client-side)

Craft Assistant is a client-side mod for Minecraft **1.20**. It does not add recipes to the server and does not require the server owner to install anything. It records recipes visible in an ordinary 3×3 crafting table and then replays them using normal client slot clicks.

## Current features

- **Record a server recipe:** open a normal crafting table, put the ingredients into the 3×3 grid until the server displays the result, then press `R`. The mod stores the output and all nine input positions, including full item NBT (custom names/lore/data where exposed to the client).
- **Recipe library:** press `G` to open the control screen. Browse saved recipes, set your own label, group and level, save changes, or delete a recipe.
- **Recursive planner:** enter a target quantity. The planner uses items already in the inventory first, follows saved recipes to make missing intermediate items, and produces a dependency-ordered craft plan.
- **Automated crafting:** press Start in the control screen, then open a regular crafting table. The mod checks the 3×3 grid and mouse cursor are empty, places ingredients, waits for the server to show the expected output, takes one result with a normal pickup click, moves it into a safe player-inventory slot, and verifies that the output reached the inventory before continuing.
- **Emergency stop:** press `H` at any time.
- Recipes are stored in `.minecraft/config/craft-assistant-recipes.json`.

## Important limitations

1. You must record each server recipe at least once. The mod cannot magically discover custom server recipes that are not sent to the client.
2. The server must allow the corresponding normal crafting actions. Server-side limits, permissions, cooldowns, recipe conditions, anti-cheat rules, or custom inventory behavior can stop automation. This mod does not bypass those checks.
3. Item matching uses the item's complete serialized NBT. Different server item names/tiers are distinguishable when the server sends those differences to the client as item NBT. If two displayed items have identical item ID and NBT, Minecraft exposes no reliable difference for the mod to match.
4. The automated executor currently performs one crafting result at a time: it takes one result to the cursor, moves it into a safe player-inventory slot, verifies that the inventory changed, and only then continues. This avoids shift-click batch overcrafting; very large jobs can take a long time. The planner refuses jobs above 10,000,000 total crafts.
5. Keep the 3×3 crafting grid and mouse cursor empty when the automation starts. Do not manually move items while it is running. Stop with `H` before taking over manually.
6. This project targets exactly Minecraft **1.20**, not 1.20.1. Use a matching Fabric installation/profile in TLauncher. Fabric API is a required mod dependency.

## Build on Windows

Requirements: JDK 17 or newer (the JDK must include `javac`) and internet access for the first dependency download.

1. Extract this folder somewhere outside `.minecraft`.
2. Double-click `build.bat`.
3. On the first run, the script downloads Gradle 8.6 and Gradle downloads the Minecraft/Fabric build dependencies.
4. After a successful build, the remapped mod JAR is created in `build/libs/` with the name `craft-assistant-mc1.20-0.1.0-alpha.2.jar`.
5. Install Fabric Loader for Minecraft 1.20 in TLauncher, place the JAR in the `mods` folder used by that Fabric profile, and also install Fabric API for Minecraft 1.20.

If the build fails, copy the full Gradle error output. A project source ZIP is not itself an installable mod JAR.

## Controls

| Key | Action |
|---|---|
| `G` | Open Craft Assistant |
| `R` | Record the recipe currently visible in an open 3×3 crafting table |
| `H` | Stop automation |

## How to use

1. Open a crafting table.
2. Put one example of a server recipe into the grid and wait until the server displays the result.
3. Press `R`. Repeat for every tier/recipe used in the chain.
4. Press `G`. Select the final recipe you want to produce, edit its label/group/level if desired, enter how many outputs you want, and press Start.
5. Open a normal crafting table with an empty grid. The assistant begins the planned sequence. The UI can be closed after starting; the automation keeps running.
6. Watch the process. Use `H` to stop it immediately. Test with a small quantity first, and do not manually move items while it is running.

## Build target

- Minecraft: `1.20`
- Yarn mappings: `1.20+build.1`
- Fabric Loader: `0.14.21+`
- Fabric API: `0.83.0+1.20`
- Java bytecode target: 17
- Fabric Loom: `1.6.12`

## Dependency resolution note (v0.1.0-alpha.2)

The project intentionally does not use Gradle `dependencyResolutionManagement`
with `RepositoriesMode.PREFER_SETTINGS`. Fabric Loom registers project-level
repositories at configuration time, including a local remapped-mod repository
(`LoomLocalRemappedMods`) used for remapped Fabric API module dependencies.
`PREFER_SETTINGS` hides project-level repositories, so Gradle may incorrectly
try to download Loom-generated remapped coordinates from public Maven servers
and fail with errors mentioning `fabric-transitive-access-wideners-v1`.

The plugin repositories remain in `settings.gradle`; ordinary dependency
repositories are declared in `build.gradle`, and Loom's own project repositories
remain available. This follows the repository behavior described by Fabric Loom
and avoids centralizing dependency repositories in a way that breaks Loom.

## Current build status

This source package is version `0.1.0-alpha.2`. The source has been assembled and API calls were checked against the Minecraft 1.20 Yarn/Fabric documentation, but this packaging environment had no Gradle installation and could not reach Maven/Gradle repositories, so an installable JAR could not be compiled or tested here. Run `build.bat` on Windows with JDK 17+ and internet access to compile it. Do not copy the source ZIP itself into the Minecraft `mods` folder.
