#!/usr/bin/env bash
set -euo pipefail

case "${VERSION:?}" in
  scanner-*)
    ./gradlew -PelementsVersion="${VERSION#scanner-}" :lib:publishToMavenLocal :scanner:publishToMavenLocal
    ;;
  *)
    ./gradlew :lib:publishToMavenLocal
    ;;
esac
