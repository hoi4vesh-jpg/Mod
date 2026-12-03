# Craft Assistant — repository instructions

## Compatibility
- Minecraft Java Edition **1.20 exactly**, Fabric Loader 0.14.21, Fabric API 0.83.0+1.20, Yarn 1.20+build.1, Java 17 and Gradle 8.6. Do not silently upgrade these.
- Client-only mod; the server must not need a mod. Server-provided result and inventory synchronization are authoritative.
- Do not require the user to edit Java or build locally. Deliver an installable JAR via Actions or Releases.
- The owner permits mass crafting beyond the requested minimum via native full recipe-book batches. Validate the real grid and result; local bulk placement also uses maximum verified capacity, with exact per-cell quantities. A recipe that only fills one craft through native book should use local bulk when feasible. Resource source is explicitly selected (containers, pickaxe only, or all with pickaxe first); never click an unrecognized pickaxe GUI or fall back to nearby containers silently.
- Preserve saved recipes, UI/hotkeys (G, R, N, NumPad 1), separate quick/main automation, inventory-first behavior, container traversal including empty shulkers, exact local 3x3 patterns and vanilla clickRecipe fallback.
- Do not introduce server-side hooks, unapproved network telemetry, or item dropping. Respect server rules.

## Architecture
- CraftAssistantClient: initializer, keybindings and recording.
- CraftAutomation: tick-driven state machine; two independent instances. Inspect adjacent states, timeouts, cursor cleanup, container synchronization and stop paths before editing.
- CraftPlanner: dependency-ordered plan and inventory/material counts.
- RecipeStore / RecipeDefinition / SavedRecipeGrid / RecipeBookBridge: persisted recipes, identity, exact grid and optional vanilla recipe ID. Do not assume all custom recipes exist in RecipeManager.
- CraftAssistantScreen: UI.

## Development and verification
1. Read main and related code; reproduce the failure with evidence when possible. Write behavior tests before fixes; retain regression guard checks unless their replacement is explicitly justified.
2. Keep changes focused; add tests for edge cases and preserve existing features.
3. Run python3 tools/regression_guard.py and ./gradlew --no-daemon clean build jacocoTestReport. SpotBugs findings are currently advisory; review reports, do not claim clean analysis solely from a green build.
4. Verify the remapped JAR using tools/verify_jar.py. Update build.gradle version and CHANGELOG.md for each substantive release. Never reuse an already published version.
5. The owner requests direct commits to main. Check current head, avoid force-pushing, verify GitHub Actions for the exact commit, then provide the JAR link and test instructions. Releases are pre-releases, immutable by convention.
6. Report separately: static guard, JUnit, build, archive verification, optional client smoke test, real multiplayer testing. A successful build or title screen launch does not prove crafting works.
7. For runtime issues ask for config/craft-assistant-diagnostics.log (and .log.1 if relevant); an optional local craft-assistant-debug.flag enables snapshots on task end. Never request credentials or upload logs automatically.

- For recorded custom server recipes, use local bulk placement; only use native book for unlocked verified vanilla recipes. Preserve producer phases across pickaxe refills, reserve inventory room and replan if the source cannot supply another craft. Shorten wait times only with bounded retries and observed progress; no bypass of server rules.
