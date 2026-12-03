#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if ! command -v javac >/dev/null 2>&1; then
  echo "JDK 17+ (including javac) is required." >&2
  exit 1
fi
GRADLE_VERSION=8.6
TOOLS_DIR="${HOME}/.craft-assistant-tools"
GRADLE_HOME="${TOOLS_DIR}/gradle-${GRADLE_VERSION}"
if [[ ! -x "${GRADLE_HOME}/bin/gradle" ]]; then
  mkdir -p "${TOOLS_DIR}"
  ZIP="${TOOLS_DIR}/gradle-${GRADLE_VERSION}-bin.zip"
  echo "Downloading Gradle ${GRADLE_VERSION}..."
  curl -fL "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip" -o "${ZIP}"
  unzip -oq "${ZIP}" -d "${TOOLS_DIR}"
fi
"${GRADLE_HOME}/bin/gradle" --no-daemon clean build
