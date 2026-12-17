## Summary

<!-- Describe what this PR changes and why. -->

## Type of Change

- [ ] Bug fix
- [ ] New feature / ski resort feed
- [ ] Localization / documentation
- [ ] Refactor / CI / build

## Checklist

- [ ] No hardcoded UI strings; all 10 `res/values*/strings.xml` locales updated (if UI text changed)
- [ ] `domain/` remains pure Kotlin (zero `android.*` imports, SI units only)
- [ ] Unit tests added or updated
- [ ] `./gradlew :app:testGithubDebugUnitTest :app:testPlayDebugUnitTest :wear:testDebugUnitTest` passes
- [ ] `./gradlew :app:lintPlayDebug` passes
- [ ] No secrets, keystores, or `.apk`/`.aab` binaries committed
