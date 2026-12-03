# Changelog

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
