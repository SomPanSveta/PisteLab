---
trigger: always_on
---
# PisteLab – Project Coding Rules

1. **Single Source of Truth:** Before implementing any feature, always read `docs/PRD.md`, `docs/ARCHITECTURE.md`, `docs/SEGMENTATION_ENGINE.md`, and `docs/I18N_SPEC.md`.
2. **Identity & IDs:** App name is `PisteLab`. Namespace and `applicationId` are `app.pistelab.android` (debug suffix `.debug`). Deep-link scheme is `pistelab://`.
3. **Production Code Only:** Write clean, compilable Kotlin code with zero `TODO` placeholders (except explicitly marked Phase 2 interfaces).
4. **Strict i18n Rules:**
   - Code, class names, DB columns, and comments MUST be in English.
   - ZERO hardcoded UI strings in Compose or ViewModels. Always use `UiText` in MVI states.
   - Default `res/values/strings.xml` MUST be English (`en`). Always maintain `res/values-sk/strings.xml` alongside every screen (full 10-language pack per `docs/I18N_SPEC.md`: `en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).
   - Always use `<plurals>` for countable nouns and positional placeholders (`%1$d`, `%2$s`) for 2+ arguments.
5. **SI Units in Core, Localized in UI:**
   - `domain/` and Room entities MUST store and compute exclusively in SI units (`m`, `m/s`, `°C`, `degrees`, `hPa`) and raw OSM difficulty tags.
   - All conversions (`km`/`mi`, `m`/`ft`, `km/h`/`mph`, `°C`/`°F`, EU/US/JP piste colors) happen strictly in the UI layer via `UnitFormatter` and `PisteDifficultyMapper`.
6. **Pure Domain Layer:** `domain/` MUST NOT import any `android.*` classes so all algorithms run fast as local JUnit tests.
7. **Compose & OLED Hygiene:** Use `start`/`end` (never `left`/`right`), `Icons.AutoMirrored`, overflow guards (`maxLines`, `TextOverflow.Ellipsis`), and high-contrast OLED dark palette (`#000000` background, min `64.dp` primary action buttons for gloves).
8. **Mandatory Verification:** After completing every milestone, run `./gradlew testDebugUnitTest`, `./gradlew lintDebug`, and `./gradlew assembleDebug` in the terminal and fix all errors before reporting done.
9. **Mandatory Versioning & Changelog on Every Change:**
   - On EVERY subsequent code change / commit, ALWAYS increment `versionCode` (+1) and bump `versionName` (semver: patch for fixes, minor for features, major for breaking releases) in `app/build.gradle.kts`.
   - ALWAYS update `CHANGELOG.md` with a dated entry for the new version before committing or pushing to GitHub, and tag the commit with `v<versionName>`.
   - NEVER commit `local.properties`, API keys, tokens, `.keystore`/`.jks` files, or `.apk` binaries to Git.