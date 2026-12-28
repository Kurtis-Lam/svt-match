#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

VERSION="$(tr -d '[:space:]' < ../VERSION.txt)"
if [[ ! "$VERSION" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
  echo "Invalid ../VERSION.txt value: '$VERSION' (expected MAJOR.MINOR.PATCH)" >&2
  exit 1
fi
VERSION_CODE=$(( ${BASH_REMATCH[1]} * 10000 + ${BASH_REMATCH[2]} * 100 + ${BASH_REMATCH[3]} ))

# Locate Android SDK root
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$SDK_ROOT" ]; then
  for candidate in \
    "$HOME/Library/Android/sdk" \
    "$HOME/Android/Sdk" \
    "/usr/local/lib/android/sdk" \
    "/usr/lib/android-sdk"; do
    if [ -d "$candidate" ]; then
      SDK_ROOT="$candidate"
      break
    fi
  done
fi

# Locate android.jar
if [ -z "${ANDROID_JAR:-}" ]; then
  for api in 34 35 36 33 32 31 30 29 28 27 26; do
    if [ -f "$SDK_ROOT/platforms/android-$api/android.jar" ]; then
      ANDROID_JAR="$SDK_ROOT/platforms/android-$api/android.jar"
      break
    fi
  done
fi
if [ -z "${ANDROID_JAR:-}" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "Could not find android.jar under '$SDK_ROOT'. Set ANDROID_JAR explicitly." >&2
  exit 1
fi

# Locate build-tools binaries
BUILD_TOOLS_DIR=""
if [ -d "$SDK_ROOT/build-tools" ]; then
  BUILD_TOOLS_DIR="$(ls -1 "$SDK_ROOT/build-tools" | sort -V | tail -n1)"
  BUILD_TOOLS_DIR="$SDK_ROOT/build-tools/$BUILD_TOOLS_DIR"
fi

find_tool() {
  local name="$1"
  if command -v "$name" >/dev/null 2>&1; then
    command -v "$name"
  elif [ -n "$BUILD_TOOLS_DIR" ] && [ -x "$BUILD_TOOLS_DIR/$name" ]; then
    echo "$BUILD_TOOLS_DIR/$name"
  else
    echo ""
  fi
}

AAPT="${AAPT:-$(find_tool aapt)}"
ZIPALIGN="${ZIPALIGN:-$(find_tool zipalign)}"
APKSIGNER="${APKSIGNER:-$(find_tool apksigner)}"
D8="${D8:-$(find_tool d8)}"
DX="${DX:-$(find_tool dalvik-exchange)}"
if [ -z "$DX" ]; then DX="$(find_tool dx)"; fi

for req_name in AAPT ZIPALIGN APKSIGNER; do
  if [ -z "${!req_name}" ]; then
    echo "Missing required Android build tool: $req_name" >&2
    exit 1
  fi
done
if [ -z "$D8" ] && [ -z "$DX" ]; then
  echo "Missing dex tool (need either d8 or dalvik-exchange/dx)" >&2
  exit 1
fi

if [ -z "${KEYSTORE:-}" ]; then
  if [ -f "../../secrets/android/svt-match/svtmatch.keystore" ]; then
    KEYSTORE="../../secrets/android/svt-match/svtmatch.keystore"
  elif [ -f "$HOME/Library/CloudStorage/SynologyDrive-main/coding/secrets/android/svt-match/svtmatch.keystore" ]; then
    KEYSTORE="$HOME/Library/CloudStorage/SynologyDrive-main/coding/secrets/android/svt-match/svtmatch.keystore"
  else
    KEYSTORE="svtmatch.keystore"
  fi
fi
KS_PASS="${KS_PASS:-svtmatch-local}"
KEY_ALIAS="${KEY_ALIAS:-svtmatch}"

MANIFEST="app/src/main/AndroidManifest.xml"
RES_DIR="app/src/main/res"
SRC_DIR="app/src/main/java"

rm -rf build
mkdir -p build/gen build/classes build/dex

echo "Building SVT MATCH v${VERSION} (versionCode ${VERSION_CODE})"
echo "  ANDROID_JAR: $ANDROID_JAR"
echo "  AAPT:        $AAPT"
echo "  DEX:         ${D8:-$DX}"

"$AAPT" package -f -m -J build/gen -M "$MANIFEST" -S "$RES_DIR" -I "$ANDROID_JAR" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION" \
  -0 arsc -F build/unaligned.apk

JAVA_FILES=()
while IFS= read -r f; do JAVA_FILES+=("$f"); done < <(find "$SRC_DIR" build/gen -name '*.java' | sort)

javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -d build/classes \
  "${JAVA_FILES[@]}"

if [ -n "$D8" ]; then
  CLASS_FILES=()
  while IFS= read -r f; do CLASS_FILES+=("$f"); done < <(find build/classes -name '*.class' | sort)
  "$D8" --min-api 26 --lib "$ANDROID_JAR" --output build/dex "${CLASS_FILES[@]}"
  cp build/dex/classes.dex build/classes.dex
else
  "$DX" --dex --min-sdk-version=26 --output=build/classes.dex build/classes
fi

(cd build && "$AAPT" add unaligned.apk classes.dex >/dev/null)
"$ZIPALIGN" -f -p 4 build/unaligned.apk build/aligned.apk

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=SVT MATCH"
fi

"$APKSIGNER" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias "$KEY_ALIAS" \
  --out build/SVTMatch.apk build/aligned.apk
"$APKSIGNER" verify build/SVTMatch.apk
cp build/SVTMatch.apk "build/SVTMatch-v${VERSION}.apk"
echo "Built build/SVTMatch.apk and build/SVTMatch-v${VERSION}.apk"
