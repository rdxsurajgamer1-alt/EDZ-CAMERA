#!/bin/sh
if command -v gradle >/dev/null 2>&1; then
  exec gradle "$@"
else
  echo "Gradle not found in PATH. Open this project in Android Studio or build via GitHub Actions (.github/workflows/build-apk.yml)."
  exit 1
fi
