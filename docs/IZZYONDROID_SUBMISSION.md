# IzzyOnDroid & F-Droid Ecosystem Submission Guide

This document tracks **PisteLab**'s readiness for inclusion in the [IzzyOnDroid F-Droid Repository](https://apt.izzysoft.de/fdroid/) (and future F-Droid Main Repo compatibility).

---

## 1. Pre-Submission Checklist

- [x] **Open-Source License:** MIT License present in [`LICENSE`](../LICENSE).
- [x] **Clean APK Signing Block (`dependenciesInfo`):** `app/build.gradle.kts` explicitly sets:
  ```kotlin
  dependenciesInfo {
      includeInApk = false
      includeInBundle = false
  }
  ```
  so Google's proprietary encrypted DependencyInfo signing block is omitted from release APKs and AABs.
- [x] **Fastlane Metadata Structure:** Standard Fastlane triple-T metadata maintained under:
  - `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/30.txt`–`35.txt`, `images/phoneScreenshots/1.jpg`–`4.jpg`)
  - `fastlane/metadata/android/sk-SK/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/30.txt`–`35.txt`)
- [x] **Predictable Release APK Naming:** `.github/workflows/release-apk.yml` publishes both `PisteLab-v<version>-release.apk` (phone) and `PisteLab-wear-v<version>-release.apk` (Wear OS watch) directly on GitHub Releases (`https://github.com/SomPanSveta/PisteLab/releases`). Phone APK filter pattern: `^PisteLab-v.*-release\.apk$`.
- [x] **Zero Ad / Analytics / Cloud-Provider SDKs:** No Firebase, Crashlytics, Google Analytics, AdMob, Google Drive SDK, Dropbox SDK, or proprietary telemetry trackers. Automatic Cloud Backup uses Android Storage Access Framework (SAF) and standard HTTPS WebDAV (`OkHttp`) exclusively.
- [ ] **Persistent Release Signing Key in GitHub Actions Secrets:** Confirm `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` are configured in repository secrets before submitting (IzzyOnDroid requires a consistent signing certificate across releases).
- [x] **Target Submission Release:** `v0.14.0` (`versionCode = 35`) built with `dependenciesInfo { includeInApk = false; includeInBundle = false }` across both `:app` and `:wear`.

---

## 2. Anti-Features & Scanner Audit

Transparent audit against F-Droid / IzzyOnDroid Anti-Feature definitions:

| Anti-Feature / Check | Status | Notes |
| :--- | :--- | :--- |
| **Ads** | None | 100% ad-free. |
| **Tracking** | None | Zero analytics, crash reporting, or telemetry SDKs. |
| **NonFreeAdd** | None | No proprietary in-app purchases or paywalled add-ons. |
| **UpstreamNonFree** | None | Full source code is MIT-licensed. |
| **NSFW / Gambling** | None | Outdoor sports telemetry app. |
| **NonFreeNet** | Partial (Optional) | Core GPS/barometer/IMU/BLE recording and downloaded offline resort packs work 100% offline. Optional online features contact OpenFreeMap, OpenTopoMap, OpenStreetMap/Overpass, Esri World Imagery (optional satellite layer), Open-Meteo (historical weather, 10-day mountain snow forecast & geocoding), AWS Terrain Tiles (Terrarium DEM), `ntfy.sh` (AES-256-GCM E2EE group relay), user-configured Liftie/JSON resort status URLs, user-configured HTTPS WebDAV backup servers (zero proprietary cloud SDKs), Strava (optional user-initiated upload), and GitHub Releases (update checks). |
| **NonFreeDep** | Present (`play-services-location`, `play-services-wearable`) | `com.google.android.gms:play-services-location` (`FusedLocationProviderClient`) is used in `LocationDataSource.kt` and `com.google.android.gms:play-services-wearable` (Wearable Data Layer, guarded by `GoogleApiAvailability` so non-GMS / microG / LineageOS phones never crash) enables phone ↔ Wear OS companion & standalone session sync. Zero Google Drive / Firebase / Analytics / Ads SDKs are included; Automatic Cloud Backup relies purely on Android SAF and OkHttp HTTPS WebDAV. |
| **ApplicationUpdate / Self-Updater (`REQUEST_INSTALL_PACKAGES`)** | Opt-in In-App Updater | PisteLab includes a user-initiated GitHub Releases self-updater (`AppUpdateChecker`, `AppUpdateDownloader`, `AppUpdateInstaller`). Disclosed transparently below; a future `fdroid` flavor can disable the in-app updater and omit `REQUEST_INSTALL_PACKAGES` if requested by reviewers. |

---

## 3. Ready-to-Paste IzzyOnDroid Submission Template

Submit at: <https://gitlab.com/IzzyOnDroid/repo/-/issues/new> (or via the IzzyOnDroid GitLab issue tracker).

```markdown
### App Information
- **App Name:** PisteLab
- **Package ID:** `app.pistelab.android`
- **Source Repository:** https://github.com/SomPanSveta/PisteLab
- **Releases URL:** https://github.com/SomPanSveta/PisteLab/releases
- **APK Asset Pattern:** `^PisteLab-v.*-release\.apk$` (excludes `PisteLab-wear-v.*-release.apk`)
- **Target Version:** `v0.14.0` (`versionCode = 35`)
- **License:** MIT (`https://github.com/SomPanSveta/PisteLab/blob/main/LICENSE`)
- **Website:** https://sompansveta.github.io/PisteLab/
- **Categories:** Sports & Health, Navigation

### Summary
PisteLab is a free, ad-free, privacy-first Android winter sports telemetry tracker (Alpine Skiing, Snowboard, Telemark, Ski Touring, Cross-Country, Snowshoeing) with API-key-free offline 2D/3D vector ski maps, 10-day Open-Meteo snow forecast, Resort Explorer piste completion, live lift/piste status overlays, barometric + DEM elevation fusion, automatic 5-state segmentation, pocket IMU turn analytics, Ghost Run comparison, BLE heart-rate zones, standalone Wear OS watch recording, zero-SDK SAF/WebDAV automatic cloud backup, zero-config AES-256-GCM E2EE live ski groups, GPX/FIT import & export, and global offline mountain rescue SOS.

### Fastlane Metadata
Standard Fastlane metadata (EN + SK descriptions, changelogs `30`–`35`, and 4 phone screenshots) is maintained in-repo at:
- `fastlane/metadata/android/en-US/`
- `fastlane/metadata/android/sk-SK/`

### Build & Privacy Notes
- `dependenciesInfo { includeInApk = false; includeInBundle = false }` is configured in both `app/build.gradle.kts` and `wear/build.gradle.kts` (no Google DependencyInfo signing block).
- Zero ads, zero analytics/crash SDKs, zero cloud-provider SDKs (cloud backup uses Android SAF and standard OkHttp HTTPS WebDAV only), zero accounts required.
- **Disclosed libraries / permissions:**
  - Uses `com.google.android.gms:play-services-location` (`FusedLocationProviderClient`) for fused GNSS tracking and `com.google.android.gms:play-services-wearable` (runtime-checked and GMS-safe on de-Googled devices) for optional Wear OS companion & standalone session sync. No Firebase, Ads, Drive, or Analytics libraries.
  - Declares `REQUEST_INSTALL_PACKAGES` for an optional user-initiated GitHub Releases in-app APK updater with SHA-256 verification.
  - Optional online map/weather/group endpoints (OpenFreeMap, OpenTopoMap, Overpass OSM, Open-Meteo, AWS Terrarium DEM, `ntfy.sh` E2EE relay, Esri satellite layer, user-supplied Liftie/JSON live status feeds, user-supplied WebDAV backup servers, optional Strava upload); core tracking and downloaded resort packs work 100% offline.
```
