# Instructions for AI assistants working on SVT MATCH

Do these in every change, without being asked:

1. Compare your result with the files you were given and work out what actually changed.
2. Raise the number in `VERSION.txt` (format `x.y.z`, no `v` prefix): patch for fixes, minor for new features, major for breaking changes.
3. Add a matching `## [x.y.z] - YYYY-MM-DD` section at the top of `CHANGELOG.md` with short, user-facing bullet points. It becomes the GitHub release notes.
4. Never change the Android `package` name (`com.svtmatch.app`) in `android/app/src/main/AndroidManifest.xml` or the APK signing setup, or installed APKs can no longer update.
5. Never commit secrets, `*.keystore`, `*.apk`, `android/build/`, `.env*`, or `Thumbs.db`.
6. Commit each changed file separately with its own commit message (one file per commit), and include `VERSION.txt` and `CHANGELOG.md` when releasing.

## Workflows & Automation

- **`.github/workflows/deploy.yml`** — Deploys Firebase Hosting + rules (`svt-match`) and Vercel production serverless functions (`api/`) on push to `main`. Requires repository secrets:
  - `FIREBASE_SERVICE_ACCOUNT`
  - `VERCEL_TOKEN`
  - `VERCEL_ORG_ID`
  - `VERCEL_PROJECT_ID`
- **`.github/workflows/release.yml`** — Runs JS syntax checks and Android `Updater` JVM tests, builds `SVTMatch-v<version>.apk` via `android/build.sh`, uploads it as an artifact, and creates/updates the `v<version>` GitHub Release with notes from `CHANGELOG.md`. Optional signing secrets:
  - `KEYSTORE_BASE64` — base64-encoded `.keystore` file
  - `KEYSTORE_PASS` — keystore & key password
  - `KEY_ALIAS` — signing key alias (default: `svtmatch`)
  If unset, CI generates a temporary keystore so builds still succeed.

## Local Android Commands

- Run JVM updater tests:
  ```bash
  JSON_JAR=/path/to/json.jar ./android/test.sh
  ```
- Build the APK locally:
  ```bash
  ./android/build.sh
  ```
  Outputs `android/build/SVTMatch.apk` and `android/build/SVTMatch-v<version>.apk`.
