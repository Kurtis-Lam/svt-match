# Changelog

All notable changes to SVT MATCH are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

GitHub Actions reads `VERSION.txt` and the matching `## [<version>]` section in this file when creating releases.

## [1.0.0] - 2026-12-28

### Added
- Initial versioned release setup with `VERSION.txt`, `CHANGELOG.md`, and `AGENTS.md`.
- GitHub Actions deployment workflow (`.github/workflows/deploy.yml`) for Firebase Hosting/rules and Vercel serverless functions.
- GitHub Actions release and APK build workflow (`.github/workflows/release.yml`) publishing `SVTMatch-v<version>.apk` to GitHub Releases.
- Native Android WebView wrapper (`android/`) loading `https://svt-match.web.app/game` with built-in GitHub Releases auto-update detection, in-app APK download progress, and install flow.
- JVM unit tests (`android/app/src/test/java/com/svtmatch/app/UpdaterTest.java`) covering semantic version comparison and release parsing.
