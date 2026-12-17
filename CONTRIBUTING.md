# Contributing to PisteLab

Thanks for your interest in improving **PisteLab**! Whether you want to fix a bug, add a European ski resort feed, improve a translation, or refine sensor telemetry, contributions are welcome.

## Getting Started

1. Fork the repository and create a branch from `main`.
2. Open the project in **Android Studio Ladybug / Meerkat** or newer (JDK 17, Android SDK 36).
3. No API keys or `local.properties` secrets are required to build and run PisteLab locally.

## Project Conventions

- **Architecture:** Clean Architecture + MVI (`domain/` -> `data/` -> `ui/`).
- **Pure Domain Layer:** Files in `app/src/main/java/app/pistelab/android/domain/` must NOT import `android.*` classes so all algorithms run fast as JVM unit tests.
- **SI Units Only in Core:** Store and compute strictly in SI units (`m`, `m/s`, `°C`, `degrees`, `hPa`) in `domain/` and Room entities; convert in UI via `UnitFormatter`.
- **10-Language i18n Parity:** Never hardcode UI strings in Compose or ViewModels (use `UiText` and `strings.xml`). Every new string key must be added to all 10 locales (`values`, `values-sk`, `values-cs`, `values-pl`, `values-de`, `values-fr`, `values-it`, `values-es`, `values-ja`, `values-zh-rCN`) and pass `LocalizationIntegrityTest`.
- **Distribution Flavors:** Keep Google Play Billing / Play-specific code under `app/src/play/` and GitHub-only self-updater/donation links gated by `BuildConfig.ENABLE_SELF_UPDATER` and `BuildConfig.ENABLE_EXTERNAL_DONATIONS`.
- **Secrets Hygiene:** Never commit `local.properties`, API keys, `.keystore`/`.jks` files, or `.apk`/`.aab` binaries.

## Verification Checklist

Run these commands locally before opening a Pull Request:

```bash
./gradlew :app:testGithubDebugUnitTest :app:testPlayDebugUnitTest :wear:testDebugUnitTest
./gradlew :app:lintPlayDebug
./gradlew :app:assembleGithubDebug :app:assemblePlayDebug :wear:assembleDebug
```

## Requesting a New Ski Resort

Not a developer? Open a [Feature Request](https://github.com/SomPanSveta/PisteLab/issues/new?template=feature_request.yml) with the resort name, country, official lift/slope status URL, and webcam URL.
