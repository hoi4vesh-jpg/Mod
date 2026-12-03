# Development checks

Pinned environment: Minecraft 1.20, Java 17, Gradle Wrapper 8.6, Fabric Loader 0.14.21 / API 0.83.0+1.20.

- python3 tools/regression_guard.py: static safeguards and deterministic Python models. Not a game test.
- ./gradlew --no-daemon clean build jacocoTestReport: JUnit 5, compilation, remapping, JaCoCo and SpotBugs. SpotBugs is advisory until its existing findings are triaged. Reports under build/reports; JUnit XML under build/test-results.
- python3 tools/verify_jar.py: checks archive integrity, metadata, version and compiled client entrypoint. Does not launch Minecraft.
- Actions uploads the JAR and quality reports. Only successful main builds publish a versioned pre-release, without replacing an existing release. Bump version for each new release.
- The independent experimental client job runs Loom's development client under Xvfb with opt-in -PcraftAssistantSmoke. It must reach the title screen and print CRAFT_ASSISTANT_CLIENT_SMOKE_OK before exiting. It is not a multiplayer/crafting test and is non-blocking.
- Errors append to config/craft-assistant-diagnostics.log, including recent bounded state transitions; at 2 MiB rotate to .log.1. For additional task-end snapshots create an empty file config/craft-assistant-debug.flag; remove it to turn off. Logs stay local, may include custom item names, and are not uploaded automatically.
- Manual verification: record a server recipe, fill saved grid (vanilla and custom), run inventory-first multi-step crafting, scan a populated and empty shulker and chest, stop during crafting, test a full inventory and delayed server result. Confirm server-approved output and that no items are lost.
