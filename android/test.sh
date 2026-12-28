#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${JSON_JAR:-}" ]; then
  for candidate in \
    /usr/share/java/json-android.jar \
    /usr/share/java/json.jar \
    ../.cache/json.jar; do
    if [ -f "$candidate" ]; then
      JSON_JAR="$candidate"
      break
    fi
  done
fi

if [ -z "${JSON_JAR:-}" ] || [ ! -f "$JSON_JAR" ]; then
  echo "Could not find org.json jar. Set JSON_JAR=/path/to/json.jar" >&2
  exit 1
fi

OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

javac -nowarn -encoding UTF-8 -cp "$JSON_JAR" -d "$OUT" \
  app/src/main/java/com/svtmatch/app/Updater.java \
  app/src/test/java/com/svtmatch/app/UpdaterTest.java
java -cp "$OUT:$JSON_JAR" com.svtmatch.app.UpdaterTest
